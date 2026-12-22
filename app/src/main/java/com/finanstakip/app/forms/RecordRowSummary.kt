package com.finanstakip.app.forms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Keeps a full money value readable by moving it below the record when it cannot fit beside the name. */
@Composable
internal fun RecordRowSummary(name: String, detail: String, value: String, valueColor: Color, modifier: Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.align(Alignment.CenterVertically).padding(end = 8.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            value, Modifier.align(Alignment.CenterVertically),
            style = MaterialTheme.typography.titleSmall, color = valueColor,
        )
    }
}
