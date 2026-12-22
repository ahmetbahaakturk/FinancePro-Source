package com.finanstakip.app.forms

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ListMessage(@StringRes label: Int) {
    FormSurface {
        Text(
            stringResource(label), Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun FinancePill(@StringRes label: Int, tone: FormTone, arrow: String) {
    val ink = tone.ink()
    Row(
        Modifier.background(tone.fill(), MaterialTheme.shapes.extraSmall)
            .padding(start = 5.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(arrow, Modifier.clearAndSetSemantics { }, color = ink, fontSize = 15.sp, lineHeight = 18.sp)
        Text(stringResource(label), color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
