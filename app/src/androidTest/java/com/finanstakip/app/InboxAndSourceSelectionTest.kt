package com.finanstakip.app

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.BankNotice
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.Preferences
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.notifications.NotificationsScreen
import com.finanstakip.app.settings.InstalledApp
import com.finanstakip.app.settings.InstalledAppsPicker
import com.finanstakip.app.settings.SettingsAction
import com.finanstakip.app.settings.SettingsDialog
import com.finanstakip.app.ui.theme.FinanceProTheme
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InboxAndSourceSelectionTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun selectedAppsSurviveDifferentSearchesUntilAppliedTogether() {
        val apps = listOf(InstalledApp("test.cafe", "Café", null), InstalledApp("test.market", "Market", null))
        val applied = AtomicReference<Set<String>>()
        compose.setContent {
            FinanceProTheme {
                InstalledAppsPicker(apps, Locale.US, saving = false, failed = false, onClose = {}, onApply = applied::set)
            }
        }
        val query = compose.onNode(hasSetTextAction())
        query.performTextReplacement("cafe")
        compose.onNodeWithText("Café").assertIsOff().performClick().assertIsOn()
        query.performTextReplacement("market")
        compose.onNodeWithText("Market").performClick().assertIsOn()
        assertNull(applied.get())
        compose.onNodeWithText(context.getString(R.string.source_apply, 2)).performClick()
        assertEquals(setOf("test.cafe", "test.market"), applied.get())
    }

    @Test
    fun tallRemovalDialogKeepsBothActionsReachable() {
        compose.setContent {
            FinanceProTheme {
                SettingsDialog(R.string.notice_manage_apps, onClose = {}) {
                    Spacer(Modifier.height(1600.dp))
                    SettingsAction(R.string.counterparty_delete, onClick = {})
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.counterparty_delete)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.common_cancel)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun repeatedIgnoreKeepsOneUndoAcrossScreenRecreation() {
        val notice = BankNotice("sample", "sample.bank", "Bank", "Example", LocalDate.now(), LocalTime.NOON)
        val state = FinanceState(notices = listOf(notice), settings = Preferences(demoMode = true))
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        try {
            val restoration = StateRestorationTester(compose)
            restoration.setContent {
                val budget by repository.state.collectAsState()
                FinanceProTheme { NotificationsScreen(budget, repository, onApprove = {}, onOpenBankApps = {}) }
            }
            compose.onNodeWithText(context.getString(R.string.notice_ignore))
                .performSemanticsAction(SemanticsActions.OnClick) { click -> click(); click() }
            compose.waitUntil(5_000) { repository.state.value.notices.isEmpty() }
            val undoLabel = context.getString(R.string.inbox_undo)
            compose.onNodeWithText(undoLabel).assertIsDisplayed()
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText(undoLabel).performClick()
            compose.waitUntil(5_000) { repository.state.value.notices == listOf(notice) }
            compose.onNodeWithText(context.getString(R.string.record_local_save_error)).assertDoesNotExist()
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun anUndoRestoresOnlyItsOwnIgnoredNoticeAndCannotResurrectARecordedPayment() = runBlocking {
        val date = LocalDate.of(2026, 11, 20)
        val notice = BankNotice("n1", "sample.bank", "Bank", "Example", date, LocalTime.NOON)
        val earlier = notice.copy(id = "n2", date = date.minusDays(1))
        val data = PreviewData(FinanceState(notices = listOf(notice, earlier)), emptyMap())
        val repository = FinanceRepository.preview(context, data)
        val payment = Transaction(
            kind = TransactionKind.EXPENSE, amount = 200, currency = "TRY",
            party = "Sample", date = date, time = LocalTime.NOON,
        )
        try {
            val undo = checkNotNull(repository.dismissNoticeWithUndo(notice.id))
            assertNull(repository.dismissNoticeWithUndo(notice.id))
            assertFalse(repository.saveTransaction(payment, noticeId = notice.id))
            assertEquals(listOf(earlier), repository.snapshot().notices)
            assertTrue(undo())
            assertEquals(listOf(notice, earlier), repository.snapshot().notices)
            assertTrue(repository.saveTransaction(payment, noticeId = notice.id))
            assertFalse(undo())
            assertNull(repository.dismissNoticeWithUndo(notice.id))
            assertEquals(listOf(earlier), repository.snapshot().notices)
        } finally {
            repository.discardPreview()
        }
    }
}
