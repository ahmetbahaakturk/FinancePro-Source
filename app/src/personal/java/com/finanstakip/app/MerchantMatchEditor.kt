package com.finanstakip.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.PossibleMerchant
import com.finanstakip.app.core.categoriesFor
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.forms.CategoryPicker
import com.finanstakip.app.forms.EntrySelectionSheet
import com.finanstakip.app.forms.PickerRow
import kotlinx.coroutines.launch

@Composable
internal fun MerchantMatchEditor(candidate: PossibleMerchant, repository: FinanceRepository, onClose: () -> Unit) {
    var party by rememberSaveable(candidate.id) { mutableStateOf(candidate.party) }
    var category by rememberSaveable(candidate.id) { mutableStateOf(candidate.category) }
    var picking by rememberSaveable(candidate.id) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (picking) {
        CategoryPicker(categoriesFor(candidate.id.kind), category, {
            category = it.key
            picking = false
        }, onDismiss = { picking = false })
        return
    }
    val selected = categoryByKey(category)
    EntrySelectionSheet(R.string.merchant_review_match, { if (!saving) onClose() },
        footer = {
            Button(
                enabled = !saving && party.isNotBlank() && selected != null,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    saving = true
                    scope.launch {
                        if (repository.matchMerchant(candidate.id, party, category)) onClose() else failed = true
                        saving = false
                    }
                },
            ) { Text(stringResource(R.string.merchant_review_apply)) }
        },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(candidate.alias, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.merchant_review_scope, candidate.count),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(party, { party = it }, Modifier.fillMaxWidth(), enabled = !saving, singleLine = true,
                label = { Text(stringResource(R.string.counterparty_name)) })
            val label = selected?.let { stringResource(it.label) } ?: stringResource(R.string.category_select)
            PickerRow(stringResource(R.string.merchant_review_category, label), icon = selected?.icon) { if (!saving) picking = true }
            if (failed) Text(stringResource(R.string.record_local_save_error), color = MaterialTheme.colorScheme.error)
        }
    }
}
