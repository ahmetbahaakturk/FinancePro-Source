package com.finanstakip.app.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.forms.EntrySelectionSheet

@Composable
internal fun DashboardDialog(
    title: Int,
    primaryLabel: Int,
    onDismiss: () -> Unit,
    onPrimary: () -> Unit,
    secondaryLabel: Int? = null,
    onSecondary: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    EntrySelectionSheet(
        title = title, onDismiss = onDismiss,
        footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (secondaryLabel != null && onSecondary != null) {
                    DashboardButton(stringResource(secondaryLabel), onSecondary, Modifier.weight(1f))
                }
                DashboardButton(stringResource(primaryLabel), onPrimary, Modifier.weight(1f), primary = true)
            }
        },
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 620.dp).verticalScroll(rememberScrollState()).padding(bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
        )
    }
}
