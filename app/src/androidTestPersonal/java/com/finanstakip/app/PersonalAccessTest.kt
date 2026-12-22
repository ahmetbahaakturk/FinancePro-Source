package com.finanstakip.app

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersonalAccessTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun unrequestedCallbackCannotOpenBudget() {
        val activity = compose.activity
        val google = activity.getString(R.string.personal_auth_google)
        val denied = activity.getString(R.string.personal_auth_denied)
        val budgetMenu = activity.getString(R.string.nav_open_menu)
        compose.onNodeWithText(google).assertIsDisplayed()
        compose.onNodeWithContentDescription(budgetMenu).assertDoesNotExist()

        compose.activityRule.scenario.onActivity {
            val uri = Uri.parse("com.financepro.budget.personal://auth/callback?code=unrequested")
            it.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(it.packageName))
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasText(denied)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(denied).assertIsDisplayed()
        compose.onNodeWithContentDescription(budgetMenu).assertDoesNotExist()
    }
}
