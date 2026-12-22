package com.finanstakip.app.capture

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.finanstakip.app.R
import com.finanstakip.app.notifications.openNotificationAccess

/** Complete only the switch the owner tapped, even if Android recreates the screen during the permission flow. */
@Composable
internal fun rememberEnableTracking(
    hasPermission: (String) -> Boolean,
    onEnable: (String) -> Unit,
    onError: (Int) -> Unit,
): (String) -> Unit {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var smsDenied by rememberSaveable { mutableStateOf(false) }

    fun finish(source: String, permissionConfirmed: Boolean = true) {
        if (pending != source) return
        pending = null
        val granted = permissionConfirmed && hasPermission(source)
        if (source == LiveIntake.SMS) smsDenied = !granted
        if (granted) onEnable(source)
        else if (source == LiveIntake.SMS) onError(R.string.capture_permissions_sms_retry)
    }

    val sms = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        finish(LiveIntake.SMS, permissionConfirmed = it)
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Android settings can return RESULT_CANCELED after a grant. Check the actual permission.
        pending?.let { source -> finish(source) }
    }

    return enable@{ source ->
        if (pending != null) return@enable
        if (hasPermission(source)) {
            if (source == LiveIntake.SMS) smsDenied = false
            onEnable(source)
            return@enable
        }
        pending = source
        val launched = try {
            when {
                source == LiveIntake.PUSH -> openNotificationAccess(context) { settings.launch(it) }
                smsDenied -> {
                    val app = Uri.fromParts("package", context.packageName, null)
                    settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
                    true
                }
                else -> {
                    sms.launch(Manifest.permission.RECEIVE_SMS)
                    true
                }
            }
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
        if (!launched) {
            pending = null
            if (source == LiveIntake.SMS) smsDenied = true
            onError(if (source == LiveIntake.SMS) R.string.capture_permissions_sms_help else R.string.source_settings_unavailable)
        }
    }
}
