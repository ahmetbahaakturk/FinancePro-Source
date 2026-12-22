package com.finanstakip.app

import android.content.res.Configuration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.demo.PreviewBudgetModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class FinanceNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun openMenu() {
        compose.onNodeWithTag("finance-open-menu").performClick()
        compose.waitForIdle()
    }

    @Test
    fun drawerOpensFromEveryMainDestinationAndBackClosesIt() {
        for (tab in listOf("MORE", "HISTORY", "ADD", "NOTIFICATIONS", "HOME")) {
            openMenu()
            compose.onNodeWithTag("finance-tab-$tab").performTouchInput { click() }
            openMenu()
            compose.onNodeWithTag("finance-tab-$tab").assertIsSelected()
            Espresso.pressBack()
            compose.onNodeWithTag("finance-open-menu").assertIsDisplayed()
        }
    }

    @Test
    fun addDraftSurvivesChangingTabsAndRecreation() {
        val add = compose.onNodeWithTag("finance-tab-ADD")
        openMenu()
        add.performClick()
        val amount = compose.onAllNodes(hasSetTextAction()).onFirst()
        amount.performClick().performTextInput("32.75")
        Espresso.closeSoftKeyboard()
        compose.waitForIdle()
        openMenu()
        compose.onNodeWithTag("finance-tab-HOME").performClick()
        compose.activityRule.scenario.recreate()
        openMenu()
        add.performClick()
        amount.assertTextContains("32.75")
    }

    @Test
    fun sampleEditsSurviveRotationAndExpireOnExit() {
        val live = FinanceRepository.get(compose.activity)
        val original = runBlocking { live.snapshot() }
        val configuration = Configuration(compose.activity.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(original.settings.language))
        }
        val resources = compose.activity.createConfigurationContext(configuration).resources
        val sampleHeader = hasClickAction() and hasText(resources.getString(R.string.app_name)) and
            hasText(resources.getString(R.string.common_sample_data))
        val leave = resources.getString(R.string.sample_exit_action)
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[PreviewBudgetModel::class.java] }
        val moreTab = hasTestTag("finance-tab-MORE")
        try {
            runBlocking { live.updateSettings { it.copy(demoMode = false) } }
            // More belongs to each session separately. Wait for the personal scaffold before opening it.
            compose.waitUntil(5_000) {
                model.repository == null && compose.onAllNodes(hasTestTag("finance-open-menu")).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(sampleHeader).fetchSemanticsNodes().isEmpty()
            }
            openMenu()
            compose.onNode(moreTab).performClick()
            val sampleSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
            compose.onNode(sampleSwitch).assertIsOff().performScrollTo().performClick()
            compose.waitUntil(5_000) { model.repository != null }
            val preview = checkNotNull(model.repository)
            val notice = runBlocking { preview.snapshot().notices.first() }
            assertTrue(runBlocking { preview.dismissNotice(notice.id) })
            compose.activityRule.scenario.recreate()
            val restored = compose.runOnIdle { ViewModelProvider(compose.activity)[PreviewBudgetModel::class.java] }
            assertTrue(runBlocking { checkNotNull(restored.repository).snapshot().notices.none { it.id == notice.id } })
            compose.waitUntil(5_000) { compose.onAllNodes(sampleHeader).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(sampleHeader).performClick()
            compose.onNodeWithText(leave).performClick()
            compose.waitUntil(5_000) { restored.repository == null }
            assertEquals(original.copy(settings = original.settings.copy(demoMode = false)), runBlocking { live.snapshot() })
        } finally {
            runBlocking { live.updateSettings { it.copy(demoMode = original.settings.demoMode) } }
        }
    }
}
