package com.finanstakip.app.demo

import android.content.Context
import com.finanstakip.app.R
import com.finanstakip.app.core.Attachment
import com.finanstakip.app.core.BankNotice
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.Preferences
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.formatMoney
import java.time.LocalDate

    internal fun demoBudget(context: Context, today: LocalDate = LocalDate.now()): PreviewData {
    val cashFlow = demoCashFlow(context, today)
    val debts = demoDebts(context, today)
    val transactions = cashFlow.transactions + debts.payments
    val documents = mutableMapOf<Attachment, String>()
    return PreviewData(
        state = FinanceState(
            transactions = attachSampleDocuments(context, transactions, documents),
            debts = debts.debts,
            plans = cashFlow.plans,
            names = debts.names,
            notices = demoInbox(context, today).sortedWith(
                compareByDescending<BankNotice> { it.date }.thenByDescending { it.time },
            ),
            settings = Preferences(demoMode = true),
        ),
        documents = documents,
    )
}

private fun attachSampleDocuments(
    context: Context,
    transactions: List<Transaction>,
    documents: MutableMap<Attachment, String>,
): List<Transaction> {
    val latestExpenses = transactions.filter { it.kind == TransactionKind.EXPENSE }
        .sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.time })
        .distinctBy { it.currency }
        .mapTo(mutableSetOf()) { it.id }
    val locale = context.resources.configuration.locales[0]
    return transactions.map { transaction ->
        if (transaction.id !in latestExpenses) return@map transaction
        val code = transaction.currency
        val attachment = Attachment("demo-document-$code", "$code-01.txt", "text/plain")
        documents[attachment] = listOf(
            context.getString(R.string.common_sample_data),
            transaction.party,
            formatMoney(transaction.amount, code, locale),
            transaction.date.toString(),
            transaction.description,
        ).filter(String::isNotBlank).joinToString("\n")
        transaction.copy(attachments = transaction.attachments + attachment)
    }
}
