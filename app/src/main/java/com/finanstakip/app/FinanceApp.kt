package com.finanstakip.app

import android.app.Activity
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionArgs
import com.finanstakip.app.core.budgetCurrency
import com.finanstakip.app.core.newId
import com.finanstakip.app.dashboard.FinanceDashboard
import com.finanstakip.app.demo.BudgetSession
import com.finanstakip.app.demo.PreviewBudgetModel
import com.finanstakip.app.forms.DebtHistoryScreen
import com.finanstakip.app.forms.DebtsScreen
import com.finanstakip.app.forms.RecurringScreen
import com.finanstakip.app.forms.SavedNamesScreen
import com.finanstakip.app.forms.TransactionForm
import com.finanstakip.app.notifications.NotificationsScreen
import com.finanstakip.app.settings.BankAppsScreen
import com.finanstakip.app.settings.MoreScreen
import com.finanstakip.app.ui.AdPreview
import com.finanstakip.app.ui.theme.FinanceProTheme
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
internal fun FinanceApp(repository: FinanceRepository, preview: PreviewBudgetModel) {
    val state by repository.state.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resultRegistryOwner = LocalActivityResultRegistryOwner.current
    val dark = state.settings.darkMode ?: isSystemInDarkTheme()
    val locale = remember(state.settings.language) { financeLocale(state.settings.language) }
    val localizedContext = remember(context, configuration, locale, dark) {
        // Keep the Activity reachable for Android pickers while using localized resources.
        ContextThemeWrapper(context, if (dark) R.style.Theme_FinancePro_Dark else R.style.Theme_FinancePro).apply {
            applyOverrideConfiguration(Configuration(configuration).apply {
                setLocale(locale)
                setLayoutDirection(locale)
            })
        }
    }
    val direction = if (locale.language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
    SideEffect {
        val window = (context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalActivityResultRegistryOwner provides checkNotNull(resultRegistryOwner),
        LocalConfiguration provides localizedContext.resources.configuration,
        // Dialog windows can replace LocalContext. Bind stringResource to the selected app language.
        LocalResources provides localizedContext.resources,
        LocalLayoutDirection provides direction,
    ) {
        FinanceProTheme(darkTheme = dark) {
            BudgetStartup(repository) {
                BudgetSession(state, repository, preview) { visibleState, budgetRepository ->
                    if (budgetRepository === repository) {
                        FinanceScaffold(visibleState, budgetRepository, repository, dark)
                    } else {
                        BudgetStartup(budgetRepository) {
                            FinanceScaffold(visibleState, budgetRepository, repository, dark)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FinanceScaffold(
    state: FinanceState,
    repository: FinanceRepository,
    preferencesRepository: FinanceRepository,
    dark: Boolean,
) {
    val scope = rememberCoroutineScope()
    val holder = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    var routes by rememberSaveable { mutableStateOf<List<String>>(arrayListOf(Route.HOME.tabEntry())) }
    var savedSincePreview by rememberSaveable { mutableStateOf(0) }
    var showAdPreview by rememberSaveable { mutableStateOf(false) }
    var historyEntry by rememberSaveable { mutableStateOf(Route.HISTORY.tabEntry()) }
    var addReturnTab by rememberSaveable { mutableStateOf(Route.HOME) }
    var createdDebtResult by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    val current = routes.last()
    var editorBusy by remember(current) { mutableStateOf(false) }
    val route = Route.fromEntry(current)
    val argument = current.substringAfter('|').substringBefore('|')
    val currency = remember(state.transactions, state.plans, state.settings.listCurrency) { state.budgetCurrency() }
    val savedLabel = stringResource(if (route == Route.EDIT) R.string.transaction_updated else R.string.transaction_saved)
    val viewLabel = stringResource(R.string.record_details)
    val deletedLabel = stringResource(R.string.transaction_deleted)
    val undoLabel = stringResource(R.string.inbox_undo)
    val saveError = stringResource(R.string.record_local_save_error)
    val undoError = stringResource(R.string.transaction_undo_failed)
    var confirmExitSample by rememberSaveable { mutableStateOf(false) }
    fun setSampleBudget(enabled: Boolean) {
        scope.launch { preferencesRepository.updateSettings { it.copy(demoMode = enabled) } }
    }
    fun requestSampleBudget(enabled: Boolean) {
        if (enabled) setSampleBudget(true) else confirmExitSample = true
    }

    fun open(target: Route, value: String = "") {
        snackbar.currentSnackbarData?.dismiss()
        routes = ArrayList(routes + target.entry(value))
    }

    fun selectTab(target: Route) {
        val previous = routes
        if (previous.size == 1 && Route.fromEntry(previous.first()) == target) return
        snackbar.currentSnackbarData?.dismiss()
        if (target == Route.ADD) addReturnTab = Route.fromEntry(previous.first())
        previous.drop(1).forEach(holder::removeState)
        val entry = if (target == Route.HISTORY) historyEntry else target.tabEntry()
        routes = arrayListOf(entry)
    }

    fun goBack() {
        snackbar.currentSnackbarData?.dismiss()
        val previous = routes
        if (previous.size > 1) {
            holder.removeState(previous.last())
            routes = ArrayList(previous.dropLast(1))
        } else if (Route.fromEntry(previous.first()) == Route.ADD) {
            // Switching tabs pauses a draft. Only an explicit exit or successful save clears it.
            holder.removeState(previous.first())
            selectTab(addReturnTab)
        } else {
            selectTab(Route.HOME)
        }
    }

    fun afterSave(transaction: Transaction) {
        if (state.settings.demoMode) {
            savedSincePreview++
            if (savedSincePreview >= 5) {
                savedSincePreview = 0
                showAdPreview = true
            }
        }
        goBack()
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(savedLabel, actionLabel = viewLabel, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) {
                repository.updateSettings { it.copy(listCurrency = transaction.currency) }
                routes.drop(1).forEach(holder::removeState)
                holder.removeState(historyEntry)
                historyEntry = Route.HISTORY.entry(transaction.id)
                routes = arrayListOf(historyEntry)
            }
        }
    }

    fun deleteTransaction(id: String, onFailure: () -> Unit) {
        scope.launch {
            var requestedUndo = false
            val completed = repository.deleteTransaction(id) {
                snackbar.currentSnackbarData?.dismiss()
                requestedUndo = snackbar.showSnackbar(deletedLabel, actionLabel = undoLabel,
                    duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
                requestedUndo
            }
            if (!completed) {
                if (!requestedUndo) onFailure()
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(if (requestedUndo) undoError else saveError)
            }
        }
    }

    BackHandler(enabled = routes.size > 1 || route != Route.HOME) { goBack() }
    FinanceDrawer(route, state.notices.size, ::selectTab) { openMenu ->
        Scaffold(
            modifier = Modifier.imePadding(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                if (routes.size == 1) FinanceHeader(
                    demoMode = state.settings.demoMode,
                    currency = currency,
                    showCurrency = route == Route.HOME || route == Route.HISTORY,
                    dark = dark,
                    menuEnabled = !editorBusy,
                    onOpenMenu = openMenu,
                    onExitSample = { requestSampleBudget(false) },
                    onTheme = {
                        scope.launch { preferencesRepository.updateSettings { it.copy(darkMode = !dark) } }
                    },
                    onCurrency = { code ->
                        scope.launch { repository.updateSettings { it.copy(listCurrency = code) } }
                    },
                ) else if (state.settings.demoMode) SampleBudgetStrip()
            },
        ) { padding ->
            Surface(
                modifier = Modifier.fillMaxSize().padding(padding),
                color = MaterialTheme.colorScheme.background,
            ) {
                holder.SaveableStateProvider(current) {
                    when (route) {
                        Route.HOME, Route.HISTORY -> FinanceDashboard(
                            state = state,
                            repository = repository,
                            isHistory = route == Route.HISTORY,
                            listCurrency = currency.selected,
                            onOpenPossibleNames = { open(Route.POSSIBLE_NAMES) },
                            onOpenSample = { requestSampleBudget(true) },
                            initialDetailsId = argument.takeIf { route == Route.HISTORY && it.isNotEmpty() },
                            onOpenHistory = { selectTab(Route.HISTORY) },
                            onDelete = ::deleteTransaction,
                            onAdd = { selectTab(Route.ADD) },
                            onEdit = { id -> if (state.transactions.any { it.id == id }) open(Route.EDIT, id) },
                            onOpenDebts = { open(Route.DEBTS) },
                            onOpenRecurring = { open(Route.RECURRING) },
                            onOpenNames = { open(Route.NAMES) },
                            onOpenNotifications = { selectTab(Route.NOTIFICATIONS) },
                        )
                        Route.ADD, Route.EDIT, Route.PAYMENT, Route.NOTICE_TRANSACTION -> TransactionForm(
                            state = state,
                            repository = repository,
                            args = TransactionArgs(
                                transactionId = argument.takeIf { route == Route.EDIT },
                                debtId = argument.takeIf { route == Route.PAYMENT },
                                noticeId = argument.takeIf { route == Route.NOTICE_TRANSACTION },
                            ),
                            onBack = { goBack() },
                            onNewDebt = { open(Route.NEW_DEBT, it.toString()) },
                            onManageNames = { open(Route.NAMES) },
                            onSaved = ::afterSave,
                            initialCurrency = currency.selected.takeIf { currency.options.isNotEmpty() },
                            onBusyChange = { editorBusy = it },
                            createdDebtId = createdDebtResult?.takeIf { it.first == current }?.second,
                            onDebtResultConsumed = { createdDebtResult = null },
                        )
                        Route.DEBTS, Route.NEW_DEBT -> DebtsScreen(
                            state = state,
                            repository = repository,
                            initialReceivable = argument.toBooleanStrictOrNull(),
                            openForm = { open(Route.PAYMENT, it) },
                            onOpenHistory = { open(Route.DEBT_HISTORY) },
                            initialNewDebt = argument.toBooleanStrictOrNull().takeIf { route == Route.NEW_DEBT },
                            onBack = { goBack() },
                            onCreatedFromEntry = { debt ->
                                // Deliver to the exact form that opened the editor, including a notification draft.
                                createdDebtResult = routes[routes.lastIndex - 1] to debt.id
                                goBack()
                            },
                        )
                        Route.DEBT_HISTORY -> DebtHistoryScreen(state, repository) { goBack() }
                        Route.RECURRING -> RecurringScreen(state, repository) { goBack() }
                        Route.POSSIBLE_NAMES -> EditionPossibleNames(state, repository) { goBack() }
                        Route.NAMES -> SavedNamesScreen(state, repository) { goBack() }
                        Route.NOTIFICATIONS -> NotificationsScreen(
                            state, repository,
                            onApprove = { open(Route.NOTICE_TRANSACTION, it) },
                            onOpenBankApps = { if (!state.settings.demoMode) open(Route.BANK_APPS) },
                        )
                        Route.CAPTURE_PERMISSIONS -> EditionCapturePermissions(
                            state.settings.trackedApps.size, { open(Route.BANK_APPS) }, ::goBack,
                        )
                        Route.MORE -> MoreScreen(
                            state, preferencesRepository,
                            onDemoModeChange = ::requestSampleBudget,
                            onOpenPermissions = { open(Route.CAPTURE_PERMISSIONS) },
                            onOpenBankApps = { if (!state.settings.demoMode) open(Route.BANK_APPS) },
                            onOpenDebts = { open(Route.DEBTS) },
                            onOpenRecurring = { open(Route.RECURRING) },
                            onOpenNames = { open(Route.NAMES) },
                        )
                        Route.BANK_APPS -> BankAppsScreen(state, repository) { goBack() }
                    }
                }
            }
        }
    }

    if (confirmExitSample) {
        AlertDialog(
            onDismissRequest = { confirmExitSample = false },
            title = { Text(stringResource(R.string.sample_exit)) },
            text = { Text(stringResource(R.string.sample_exit_message)) },
            confirmButton = {
                TextButton(onClick = { confirmExitSample = false; setSampleBudget(false) }) {
                    Text(stringResource(R.string.sample_exit_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmExitSample = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
    if (showAdPreview) AdPreview(onClose = { showAdPreview = false })
}

internal enum class Route {
    HOME, HISTORY, ADD, NOTIFICATIONS, MORE, EDIT, PAYMENT, NOTICE_TRANSACTION, DEBTS,
    NEW_DEBT, DEBT_HISTORY, RECURRING, NAMES, BANK_APPS, POSSIBLE_NAMES, CAPTURE_PERMISSIONS;

    fun tabEntry(): String = "$name||tab"

    fun entry(argument: String = ""): String = "$name|$argument|${newId()}"

    companion object {
        fun fromEntry(entry: String): Route = valueOf(entry.substringBefore('|'))
    }
}

private fun financeLocale(language: String): Locale = Locale.forLanguageTag(
    when (language) {
        "en" -> "en-US"
        "tr" -> "tr-TR"
        "es" -> "es-ES"
        "de" -> "de-DE"
        "fr" -> "fr-FR"
        "id" -> "id-ID"
        "ar" -> "ar-SA-u-ca-gregory"
        else -> language
    },
)
