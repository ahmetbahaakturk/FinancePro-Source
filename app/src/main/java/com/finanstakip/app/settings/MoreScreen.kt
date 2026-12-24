package com.finanstakip.app.settings

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.forms.EntrySelectionSheet
import com.finanstakip.app.capturePermissionsLabel
import com.finanstakip.app.EditionConnectionSetting
import com.finanstakip.app.EditionAccountActions
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import java.util.Locale
import kotlinx.coroutines.launch

private data class LanguageOption(
    val tag: String,
    val flag: String,
    @get:StringRes val label: Int,
)

private val languages = listOf(
    LanguageOption("en", "🇬🇧", R.string.language_en),
    LanguageOption("tr", "🇹🇷", R.string.language_tr),
    LanguageOption("es", "🇪🇸", R.string.language_es),
    LanguageOption("pt-BR", "🇧🇷", R.string.language_pt_br),
    LanguageOption("de", "🇩🇪", R.string.language_de),
    LanguageOption("fr", "🇫🇷", R.string.language_fr),
    LanguageOption("id", "🇮🇩", R.string.language_id),
    LanguageOption("ar", "🇸🇦", R.string.language_ar),
)

@Composable
fun MoreScreen(
    state: FinanceState,
    repository: FinanceRepository,
    onOpenBankApps: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenDebts: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenNames: () -> Unit,
    onDemoModeChange: (Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val current = languages.firstOrNull { it.tag == state.settings.language } ?: languages.first()
    var showLanguages by rememberSaveable { mutableStateOf(false) }
    var changingLanguage by remember { mutableStateOf(false) }
    var languageSaveFailed by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingsTitle(R.string.nav_more)
        SettingsSectionLabel(R.string.settings_budget_tools)
        SettingsPanel {
            Column {
                MoreLink(R.string.debt_title, "arrows-exchange", onOpenDebts)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MoreLink(R.string.recurring_title, "repeat", onOpenRecurring)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MoreLink(R.string.counterparty_saved_names, "users", onOpenNames)
            }
        }
        SettingsSectionLabel(R.string.settings_preferences)
        SettingsPanel {
            Column {
                if (!state.settings.demoMode) {
                    EditionConnectionSetting()
                    capturePermissionsLabel?.let { label ->
                        MoreLink(label, "shield-check", onOpenPermissions)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    MoreLink(R.string.bank_apps_title, "bell", onOpenBankApps)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                MoreRow(
                    title = stringResource(R.string.language_label),
                    value = languageName(current),
                    leading = { LanguageFlag(current) },
                    onClick = { languageSaveFailed = false; showLanguages = true },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DemoPreference(state.settings.demoMode, onDemoModeChange)
            }
        }
        if (!state.settings.demoMode) {
            com.finanstakip.app.backup.BackupSettings()
            EditionAccountActions()
        }
    }

    if (showLanguages) {
        LanguagePicker(current, changingLanguage, languageSaveFailed, onClose = { showLanguages = false }) { language ->
            if (language == current) {
                showLanguages = false
            } else if (!changingLanguage) {
                changingLanguage = true
                scope.launch {
                    val saved = repository.updateSettings { it.copy(language = language.tag) }
                    changingLanguage = false
                    languageSaveFailed = !saved
                    if (saved) showLanguages = false
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionLabel(@StringRes label: Int) {
    Text(
        stringResource(label), Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DemoPreference(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { MoreIcon("list-details") }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.common_sample_data), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.settings_sample_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}

@Composable
internal fun MoreLink(@StringRes action: Int, icon: String, onClick: () -> Unit) {
    MoreRow(title = stringResource(action), leading = { MoreIcon(icon) }, onClick = onClick)
}

@Composable
private fun MoreIcon(icon: String) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
        FinanceIcon(icon, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun MoreRow(
    title: String,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
    value: String? = null,
) {
    BoxWithConstraints {
        val valueWidth = maxWidth * 0.46f
        val stackValue = value != null && maxWidth < 300.dp * LocalDensity.current.fontScale
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { leading() }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp, lineHeight = 18.sp)
                if (value != null && stackValue) Text(
                    value, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (value != null && !stackValue) {
                Text(
                    value,
                    modifier = Modifier.widthIn(max = valueWidth),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        textDirection = TextDirection.Content,
                        textAlign = TextAlign.End,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                FinanceIcon(if (isRtl) "chevron-left" else "chevron-right", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun LanguagePicker(
    current: LanguageOption,
    saving: Boolean,
    failed: Boolean,
    onClose: () -> Unit,
    onPick: (LanguageOption) -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = languages.indexOf(current).coerceAtLeast(0))
    EntrySelectionSheet(R.string.language_label, onClose, footer = {
        if (failed) Text(stringResource(R.string.record_local_save_error), color = MaterialTheme.colorScheme.error)
    }) {
        LazyColumn(Modifier.selectableGroup(), state = listState) {
            items(languages, key = LanguageOption::tag) { option ->
                LanguageRow(option, selected = current == option, enabled = !saving) { onPick(option) }
            }
        }
    }
}

@Composable
private fun LanguageRow(option: LanguageOption, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .then(if (selected) Modifier.background(palette.primaryContainer) else Modifier)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LanguageFlag(option)
        val ink = if (selected) palette.onPrimaryContainer else palette.onSurface
        Text(
            languageName(option),
            modifier = Modifier.weight(1f),
            color = ink,
            style = MaterialTheme.typography.bodyMedium.copy(
                textDirection = TextDirection.Content, fontSize = 14.sp, lineHeight = 18.sp,
            ),
        )
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                CompositionLocalProvider(
                    LocalContentColor provides ink,
                ) {
                    FinanceIcon("check", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun LanguageFlag(option: LanguageOption) {
    Box(Modifier.size(24.dp, 20.dp), contentAlignment = Alignment.Center) {
        Text(
            text = option.flag,
            modifier = Modifier.clearAndSetSemantics { },
            fontSize = 18.sp,
            lineHeight = 18.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun languageName(option: LanguageOption): String {
    val context = LocalContext.current
    val baseConfiguration = LocalConfiguration.current
    return remember(context, baseConfiguration, option) {
        val configuration = Configuration(baseConfiguration).apply {
            setLocale(Locale.forLanguageTag(option.tag))
        }
        context.createConfigurationContext(configuration).getString(option.label)
    }
}
