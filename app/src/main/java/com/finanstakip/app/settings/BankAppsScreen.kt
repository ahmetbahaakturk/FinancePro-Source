package com.finanstakip.app.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.notifications.NotificationAccessPrompt
import com.finanstakip.app.notifications.hasNotificationAccess
import com.finanstakip.app.notifications.openNotificationAccess
import com.finanstakip.app.notifications.rememberResumeCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BankAppsScreen(state: FinanceState, repository: FinanceRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val resumeCount = rememberResumeCount()
    val apps by produceState<List<InstalledApp>?>(null, context, locale, resumeCount) {
        value = withContext(Dispatchers.IO) { installedApps(context, locale) }
    }
    val hasAccess = remember(context, resumeCount) { hasNotificationAccess(context) }
    val tracked = state.settings.trackedApps
    val available = remember(apps, tracked) { apps.orEmpty().filter { it.packageName !in tracked } }
    val selected = remember(apps, tracked) { trackedApps(apps.orEmpty(), tracked) }
    val scope = rememberCoroutineScope()
    var showPicker by rememberSaveable { mutableStateOf(tracked.isEmpty()) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    var updateFailed by rememberSaveable { mutableStateOf(false) }
    var accessUnavailable by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    fun track(changed: Set<String>, enabled: Boolean, onSaved: () -> Unit) {
        if (saving || changed.isEmpty()) return
        saving = true
        updateFailed = false
        scope.launch {
            updateFailed = !repository.updateSettings { preferences ->
                val packages = preferences.trackedApps
                preferences.copy(trackedApps = if (enabled) packages + changed else packages - changed)
            }
            saving = false
            if (!updateFailed) onSaved()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 15.dp, top = 5.dp, end = 15.dp, bottom = 20.dp),
    ) {
        item {
            BankAppsHeading(canAdd = available.isNotEmpty(), onBack = onBack, onAdd = { showPicker = true })
        }
        if (!hasAccess && tracked.isNotEmpty()) item {
            NotificationAccessPrompt(modifier = Modifier.padding(top = 10.dp)) { openNotificationAccess(context) }
        }
        if (hasAccess) item {
            TextButton(onClick = { accessUnavailable = !openNotificationAccess(context) }) {
                Text(stringResource(R.string.source_active))
                FinanceIcon("shield-check", modifier = Modifier.padding(start = 6.dp).size(17.dp))
            }
            if (accessUnavailable) Text(
                stringResource(R.string.source_settings_unavailable), color = MaterialTheme.colorScheme.error,
            )
        }
        if (updateFailed && !showPicker && removing == null) item {
            Text(
                stringResource(R.string.record_local_save_error), Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
        item {
            Text(
                stringResource(R.string.bank_apps_tracked),
                modifier = Modifier.padding(top = 15.dp, bottom = 10.dp).semantics { heading() },
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (apps == null) item {
            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp))
            }
        } else if (selected.isEmpty()) item {
            SettingsPanel {
                Text(
                    stringResource(if (available.isEmpty()) R.string.source_no_available else R.string.bank_apps_empty),
                    Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
            }
        }
        itemsIndexed(selected, key = { _, app -> app.packageName }) { index, app ->
            TrackedApp(app, first = index == 0, last = index == selected.lastIndex) {
                removing = app.packageName
            }
        }
    }

    if (showPicker && available.isNotEmpty()) {
        InstalledAppsPicker(
            available, locale, saving, updateFailed,
            onClose = { if (!saving) { showPicker = false; updateFailed = false } },
            onApply = { packages -> track(packages, true) { showPicker = false } },
        )
    }
    selected.firstOrNull { it.packageName == removing }?.let { app ->
        SettingsDialog(R.string.notice_manage_apps, onClose = { if (!saving) { removing = null; updateFailed = false } }) {
            Text(stringResource(R.string.bank_apps_remove, app.label), style = MaterialTheme.typography.titleSmall)
            if (state.notices.any { it.appPackage == app.packageName }) {
                Text(
                    stringResource(R.string.bank_apps_remove_message, app.label), style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (updateFailed) Text(stringResource(R.string.record_local_save_error), color = MaterialTheme.colorScheme.error)
            SettingsAction(R.string.counterparty_delete, enabled = !saving, onClick = {
                track(setOf(app.packageName), false) { removing = null }
            })
        }
    }
}

private fun trackedApps(installed: List<InstalledApp>, tracked: Set<String>): List<InstalledApp> {
    val selected = installed.filter { it.packageName in tracked }
    val missing = tracked - selected.map { it.packageName }.toSet()
    return selected + missing.sorted().map { InstalledApp(it, it, null) }
}

@Composable
private fun BankAppsHeading(canAdd: Boolean, onBack: () -> Unit, onAdd: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        SettingsBackLink(R.string.form_back, onClick = onBack)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SettingsTitle(R.string.bank_apps_title, Modifier.align(Alignment.CenterVertically).padding(end = 8.dp))
            SettingsAction(R.string.bank_apps_add, onClick = onAdd, enabled = canAdd)
        }
        Text(
            stringResource(R.string.bank_apps_device_hint),
            fontSize = 13.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrackedApp(app: InstalledApp, first: Boolean, last: Boolean, onRemove: () -> Unit) {
    val removeLabel = stringResource(R.string.bank_apps_remove, app.label)
    val top = if (first) 6.dp else 0.dp
    val bottom = if (last) 6.dp else 0.dp
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        color = MaterialTheme.colorScheme.surface,
        border = if (first && last) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app)
            Column(Modifier.weight(1f)) {
                Text(app.label, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                if (app.applicationInfo == null) Text(
                    stringResource(R.string.source_missing), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SettingsAction(
                R.string.counterparty_delete,
                onClick = onRemove,
                modifier = Modifier.semantics { contentDescription = removeLabel },
                secondary = true,
            )
        }
    }
    if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun AppIcon(app: InstalledApp) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, context, app) {
        value = withContext(Dispatchers.IO) { installedAppIcon(context, app) }
    }
    Box(
        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = icon
        if (loaded == null) {
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                FinanceIcon("device-mobile", modifier = Modifier.size(19.dp))
            }
        } else Image(loaded, contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}
