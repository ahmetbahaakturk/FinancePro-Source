package com.finanstakip.app.settings

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.finanstakip.app.notifications.isFinanceProPackage
import com.finanstakip.app.notifications.excludedMessagingPackages
import java.text.Collator
import java.util.Locale

internal data class InstalledApp(
    val packageName: String,
    val label: String,
    val applicationInfo: ApplicationInfo?,
)

private const val APP_ICON_SIZE = 96

@Suppress("DEPRECATION")
internal fun installedApps(context: Context, locale: Locale): List<InstalledApp> {
    val manager = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val collator = Collator.getInstance(locale)
    val excluded = excludedMessagingPackages(context)
    return manager.queryIntentActivities(launcher, 0)
        .filterNot { isFinanceProPackage(it.activityInfo.packageName) || it.activityInfo.packageName in excluded }
        .distinctBy { it.activityInfo.packageName }
        .map { result ->
            val app = result.activityInfo.applicationInfo
            InstalledApp(
                packageName = app.packageName,
                label = app.loadLabel(manager).toString(),
                applicationInfo = app,
            )
        }
        .sortedWith { left, right -> collator.compare(left.label, right.label) }
}

internal fun installedAppIcon(context: Context, app: InstalledApp): ImageBitmap? {
    val applicationInfo = app.applicationInfo ?: return null
    return runCatching {
        applicationInfo.loadIcon(context.packageManager).toBitmap(APP_ICON_SIZE, APP_ICON_SIZE).asImageBitmap()
    }.getOrNull()
}
