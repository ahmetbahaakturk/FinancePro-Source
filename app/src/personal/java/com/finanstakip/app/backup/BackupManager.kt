package com.finanstakip.app.backup

import android.content.Context
import com.finanstakip.app.auth.AuthRejected
import com.finanstakip.app.auth.OwnerSessions
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.BudgetManifestTooLarge
import com.finanstakip.app.core.exportBackup
import com.finanstakip.app.core.restoreBackup
import com.finanstakip.app.rehearsal.Installation
import com.finanstakip.app.rehearsal.ServiceFailure
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class BackupPhase { IDLE, BUSY, SAVED, PENDING, SIGN_IN, CONFLICT, LIMIT }
internal enum class BackupChoice { PHONE, SERVER }
internal data class BackupConflict(val local: String, val remote: Long, val remoteHash: String)
internal data class BackupStatus(val phase: BackupPhase, val saved: Long = 0, val conflict: BackupConflict? = null)
internal data class BackupResolution(val conflict: BackupConflict, val choice: BackupChoice)

internal object BackupManager {
    /** Result replay must follow initial recovery and must not interleave with replacement of the ledger. */
    suspend fun withRecoveredBudget(c: Context, apply: suspend () -> Unit): Boolean = mutex.withLock {
        if (!prefs(c).contains("revision") || report.value.phase == BackupPhase.CONFLICT) return@withLock false
        apply()
        true
    }

    private val mutex = Mutex()
    private val report = MutableStateFlow(BackupStatus(BackupPhase.IDLE))
    val status = report.asStateFlow()
    private fun prefs(c: Context) = c.getSharedPreferences("owner_budget_backup", Context.MODE_PRIVATE)
    fun lastSaved(c: Context): Long = prefs(c).getLong("saved", 0)
    fun changed(c: Context) {
        prefs(c).edit().putString("change", UUID.randomUUID().toString()).apply()
        if (status.value.phase != BackupPhase.CONFLICT) report.value = BackupStatus(BackupPhase.PENDING, lastSaved(c))
        BackupJobs.schedule(c)
    }
    fun pending(c: Context): Boolean = prefs(c).run { getString("change", "") != getString("protected", "") }

    suspend fun sync(c: Context, resolution: BackupResolution? = null): BackupPhase =
        PersonalServices.configured?.let { services ->
            syncWithApi(c, resolution) { storage, id ->
                BackupApi(services.paymentsUrl, {
                    OwnerSessions.current(services.auth, storage)?.accessToken ?: throw AuthRejected()
                }, id)
            }
        } ?: BackupPhase.IDLE

    internal suspend fun syncWithApi(
        c: Context,
        resolution: BackupResolution?,
        createApi: (PersonalAuthStorage, Installation) -> BackupApi,
    ): BackupPhase = withContext(Dispatchers.IO) {
        mutex.withLock {
            val priorStatus = report.value
            report.value = BackupStatus(BackupPhase.BUSY, lastSaved(c))
            try {
                val storage = PersonalAuthStorage(c)
                var installation = storage.paymentInstallation()
                val apiFor = { id: Installation -> createApi(storage, id) }
                val journal = prefs(c)
                if (journal.contains("recover_revision")) {
                    if (journal.getString("recover_id", null) == installation.id) {
                        try {
                            val id = apiFor(installation).recover(journal.getLong("recover_revision", -1))
                            storage.adoptRecoveredInstallation(installation, id)
                            installation = Installation(id, installation.secret)
                        } catch (failure: ServiceFailure) {
                            if (failure.status != 409) throw failure
                        }
                    }
                    clearRecovery(c)
                }
                val api = apiFor(installation)
                if (!journal.contains("revision")) {
                    // An existing signed-in phone may never have registered for payment analysis.
                    try { api.register() } catch (failure: ServiceFailure) {
                        if (failure.status !in setOf(403, 409)) throw failure
                    }
                }
                val remote = api.head()
                val uploads = BackupUploadJournal(journal)
                uploads.reconcile(remote)
                val revision = journal.getLong("revision", -1)
                val baseline = prefs(c).getString("digest", null)
                val change = prefs(c).getString("change", "")
                val repo = FinanceRepository.get(c)
                repo.exportBackup().use { local ->
                    val conflict = BackupConflict(local.digest, remote.revision, remote.sha256)
                    val choice = resolution?.takeIf { it.conflict == conflict }?.choice
                    val latest = remote.revision == revision && remote.sha256 == prefs(c).getString("remote_hash", "")
                    if (latest && local.digest == baseline && remote.revision > 0) {
                        acknowledge(c, remote, local.digest, change)
                        return@withLock report.value.phase
                    }
                    val replaceLocal = choice == BackupChoice.SERVER && remote.revision > 0
                    val automaticRestore = remote.revision > 0 && !latest &&
                        (revision < 0 && !local.hasData || revision >= 0 && remote.revision > revision && local.digest == baseline)
                    val scratch = File(c.cacheDir, "owner-backup-transfer")
                    // One transfer runs per process. Remove only this transfer's interrupted private staging.
                    scratch.deleteRecursively()
                    check(scratch.mkdirs())
                    try {
                        val file = File(scratch, "budget.fbp")
                        if (replaceLocal || automaticRestore) {
                            // Claim the verified owner installation before a long download outlives the sign-in window.
                            val bound = bind(c, installation, storage, api, remote.revision, revision < 0 || choice != null)
                            val partial = File(c.cacheDir, "owner-budget-download.part")
                            BackupTransfer(if (bound == installation) api else apiFor(bound)).download(remote, partial)
                            val parts = BackupArchive.unpack(partial, scratch)
                            repo.restoreBackup(parts.manifest, parts.blobs, local.digest)
                            acknowledge(c, remote, checksum(parts.manifest), change)
                            partial.delete()
                            com.finanstakip.app.capture.LiveJobs.schedule(c, 0)
                        } else {
                            BackupArchive.pack(file, local)
                            val matchesRemote = remote.revision > 0 && !latest &&
                                file.length() == remote.bytes && archiveHash(file) == remote.sha256
                            if (matchesRemote) {
                                bind(c, installation, storage, api, remote.revision, revision < 0 || choice != null)
                                acknowledge(c, remote, local.digest, change)
                            } else if (!latest && !(revision < 0 && remote.revision == 0L) && choice != BackupChoice.PHONE) {
                                report.value = BackupStatus(BackupPhase.CONFLICT, lastSaved(c), conflict)
                            } else {
                                val bound = bind(c, installation, storage, api, remote.revision, revision < 0 || choice != null)
                                val transfer = BackupTransfer(if (bound == installation) api else apiFor(bound))
                                val confirmed = transfer.upload(file, remote) { uploads.prepare(it, local.digest, change) }
                                acknowledge(c, confirmed, local.digest, change)
                            }
                        }
                    } finally {
                        scratch.deleteRecursively()
                    }
                }
            } catch (cancelled: CancellationException) {
                if (report.value.phase == BackupPhase.BUSY) {
                    report.value = if (pending(c)) BackupStatus(BackupPhase.PENDING, lastSaved(c)) else priorStatus
                }
                throw cancelled
            } catch (e: Exception) {
                val phase = when {
                    e is AuthRejected || e is ServiceFailure && e.status in setOf(401, 403) -> BackupPhase.SIGN_IN
                    e is BudgetManifestTooLarge || e is BackupSizeExceeded || e is ServiceFailure && e.status in setOf(413, 507) -> BackupPhase.LIMIT
                    else -> BackupPhase.PENDING
                }
                report.value = BackupStatus(phase, lastSaved(c))
            }
            report.value.phase
        }
    }

    private fun clearRecovery(c: Context) {
        check(prefs(c).edit().remove("recover_revision").remove("recover_id").commit())
    }

    private suspend fun bind(c: Context, current: Installation, storage: PersonalAuthStorage, api: BackupApi,
                             revision: Long, allowRecovery: Boolean): Installation {
        try {
            api.register()
            return current
        } catch (e: ServiceFailure) {
            if (!allowRecovery || e.status !in setOf(403, 409)) throw e
        }
        // Persist the intent before rotation. A lost response can still be recovered with the same new secret.
        check(prefs(c).edit().putString("recover_id", current.id).putLong("recover_revision", revision).commit())
        val id = api.recover(revision)
        storage.adoptRecoveredInstallation(current, id)
        clearRecovery(c)
        return Installation(id, current.secret)
    }

    private fun acknowledge(c: Context, head: BackupHead, digest: String, change: String?) {
        val firstSync = !prefs(c).contains("revision")
        BackupUploadJournal(prefs(c)).confirm(head, digest, change)
        if (firstSync) com.finanstakip.app.capture.LiveJobs.schedule(c, 0)
        report.value = BackupStatus(if (pending(c)) BackupPhase.PENDING else BackupPhase.SAVED, head.savedAt)
    }

    private fun archiveHash(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val block = ByteArray(32768)
            while (true) {
                val n = input.read(block)
                if (n < 0) break
                digest.update(block, 0, n)
            }
        }
        return digest.digest().hex()
    }
}
