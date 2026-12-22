package com.finanstakip.app.notifications

import android.content.Context
import android.service.notification.StatusBarNotification

@Suppress("UNUSED_PARAMETER")
internal fun excludedMessagingPackages(context: Context): Set<String> = emptySet()

@Suppress("UNUSED_PARAMETER")
internal suspend fun captureNotification(
    context: Context,
    posted: StatusBarNotification,
    read: () -> String?,
): Boolean = false
