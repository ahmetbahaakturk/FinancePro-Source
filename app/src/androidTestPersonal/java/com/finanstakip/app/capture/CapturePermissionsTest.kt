package com.finanstakip.app.capture

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import com.finanstakip.app.FinanceApp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.Preferences
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.demo.PreviewBudgetModel
import com.finanstakip.app.ui.theme.FinanceProTheme
import java.util.Locale
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CapturePermissionsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun personalMoreOpensPermissionsAndComesBackFromBankSelection() {
        val context = compose.activity
        val tr = Locale.forLanguageTag("tr-TR")
        val labels = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(tr) })
        val settings = Preferences(language = "tr", trackedApps = setOf("com.android.settings"))
        val repository = FinanceRepository.preview(context, PreviewData(FinanceState(settings = settings), emptyMap()))
        try {
            compose.setContent { FinanceApp(repository, remember { PreviewBudgetModel() }) }
            compose.onNodeWithTag("finance-open-menu").performClick()
            compose.onNodeWithTag("finance-tab-MORE").performClick()
            compose.onNodeWithText(labels.getString(R.string.capture_permissions_title)).performScrollTo().performClick()
            val banks = compose.onNodeWithText(labels.getString(R.string.capture_permissions_banks, 1))
            banks.performScrollTo().performClick()
            compose.onNodeWithText(labels.getString(R.string.bank_apps_title)).assertIsDisplayed()
            compose.onNodeWithText(labels.getString(R.string.form_back)).performClick()
            banks.performScrollTo().assertIsDisplayed()
        } finally {
            repository.discardPreview()
        }
    }

    @Test fun smsSwitchHandlesDenialCancellationAndSettingsGrant() {
        val activity = compose.activity
        val preferences = "fixture-permissions-" + UUID.randomUUID()
        var granted = false
        val context = object : ContextWrapper(activity) {
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int =
                if (permission != Manifest.permission.RECEIVE_SMS) super.checkPermission(permission, pid, uid)
                else if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED

            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                super.getSharedPreferences(if (name == "personal_live_capture") preferences else name, mode)
        }
        val requests = PermissionRequests()
        val sms = compose.onNodeWithText(activity.getString(R.string.capture_permissions_sms))
        val push = compose.onNodeWithText(activity.getString(R.string.capture_permissions_push))
        try {
            compose.setContent {
                CompositionLocalProvider(LocalContext provides context, LocalActivityResultRegistryOwner provides requests) {
                    FinanceProTheme { LiveSettings(0, {}, {}, hasKey = { true }) }
                }
            }
            sms.assertIsOff().performClick()
            assertEquals(Manifest.permission.RECEIVE_SMS, requests.input)
            compose.runOnIdle { requests.replySms(false) }
            sms.assertIsOff()
            compose.onNodeWithText(activity.getString(R.string.capture_permissions_sms_retry)).assertIsDisplayed()
            sms.performClick()
            val appSettings = requests.input as Intent
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appSettings.action)
            assertEquals("package:" + activity.packageName, appSettings.dataString)
            compose.runOnIdle { requests.returnFromSettings() }
            sms.assertIsOff()
            sms.performClick()
            compose.runOnIdle {
                granted = true
                requests.returnFromSettings()
            }
            compose.waitUntil { LiveIntake.selected(context, LiveIntake.SMS) }
            sms.assertIsOn()
            push.assertIsOff()
        } finally {
            activity.deleteSharedPreferences(preferences)
        }
    }

    @Test fun eachGrantCompletesOnlyItsOwnSwitchIncludingAfterRecreation() {
        val requests = PermissionRequests()
        val granted = mutableSetOf<String>()
        val enabled = mutableListOf<String>()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides requests) {
                val enable = rememberEnableTracking(granted::contains, { enabled.add(it) }, {})
                androidx.compose.foundation.layout.Column {
                    listOf(LiveIntake.SMS, LiveIntake.PUSH).forEach { source ->
                        TextButton(onClick = { enable(source) }) { Text(source) }
                    }
                }
            }
        }
        val sms = compose.onNodeWithText(LiveIntake.SMS)
        val push = compose.onNodeWithText(LiveIntake.PUSH)
        sms.performClick()
        compose.runOnIdle {
            granted.add(LiveIntake.SMS)
            requests.replySms(true)
        }
        assertEquals(listOf(LiveIntake.SMS), enabled)
        push.performClick()
        val intent = requests.input as Intent
        assertEquals(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS else Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, intent.action)
        assertEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        compose.runOnIdle { requests.returnFromSettings() }
        assertEquals(listOf(LiveIntake.SMS), enabled)
        push.performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            granted.add(LiveIntake.PUSH)
            requests.returnFromSettings()
        }
        assertEquals(listOf(LiveIntake.SMS, LiveIntake.PUSH), enabled)
        val launches = requests.launches
        push.performClick()
        assertEquals(launches, requests.launches)
        assertEquals(LiveIntake.PUSH, enabled.last())
        assertEquals(3, enabled.size)
    }

    @Test fun thumbSwipesFollowLayoutDirection() {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                var selected by remember { mutableStateOf(false) }
                FinanceProTheme {
                    TrackingSwitchRow(R.string.capture_permissions_sms, "device-mobile", SourceAccess(true, selected), true) {
                        selected = it
                    }
                }
            }
        }
        val row = compose.onNodeWithText(compose.activity.getString(R.string.capture_permissions_sms))
        row.performTouchInput { swipe(Offset(width - 58.dp.toPx(), centerY), Offset(width - 16.dp.toPx(), centerY), 200) }
        row.assertIsOn()
        row.performClick().assertIsOff()
        compose.runOnIdle { direction = LayoutDirection.Rtl }
        row.performTouchInput { swipe(Offset(58.dp.toPx(), centerY), Offset(16.dp.toPx(), centerY), 200) }
        row.assertIsOn()
    }
}

private class PermissionRequests : ActivityResultRegistryOwner {
    var input: Any? = null
    var launches = 0
    private var code = 0
    override val activityResultRegistry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
            input: I, options: ActivityOptionsCompat?) {
            this@PermissionRequests.input = input
            code = requestCode
            launches++
        }
    }

    fun replySms(granted: Boolean) { activityResultRegistry.dispatchResult(code, granted) }

    fun returnFromSettings() { activityResultRegistry.dispatchResult(code, ActivityResult(Activity.RESULT_CANCELED, null)) }
}
