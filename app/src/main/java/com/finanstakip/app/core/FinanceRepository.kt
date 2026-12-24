package com.finanstakip.app.core

import android.content.Context
import android.database.SQLException
import android.net.Uri
import com.finanstakip.app.backup.BackupManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import kotlinx.coroutines.withContext
import java.time.YearMonth

internal enum class BudgetLoadState { LOADING, READY, FAILED }

internal data class PreviewData(val state: FinanceState, val documents: Map<Attachment, String>)

class FinanceRepository private constructor(
    private val context: Context,
    private val preview: PreviewData?,
    private val database: FinanceDatabase?,
) {
    internal constructor(context: Context, database: FinanceDatabase) : this(context, null, database)

    private val files = AttachmentStorage(context, previewSession = preview?.let { newId() })
    private val lock = Mutex()
    private val mutableState = MutableStateFlow(preview?.state ?: FinanceState())
    val state = mutableState.asStateFlow()
    private val mutableBackupChanges = MutableStateFlow(0L)
    internal val backupChanges = mutableBackupChanges.asStateFlow()
    private val mutableLoadState = MutableStateFlow(BudgetLoadState.LOADING)
    internal val loadState = mutableLoadState.asStateFlow()
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var previewDiscarded = false
    private val undoAttachments = mutableMapOf<Any, List<Attachment>>()

    init {
        loadBudget()
    }

    internal fun retryLoad() {
        if (mutableLoadState.compareAndSet(BudgetLoadState.FAILED, BudgetLoadState.LOADING)) loadBudget()
    }

    private fun loadBudget() {
        work.launch {
            try {
                snapshot()
            } catch (_: SQLException) {
                // readState publishes the retryable failure under the same lock as a successful read.
            }
        }
    }

    internal fun discardPreview() {
        if (preview == null) return
        work.launch {
            lock.withLock {
                previewDiscarded = true
                files.discardPreview()
            }
        }
    }

    suspend fun snapshot(): FinanceState = withContext(Dispatchers.IO) {
        lock.withLock { readState() }
    }

    /** Hold the same lock as the editors and AI importer while a local backup reads or replaces the budget. */
    internal suspend fun <T> withBudgetStorage(
        refreshAfter: Boolean = false,
        block: (FinanceDatabase, AttachmentStorage) -> T,
    ): T = withContext(Dispatchers.IO) {
        lock.withLock {
            val db = checkNotNull(database) { "A preview has no persistent budget" }
            val previous = readState()
            val result = block(db, files)
            if (refreshAfter) {
                val restored = db.readState()
                mutableState.value = restored
                files.removeUnreferenced(previous, restored, heldAttachmentIds())
            }
            result
        }
    }

    private fun budgetChanged() {
        mutableBackupChanges.value++
        if (database?.databaseName == "finance.db") BackupManager.changed(context.applicationContext)
    }

    suspend fun saveTransaction(
        transaction: Transaction,
        rememberedName: SavedName? = null,
        noticeId: String? = null,
        requireExisting: Boolean = false,
    ): Boolean = change { current ->
        val existing = current.transactions.find { it.id == transaction.id }
        if (requireExisting && existing == null) return@change null
        val party = transaction.party.trim()
        val category = transaction.kind.categoryOrDefault(transaction.category)
        val correctsMerchant = existing != null && existing.aiMerchant.isNotEmpty() &&
            (party != existing.party || category != existing.category || transaction.kind != existing.kind)
        val value = transaction.copy(party = party, category = category, aiOrigin = existing?.aiOrigin == true,
            aiMerchantAlias = existing?.aiMerchantAlias.orEmpty(),
            aiMerchant = existing?.aiMerchant.orEmpty(), aiChannel = existing?.aiChannel.orEmpty(), merchantEditedAt = if (correctsMerchant) System.currentTimeMillis()
            else existing?.merchantEditedAt ?: 0)
        if (!current.canSave(value)) return@change null
        if (noticeId != null && current.notices.none { it.id == noticeId }) return@change null
        val names = if (rememberedName != null) current.withName(rememberedName) ?: return@change null
        else current.names
        current.copy(
            transactions = current.transactions.upsert(value) { it.id },
            names = names,
            notices = current.notices.filterNot { it.id == noticeId },
        )
    }

    internal suspend fun deleteTransaction(id: String, offerUndo: suspend () -> Boolean = { false }): Boolean {
        val token = Any()
        var removed: Transaction? = null
        try {
            val deleted = change { current ->
                val transaction = current.transactions.find { it.id == id } ?: return@change current
                removed = transaction
                undoAttachments[token] = transaction.attachments
                // Retain the AI receipts and temporarily hold files while the row is absent from the budget.
                current.copy(transactions = current.transactions.filterNot { it.id == id })
            }
            if (!deleted) return false
            val original = removed ?: return true
            return !offerUndo() || change { current ->
                if (current.transactions.any { it.id == id ||
                        original.planId != null && original.planId == it.planId && original.dueDate == it.dueDate
                    } || !current.debtCanFit(original, previousAmount = 0)
                ) return@change null
                current.copy(transactions = current.transactions + original)
            }
        } finally {
            if (removed != null) withContext(NonCancellable + Dispatchers.IO) {
                lock.withLock {
                    val released = undoAttachments.remove(token).orEmpty()
                    val held = heldAttachmentIds()
                    released.filterNot { it.id in held }.forEach { files.discardUnreferenced(it, mutableState.value) }
                }
            }
        }
    }

    private fun heldAttachmentIds(): Set<String> =
        undoAttachments.values.flatten().mapTo(mutableSetOf()) { it.id }

    suspend fun saveDebt(debt: Debt): Boolean = change { current ->
        val value = debt.copy(party = debt.party.trim())
        val payments = current.transactions.filter { it.debtId == value.id }
        val paid = payments.sumOf { it.amount }
        if (!validRecord(value.party, value.currency, value.amount) || value.amount < paid) return@change null
        if (value.dueDate != null && value.dueDate.isBefore(value.date)) return@change null
        if (payments.any { it.currency != value.currency || it.kind.incoming != value.receivable }) return@change null
        current.copy(debts = current.debts.upsert(value) { it.id })
    }

    suspend fun savePlan(plan: RecurringPlan): Boolean = change { current ->
        val value = plan.copy(party = plan.party.trim())
        if (value.kind.isDebt || !validRecord(value.party, value.currency, value.amount ?: 1)) return@change null
        if (!validCategory(value.kind, value.category)) return@change null
        current.copy(plans = current.plans.upsert(value) { it.id })
    }

    suspend fun deletePlan(id: String): Boolean = change { it.copy(plans = it.plans.filterNot { plan -> plan.id == id }) }

    internal suspend fun matchMerchant(id: MerchantIdentity, party: String, category: String): Boolean =
        change { it.withMerchantMatch(id, party.trim(), category) }

    suspend fun saveName(name: SavedName): Boolean = change { current ->
        current.withName(name)?.let { current.copy(names = it) }
    }

    suspend fun deleteName(id: String): Boolean = change {
        it.copy(names = it.names.filterNot { name -> name.id == id })
    }

    suspend fun updateSettings(update: (Preferences) -> Preferences): Boolean = change { current ->
        val preferences = update(current.settings)
        val notices = if (preview != null) current.notices
        else current.notices.filter { it.appPackage in preferences.trackedApps }
        current.copy(settings = preferences, notices = notices)
    }

    suspend fun addNotice(notice: BankNotice): Boolean = change(newNoticeId = notice.id) { current ->
        val db = database ?: return@change null
        if (notice.appPackage !in current.settings.trackedApps || db.hasSeenNotice(notice.id)) return@change null
        val notices = (listOf(notice) + current.notices)
            .sortedWith(compareByDescending<BankNotice> { it.date }.thenByDescending { it.time })
        current.copy(notices = notices)
    }

    suspend fun dismissNotice(id: String): Boolean = dismissNoticeWithUndo(id) != null

    /** Only a successful dismissal can issue an in-memory undo, and each handle restores at most one notice. */
    internal suspend fun dismissNoticeWithUndo(id: String): (suspend () -> Boolean)? {
        var dismissed: BankNotice? = null
        val removed = change { current ->
            dismissed = current.notices.find { it.id == id } ?: return@change null
            current.copy(notices = current.notices.filterNot { it.id == id })
        }
        if (!removed) return null
        val notice = checkNotNull(dismissed)
        var used = false
        return {
            change { current ->
                if (used || current.notices.any { it.id == id }) return@change null
                used = true
                if (preview == null && notice.appPackage !in current.settings.trackedApps) return@change null
                val notices = (current.notices + notice).sortedWith(
                    compareByDescending<BankNotice> { it.date }.thenByDescending { it.time },
                )
                current.copy(notices = notices)
            }
        }
    }

    suspend fun importAttachment(uri: Uri): Attachment? = withContext(Dispatchers.IO) {
        if (preview == null) files.import(uri)
        else lock.withLock { if (previewDiscarded) null else files.import(uri) }
    }

    suspend fun discardAttachment(attachment: Attachment) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (attachment.id !in heldAttachmentIds()) files.discardUnreferenced(attachment, readState())
        }
    }

    fun attachmentUri(attachment: Attachment): Uri? = files.uri(attachment)

    fun openAttachment(attachment: Attachment): Boolean = files.open(attachment)

    /** Only anonymous monetary facts from bounded recent movements are eligible for reconciliation. */
    internal suspend fun livePrior(): JSONArray = withContext(Dispatchers.IO) {
        lock.withLock {
            val db = database ?: return@withLock JSONArray()
            LiveLedgerStore(db).prior(readState())
        }
    }

    internal suspend fun hasLiveReceipt(batchId: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            database?.readableDatabase?.rawQuery("SELECT 1 FROM live_batches WHERE id=?", arrayOf(batchId))
                ?.use { it.moveToFirst() } ?: false
        }
    }

    /** Commits evidence, ledger changes and the delivery receipt before publishing the new UI state. */
    internal suspend fun applyLiveBatch(batchId: String, events: JSONArray, groups: JSONArray): Boolean =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val db = database ?: return@withLock false
                try {
                    mutableState.value = LiveLedgerStore(db).apply(batchId, events, groups, readState())
                    budgetChanged()
                    true
                } catch (_: IllegalArgumentException) {
                    false
                } catch (_: org.json.JSONException) {
                    false
                } catch (_: SQLException) {
                    false
                }
            }
        }

    private fun readState(): FinanceState {
        if (mutableLoadState.value == BudgetLoadState.READY) return mutableState.value
        try {
            if (preview == null) {
                mutableState.value = checkNotNull(database).readState()
            } else if (!previewDiscarded) {
                preview.documents.forEach { (attachment, contents) -> files.writeSample(attachment, contents) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            mutableLoadState.value = BudgetLoadState.FAILED
            // Treat malformed persisted records like other read failures for background notification capture too.
            throw if (failure is SQLException) failure else SQLException("Could not read local budget", failure)
        }
        mutableLoadState.value = BudgetLoadState.READY
        return mutableState.value
    }

    private suspend fun change(
        newNoticeId: String? = null,
        update: (FinanceState) -> FinanceState?,
    ): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            if (previewDiscarded) return@withLock false
            try {
                val previous = readState()
                val next = update(previous) ?: return@withLock false
                if (previous != next || newNoticeId != null) database?.applyChange(previous, next, newNoticeId)
                mutableState.value = next
                files.removeUnreferenced(previous, next, heldAttachmentIds())
                if (database != null && previous.copy(notices = next.notices) != next) budgetChanged()
                true
            } catch (_: android.database.SQLException) {
                false
            } catch (_: org.json.JSONException) {
                false
            }
        }
    }

    companion object {
        @Volatile private var instance: FinanceRepository? = null

        internal fun preview(context: Context, data: PreviewData): FinanceRepository =
            FinanceRepository(context.applicationContext, data, null)

        fun get(context: Context): FinanceRepository = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                FinanceRepository(app, FinanceDatabase(app)).also { instance = it }
            }
        }
    }
}

private fun FinanceState.canSave(value: Transaction): Boolean {
    if (value.party.isBlank() && !value.aiOrigin) return false
    if (value.currency !in supportedCurrencies || value.amount <= 0 || !validCategory(value.kind, value.category)) return false
    val previous = transactions.find { it.id == value.id }
    if (previous != null && (previous.debtId != value.debtId ||
            previous.planId != value.planId || previous.dueDate != value.dueDate)
    ) return false
    if (value.kind.isDebt != (value.debtId != null)) return false
    if (!debtCanFit(value, previous?.amount ?: 0)) return false
    if ((value.planId == null) != (value.dueDate == null)) return false
    if (value.planId != null && previous == null) {
        val plan = plans.find { it.id == value.planId } ?: return false
        val dueDate = value.dueDate ?: return false
        if (!plan.active || plan.kind != value.kind || plan.currency != value.currency ||
            dueDate < plan.startDate || dueDate != monthlyDueDate(YearMonth.from(dueDate), plan.startDate.dayOfMonth) ||
            isRecorded(plan, dueDate)
        ) return false
    }
    return true
}

private fun FinanceState.debtCanFit(value: Transaction, previousAmount: Long): Boolean {
    val debtId = value.debtId ?: return true
    val debt = debts.find { it.id == debtId } ?: return false
    return value.amount <= remaining(debt) + previousAmount &&
        value.currency == debt.currency && value.kind.incoming == debt.receivable
}

private fun FinanceState.withName(value: SavedName): List<SavedName>? {
    val name = value.name.trim()
    if (name.isEmpty() || categoryByKey(value.category)?.key == "category_debt" ||
        categoryByKey(value.category) == null
    ) return null
    val existing = names.find { it.id != value.id && it.name.equals(name, ignoreCase = true) }
    return names.filterNot { it.id == value.id || it.id == existing?.id } +
        value.copy(id = existing?.id ?: value.id, name = name)
}

private fun validRecord(party: String, currency: String, amount: Long): Boolean =
    party.isNotBlank() && currency in supportedCurrencies && amount > 0

private fun validCategory(kind: TransactionKind, category: String?): Boolean =
    category == null || categoriesFor(kind).any { it.key == category }

private fun <T> List<T>.upsert(value: T, id: (T) -> String): List<T> = filterNot { id(it) == id(value) } + value
