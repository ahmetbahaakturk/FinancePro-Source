package com.finanstakip.app.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.ui.theme.LocalPrimaryActionColor

@Composable
internal fun DashboardButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    icon: String? = null,
    trailingIcon: String? = null,
    showBadge: Boolean = false,
    horizontalPadding: Dp = 12.dp,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val background = if (primary) LocalPrimaryActionColor.current else colors.surfaceVariant
    val foreground = if (primary) Color.White else colors.onSurface
    Box(
        modifier.clip(MaterialTheme.shapes.extraSmall)
            .background(background.copy(alpha = if (enabled) 1f else .55f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalContentColor provides foreground) {
                icon?.let { FinanceIcon(it, modifier = Modifier.size(15.dp)) }
                Text(text, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                trailingIcon?.let { FinanceIcon(it, modifier = Modifier.size(15.dp)) }
                if (showBadge) Box(Modifier.size(6.dp).background(foreground, CircleShape))
            }
        }
    }
}
