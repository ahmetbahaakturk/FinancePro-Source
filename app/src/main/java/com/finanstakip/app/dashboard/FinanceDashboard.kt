package com.finanstakip.app.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.EditionPossibleNamesShortcut
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.Transaction
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun FinanceDashboard(
    state: FinanceState,
    repository: FinanceRepository,
    isHistory: Boolean,
    listCurrency: String,
    onOpenHistory: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenDebts: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenNames: () -> Unit,
    onOpenNotifications: () -> Unit,
    onDelete: (String, () -> Unit) -> Unit,
    initialDetailsId: String? = null,
    onOpenSample: (() -> Unit)? = null,
    onOpenPossibleNames: () -> Unit = {},
) {
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val horizontalPadding = if (configuration.screenWidthDp <= 360) 14.dp else 18.dp
    val today = LocalDate.now()
    val focus = LocalFocusManager.current
    val pageSize = if (isHistory) 20 else 5
    var visibleCount by rememberSaveable(isHistory) { mutableIntStateOf(pageSize) }
    var filters by rememberSaveable(isHistory, stateSaver = HistoryFilters.saver) { mutableStateOf(HistoryFilters()) }
    var search by rememberSaveable(isHistory) { mutableStateOf("") }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var showView by rememberSaveable { mutableStateOf(false) }
    var detailsId by rememberSaveable(initialDetailsId) { mutableStateOf(initialDetailsId) }
    val scope = rememberCoroutineScope()
    val transactions = remember(state.transactions) {
        state.transactions.sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.time })
    }
    var currentCurrency by rememberSaveable { mutableStateOf(listCurrency) }
    val chart = rememberChartSelection(listCurrency, today)
    val filtersToApply = if (currentCurrency == listCurrency) filters else filters.copy(minAmount = null, maxAmount = null)
    LaunchedEffect(listCurrency) {
        if (currentCurrency != listCurrency) {
            filters = filtersToApply
            currentCurrency = listCurrency
            visibleCount = pageSize
        }
    }
    val hasFilters = filtersToApply != HistoryFilters()
    val chartLimited = !isHistory && (chart.selectedDay != null || chart.selectedCategories.isNotEmpty())
    val selectedDay = chart.selectedDay
    val selectedCategories = chart.selectedCategories
    val categoryKind = chart.kind
    val startOfRange = chart.startOfRange(today)
    val query = search.trim().lowercase(locale)
    val matching = remember(
        transactions, listCurrency, filtersToApply, today, isHistory, selectedDay, selectedCategories,
        categoryKind, startOfRange, query, locale,
    ) {
        transactions.filter { row ->
            row.currency == listCurrency && filtersToApply.matches(row, today) &&
                (!chartLimited || chart.matches(row, today)) &&
                (query.isEmpty() || row.party.lowercase(locale).contains(query) ||
                    row.description.lowercase(locale).contains(query))
        }
    }
    val firstRun = !isHistory && transactions.isEmpty() && state.plans.none { it.active }
    val visible = remember(matching, visibleCount) { matching.take(visibleCount) }
    val expandInline = isHistory || chartLimited || hasFilters
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = horizontalPadding, top = 15.dp, end = horizontalPadding, bottom = 20.dp),
    ) {
        item(key = "heading") { DashboardHeading(isHistory) }
        if (isHistory) {
            item(key = "search") { HistorySearch(search) { search = it; visibleCount = pageSize } }
        } else {
            if (!state.settings.demoMode) item(key = "possible-names") {
                EditionPossibleNamesShortcut(state, onOpenPossibleNames)
            }
            item(key = "overview") {
                if (firstRun) {
                    FirstTransactionCard(onAdd, onOpenSample)
                } else {
                    Column(Modifier.padding(top = 12.dp)) {
                        DashboardCharts(state, chart, listCurrency, today, locale) { visibleCount = pageSize }
                    }
                }
            }
            item(key = "shortcuts") { DashboardShortcuts(onOpenDebts, onOpenRecurring, onOpenNames) }
            if (state.notices.isNotEmpty()) {
                item(key = "inbox") { NotificationShortcut(state.notices.size, locale, onOpenNotifications) }
            }
        }
        if (!firstRun) {
            item(key = "controls") {
                Column(Modifier.padding(top = 15.dp, bottom = 10.dp)) {
                    HistoryControls(
                        isHistory, if (isHistory) null else chart.selectedDay,
                        historyFilterSummary(filtersToApply, listCurrency, locale),
                        if (isHistory) emptyList() else selectedCategories, locale,
                        onFilter = { showFilter = true },
                        onView = { showView = true },
                        onClearDay = {
                            chart.selectedDay = null
                            visibleCount = pageSize
                        },
                    )
                }
            }
            if (visible.isEmpty()) {
                item(key = "empty") {
                    val restricted = query.isNotEmpty() || hasFilters || chartLimited
                    val message = when {
                        query.isNotEmpty() || hasFilters || (!isHistory && selectedCategories.isNotEmpty()) ->
                            stringResource(R.string.transaction_list_no_match)
                        chartLimited -> stringResource(R.string.cashflow_empty_day)
                        transactions.isNotEmpty() -> stringResource(R.string.dashboard_empty_currency, listCurrency)
                        else -> stringResource(R.string.transaction_none)
                    }
                    Surface(shape = MaterialTheme.shapes.medium) {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text(message, style = MaterialTheme.typography.bodyMedium)
                            if (restricted) {
                                DashboardButton(stringResource(R.string.dashboard_clear_restrictions), {
                                    focus.clearFocus()
                                    filters = HistoryFilters()
                                    search = ""
                                    chart.selectedCategories = emptyList()
                                    chart.selectedDay = null
                                    visibleCount = pageSize
                                })
                            } else {
                                DashboardButton(stringResource(R.string.transaction_add), onAdd, icon = "plus")
                            }
                        }
                    }
                }
            } else {
                historyRows(visible, state.settings, today, locale, onDelete) { detailsId = it.id }
            }
        }
        if (visible.size < matching.size) {
            item(key = "more") {
                DashboardButton(
                    text = stringResource(if (expandInline) R.string.transactions_show_more else R.string.nav_all_transactions),
                    onClick = { if (expandInline) visibleCount += pageSize else onOpenHistory() },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
        }
        if (!isHistory && state.settings.demoMode) item(key = "banner") { DashboardAdPreview() }
    }
    if (showFilter) {
        FilterDialog(filtersToApply, listCurrency, locale, {
            filters = it
            visibleCount = pageSize
            showFilter = false
        }, { showFilter = false })
    }
    if (showView) {
        val preview = matching.firstOrNull() ?: transactions.firstOrNull { it.currency == listCurrency }
        HistoryViewDialog(state.settings, locale, preview, { draft ->
            showView = false
            scope.launch {
                repository.updateSettings { old ->
                    old.copy(
                        showIcons = draft.showIcons, showDetails = draft.showDetails,
                        showDate = draft.showDate, fontScale = draft.fontScale,
                    )
                }
            }
        }, { showView = false })
    }
    val activeDetails = remember(transactions, detailsId) {
        detailsId?.let { id -> transactions.firstOrNull { it.id == id } }
    }
    if (activeDetails != null) {
        val savedState by repository.state.collectAsState()
        val edit = if (savedState.transactions.any { it.id == activeDetails.id }) {
            {
                detailsId = null
                onEdit(activeDetails.id)
            }
        } else null
        TransactionDetail(
            activeDetails, locale, repository::openAttachment, repository::attachmentUri, edit,
            onDismiss = { detailsId = null },
        )
    }
}
