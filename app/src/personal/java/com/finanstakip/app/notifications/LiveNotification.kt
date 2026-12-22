package com.finanstakip.app.notifications

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.service.notification.StatusBarNotification
import com.finanstakip.app.capture.LiveIntake
import com.finanstakip.app.capture.SignalIdentity
import com.finanstakip.app.capture.paymentMessage
import kotlinx.coroutines.CancellationException

/** A Messages app must never turn an unchecked SMS switch into a push intake for the same conversations. */
@Suppress("DEPRECATION")
internal fun excludedMessagingPackages(context: Context): Set<String> = buildSet {
    Telephony.Sms.getDefaultSmsPackage(context)?.let(::add)
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
    context.packageManager.queryIntentActivities(intent, 0).forEach { add(it.activityInfo.packageName) }
    val delivery = Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION)
    context.packageManager.queryBroadcastReceivers(delivery, 0).forEach { add(it.activityInfo.packageName) }
}

internal suspend fun captureNotification(
    context: Context,
    posted: StatusBarNotification,
    read: () -> String?,
): Boolean {
    return try {
        if (posted.packageName in excludedMessagingPackages(context)) return true
        if (!LiveIntake.enabled(context, "bank_push", posted.packageName)) return LiveIntake.selected(context, "bank_push")
        if (posted.notification.category == Notification.CATEGORY_MESSAGE ||
            posted.notification.extras?.getString(Notification.EXTRA_TEMPLATE) == Notification.MessagingStyle::class.java.name
        ) return true
        val signals = paymentMessage(read() ?: return true) {
            SignalIdentity.digest("masked-number", it)
        } ?: return true
        val id = SignalIdentity.event("notification", listOf(posted.key.toByteArray(), posted.postTime.toString().toByteArray()))
        LiveIntake.offer(context, id, "bank_push", posted.packageName, posted.postTime, signals)
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // A live-capture error cannot fall through and save the same raw preview in the review inbox.
        true
    }
}
