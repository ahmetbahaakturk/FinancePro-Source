package com.finanstakip.app.forms

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.TransactionKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun FrequentPartyStrip(
    state: FinanceState,
    kind: TransactionKind,
    party: String,
    category: String?,
    onPick: (String, String) -> Unit,
    onBrowse: () -> Unit,
) {
    if (state.transactions.isEmpty() && state.names.isEmpty()) return
    val choices = rememberPartyShortcuts(state, kind) ?: return
    if (choices.isEmpty()) {
        if (state.names.isNotEmpty()) BrowseContacts(onBrowse)
        return
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        ShortcutHeader(state.names.isNotEmpty(), onBrowse)
        BoxWithConstraints(
            Modifier.fillMaxWidth().background(colors.surfaceContainer, MaterialTheme.shapes.medium).padding(4.dp),
        ) {
            val useList = choices.size == 1 || maxWidth / choices.size < 88.dp * LocalDensity.current.fontScale
            val item: @Composable (PartyShortcut, Modifier) -> Unit = { choice, modifier ->
                val isSelected = choice.name.equals(party.trim(), ignoreCase = true) && choice.category.key == category
                ShortcutItem(choice, isSelected, useList, modifier) { onPick(choice.name, choice.category.key) }
            }
            if (useList) {
                Column { choices.forEach { item(it, Modifier.fillMaxWidth()) } }
            } else {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    choices.forEach { item(it, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

@Composable
private fun rememberPartyShortcuts(state: FinanceState, kind: TransactionKind): List<PartyShortcut>? {
    val transactions = state.transactions
    val names = state.names
    // A new snapshot starts empty immediately. Typing and switching between income and expense reuse both rankings.
    val rankings = remember(transactions, names) {
        mutableStateOf<Map<TransactionKind, List<PartyShortcut>>?>(null)
    }
    LaunchedEffect(rankings) {
        rankings.value = withContext(Dispatchers.Default) {
            listOf(TransactionKind.EXPENSE, TransactionKind.INCOME).associateWith { direction ->
                frequentParties(transactions, names, direction)
            }
        }
    }
    return rankings.value?.get(kind)
}

@Composable
private fun ShortcutHeader(hasSavedContacts: Boolean, onBrowse: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 282.dp * LocalDensity.current.fontScale
        Row(
            Modifier.fillMaxWidth().heightIn(min = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.entry_frequent), Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
            )
            if (hasSavedContacts && compact) {
                IconButton(onClick = onBrowse) {
                    FinanceIcon("users", stringResource(R.string.form_saved_contacts), Modifier.size(20.dp))
                }
            } else if (hasSavedContacts) BrowseContacts(onBrowse)
        }
    }
}

@Composable
private fun BrowseContacts(onBrowse: () -> Unit) {
    TextButton(onClick = onBrowse, contentPadding = PaddingValues(horizontal = 5.dp)) {
        FinanceIcon("users", modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(stringResource(R.string.form_saved_contacts), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ShortcutItem(
    choice: PartyShortcut,
    isSelected: Boolean,
    useList: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(choice.category.label)
    val announcement = stringResource(R.string.counterparty_option, choice.name, label)
    val interaction = modifier.clip(MaterialTheme.shapes.small)
        .background(if (isSelected) colors.primaryContainer else Color.Transparent)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics {
            selected = isSelected
            contentDescription = announcement
        }
        .padding(horizontal = 8.dp, vertical = 7.dp)
    val content = Modifier.clearAndSetSemantics { }
    Box(interaction, propagateMinConstraints = true) {
        if (useList) {
            Row(
                content, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ShortcutMark(choice, isSelected)
                Column {
                    ShortcutName(choice.name)
                    ShortcutCategory(label, isSelected, maxLines = 2)
                }
            }
        } else {
            Column(content) {
                ShortcutMark(choice, isSelected)
                Spacer(Modifier.height(5.dp))
                ShortcutName(choice.name)
                // Give short names the unused space above their caption so adjacent category baselines line up.
                Spacer(Modifier.weight(1f))
                ShortcutCategory(label, isSelected, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ShortcutMark(choice: PartyShortcut, isSelected: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(width = 35.dp, height = 29.dp)) {
        Box(
            Modifier.size(28.dp).background(colors.surfaceVariant, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center,
        ) { FinanceIcon(choice.category.icon, modifier = Modifier.size(17.dp)) }
        if (isSelected) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(15.dp).background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalContentColor provides colors.onPrimary) {
                    FinanceIcon("check", modifier = Modifier.size(11.dp))
                }
            }
        }
    }
}

@Composable
private fun ShortcutName(name: String) {
    Text(
        name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ShortcutCategory(label: String, selected: Boolean, maxLines: Int) {
    val colors = MaterialTheme.colorScheme
    Text(
        label, style = MaterialTheme.typography.bodySmall,
        color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}
