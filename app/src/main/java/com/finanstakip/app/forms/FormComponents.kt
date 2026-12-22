package com.finanstakip.app.forms

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun formLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
internal fun formDate(date: LocalDate): String = date.format(
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(formLocale()),
)

@Composable
internal fun formTime(time: LocalTime): String {
    val locale = formLocale()
    val skeleton = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    return time.format(DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
internal fun FormLayout(
    @StringRes title: Int,
    onBack: () -> Unit,
    @StringRes submitLabel: Int,
    working: Boolean,
    onSubmit: () -> Unit,
    @StringRes error: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 15.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(bottom = 14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                IconButton(onClick = onBack) {
                    FinanceIcon(
                        if (rtl) "chevron-right" else "chevron-left",
                        stringResource(R.string.form_back), Modifier.size(23.dp),
                    )
                }
                Text(
                    stringResource(title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content,
            )
        }
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(vertical = 7.dp)) {
            FormError(error)
            FormAction(submitLabel, onSubmit, Modifier.fillMaxWidth(), primary = true, enabled = !working, minHeight = 52.dp, busy = working)
        }
    }
}

@Composable
internal fun FormHeading(
    @StringRes title: Int,
    onBack: () -> Unit,
    @StringRes action: Int? = null,
    @StringRes backLabel: Int = R.string.form_back,
    navigationAction: (@Composable () -> Unit)? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FormBackLink(onBack, backLabel)
            navigationAction?.invoke()
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                stringResource(title),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            if (action != null && onAction != null) {
                FormAction(action, onAction, Modifier.widthIn(max = 148.dp), primary = true)
            }
        }
    }
}

@Composable
private fun FormBackLink(onBack: () -> Unit, @StringRes label: Int) {
    Row(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onBack),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        val direction = LocalLayoutDirection.current
        Text(
            if (direction == LayoutDirection.Rtl) "→" else "←",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(label), fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun FormLink(@StringRes label: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(label), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
internal fun FormError(@StringRes error: Int?) {
    if (error != null) Text(
        stringResource(error), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
internal fun FormSection(
    @StringRes title: Int,
    summary: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    FormDisclosure(title, summary, expanded, { expanded = it }, content)
}

@Composable
internal fun FormDisclosure(
    @StringRes title: Int,
    summary: String?,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    FormSurface {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button) { onExpanded(!expanded) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(title), Modifier.weight(1f), fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, lineHeight = 17.sp,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    summary, Modifier.widthIn(max = 136.dp), color = colors.onSurfaceVariant, fontSize = 12.sp,
                    textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            FinanceIcon(if (expanded) "chevron-up" else "chevron-down", modifier = Modifier.size(14.dp))
        }
        if (expanded) {
            HorizontalDivider(Modifier.padding(horizontal = 10.dp), color = colors.outlineVariant)
            Column(
                Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun DateChoice(
    @StringRes title: Int,
    value: LocalDate?,
    onChange: (LocalDate) -> Unit,
    latest: LocalDate? = null,
    earliest: LocalDate? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val openDate = rememberFormDatePicker(value, earliest, latest, onChange)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FormLabel(title)
        FormChoiceControl(
            title, value?.let { formDate(it) } ?: stringResource(R.string.common_select),
            onClick = openDate,
            modifier = Modifier.fillMaxWidth(), minHeight = 48.dp,
        )
    }
}
