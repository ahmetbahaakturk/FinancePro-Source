package com.finanstakip.app.forms

import androidx.compose.runtime.saveable.listSaver
import com.finanstakip.app.core.Attachment
import com.finanstakip.app.core.BankNotice
import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.defaultCurrency
import com.finanstakip.app.core.newId
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

internal data class TransactionDraft(
    val id: String = newId(),
    val kind: TransactionKind = TransactionKind.EXPENSE,
    val amount: DraftAmount = DraftAmount(),
    val currency: String = defaultCurrency(),
    val party: String = "",
    val category: String? = null,
    val date: LocalDate = LocalDate.now(),
    val time: LocalTime = LocalTime.now().withSecond(0).withNano(0),
    val description: String = "",
    val attachments: List<Attachment> = emptyList(),
    val debtId: String? = null,
    val paymentAmount: DraftAmount = DraftAmount(),
    val partial: Boolean = false,
    val rememberName: Boolean = false,
) {
    companion object {
        // Persist the user-entered strings so a locale change or opening another screen
        // does not discard the amount, selected debt, or device-local attachment handles.
        val Saver = listSaver<TransactionDraft, Any>(
            save = {
                listOf(
                    it.id, it.kind.name, it.amount.text, it.currency, it.party, it.category.orEmpty(),
                    it.date.toString(), it.time.toString(), it.description, it.debtId.orEmpty(),
                    it.paymentAmount.text, it.partial, it.rememberName,
                    ArrayList(it.attachments.flatMap { file -> listOf(file.id, file.name, file.mimeType) }),
                    it.amount.localeTag, it.paymentAmount.localeTag,
                )
            },
            restore = { data ->
                TransactionDraft(
                    id = data[0] as String,
                    kind = TransactionKind.valueOf(data[1] as String),
                    amount = DraftAmount(data[2] as String, (data.getOrNull(14) as? String).orEmpty()),
                    currency = data[3] as String,
                    party = data[4] as String,
                    category = (data[5] as String).ifEmpty { null },
                    date = LocalDate.parse(data[6] as String),
                    time = LocalTime.parse(data[7] as String),
                    description = data[8] as String,
                    debtId = (data[9] as String).ifEmpty { null },
                    paymentAmount = DraftAmount(data[10] as String, (data.getOrNull(15) as? String).orEmpty()),
                    partial = data[11] as Boolean,
                    rememberName = data[12] as Boolean,
                    attachments = (data[13] as List<*>).filterIsInstance<String>().chunked(3)
                        .filter { it.size == 3 }.map { Attachment(it[0], it[1], it[2]) },
                )
            },
        )
    }
}

internal fun initialTransactionDraft(
    original: Transaction?,
    linked: Debt?,
    notice: BankNotice?,
    locale: Locale,
    initialCurrency: String? = null,
): TransactionDraft = when {
    original != null -> TransactionDraft(
        id = original.id,
        kind = original.kind,
        amount = DraftAmount.fromMinorUnits(original.amount, original.currency, locale),
        currency = original.currency,
        party = original.party,
        category = original.category,
        date = original.date,
        time = original.time,
        description = original.description,
        attachments = original.attachments,
        debtId = original.debtId,
        paymentAmount = DraftAmount.fromMinorUnits(original.amount, original.currency, locale),
        partial = original.kind.isDebt,
    )
    linked != null -> TransactionDraft(
        kind = if (linked.receivable) TransactionKind.DEBT_RECEIVED else TransactionKind.DEBT_PAID,
        debtId = linked.id,
    )
    notice != null -> {
        val code = notice.currency ?: defaultCurrency()
        TransactionDraft(
            amount = notice.amount?.let { DraftAmount.fromMinorUnits(it, code, locale) } ?: DraftAmount(),
            currency = code,
            date = notice.date,
            time = notice.time,
        )
    }
    else -> TransactionDraft(currency = initialCurrency ?: defaultCurrency())
}
