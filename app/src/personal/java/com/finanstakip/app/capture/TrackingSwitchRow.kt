package com.finanstakip.app.capture

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon

@Composable
internal fun TrackingSwitchRow(
    @StringRes title: Int,
    icon: String,
    access: SourceAccess,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val checked = access.granted && access.selected
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = MaterialTheme.shapes.small, color = if (checked) colors.primaryContainer else colors.surfaceVariant) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                FinanceIcon(icon, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            PermissionHint(if (access.granted) R.string.capture_permissions_allowed else R.string.capture_permissions_missing)
        }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val change by rememberUpdatedState(onChange)
        // The row owns taps and accessibility actions. Horizontal swipes on the thumb use the same action.
        Box(Modifier.heightIn(min = 48.dp).pointerInput(enabled, checked, rtl) {
            if (!enabled) return@pointerInput
            var distance = 0f
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onDragEnd = {
                    val towardsOn = if (rtl) -distance else distance
                    if (towardsOn > 8.dp.toPx() && !checked) change(true)
                    if (towardsOn < -8.dp.toPx() && checked) change(false)
                },
            ) { _, dx -> distance += dx }
        }, contentAlignment = Alignment.Center) {
            Switch(checked = checked, enabled = enabled, onCheckedChange = null)
        }
    }
}

@Composable
internal fun TrackedBanksLink(count: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.capture_permissions_banks, count), Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        FinanceIcon(if (rtl) "chevron-left" else "chevron-right", modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun PermissionHint(@StringRes label: Int) {
    Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
