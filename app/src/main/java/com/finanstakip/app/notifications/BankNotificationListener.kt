package com.finanstakip.app.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.database.SQLException
import android.os.BadParcelableException
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.finanstakip.app.core.BankNotice
import com.finanstakip.app.core.FinanceRepository
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONException

class BankNotificationListener : NotificationListenerService() {
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val repository by lazy { FinanceRepository.get(applicationContext) }

    override fun onNotificationPosted(posted: StatusBarNotification) {
        if (isFinanceProPackage(posted.packageName) || posted.notification.isGroupSummary) return

        work.launch {
            // Android delivers every visible notification to a granted listener. Read the current
            // allowlist before opening extras, then let the repository enforce it again at save time
            // in case the app is removed while this callback is in flight.
            if (!hasNotificationAccess(applicationContext)) return@launch
            if (!isTracked(posted.packageName)) return@launch

            if (captureNotification(applicationContext, posted) { readReviewText(posted.notification, truncate = false) }) return@launch
            val message = readReviewText(posted.notification) ?: return@launch
            val dateTime = Instant.ofEpochMilli(posted.postTime).atZone(ZoneId.systemDefault())
            val estimate = localNoticeAmountEstimator?.invoke(message)
            val id = UUID.nameUUIDFromBytes("${posted.key}:${posted.postTime}".toByteArray()).toString()
            repository.addNotice(
                BankNotice(
                    id = id,
                    appPackage = posted.packageName,
                    appName = appLabel(posted.packageName),
                    message = message,
                    date = dateTime.toLocalDate(),
                    time = dateTime.toLocalTime(),
                    amount = estimate?.amount,
                    currency = estimate?.currency,
                )
            )
        }
    }

    override fun onDestroy() {
        work.cancel()
        super.onDestroy()
    }

    private suspend fun isTracked(packageName: String): Boolean {
        return try {
            packageName in repository.snapshot().settings.trackedApps
        } catch (_: SQLException) {
            false
        } catch (_: JSONException) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun appLabel(packageName: String): String {
        return try {
            val app = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(app).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }
}

/** Neither co-installed edition is a source of bank messages for the other. */
internal fun isFinanceProPackage(packageName: String): Boolean =
    packageName == "com.financepro.budget" || packageName == "com.financepro.budget.personal" ||
        packageName == "com.financepro.budget.personal.local"

internal fun hasNotificationAccess(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    val listener = ComponentName(context, BankNotificationListener::class.java)
    return manager?.isNotificationListenerAccessGranted(listener) == true
}

private val Notification.isGroupSummary: Boolean
    get() = flags and Notification.FLAG_GROUP_SUMMARY != 0

private const val MAX_REVIEW_TEXT_LENGTH = 2_048

private fun Notification.reviewText(truncate: Boolean): String? {
    val extras = extras ?: return null
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
    val body = sequenceOf(Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT)
        .mapNotNull { extras.getCharSequence(it)?.toString()?.trim() }
        .firstOrNull { it.isNotEmpty() }
        ?: extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
    val text = listOfNotNull(title, body).filter(String::isNotBlank).distinct().joinToString("\n")
    return (if (truncate) text.take(MAX_REVIEW_TEXT_LENGTH) else text).takeIf(String::isNotBlank)
}

private fun readReviewText(notification: Notification, truncate: Boolean = true): String? {
    return try {
        notification.reviewText(truncate)
    } catch (_: BadParcelableException) {
        // Notification extras are supplied by another app. Discard an unreadable payload.
        null
    }
}
