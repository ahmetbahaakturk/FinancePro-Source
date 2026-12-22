package com.finanstakip.app.rehearsal

import android.content.Context
import android.database.SQLException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.auth.AuthRejected
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.core.formatMoney
import com.finanstakip.app.forms.EntrySelectionSheet
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException

@Composable
internal fun SamplePaymentSheet(token: () -> String, onDismiss: () -> Unit) {
    val services = PersonalServices.configured ?: return
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<SampleLedgerState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var evaluation by remember { mutableStateOf<ModelEvaluation?>(null) }
    var evaluationError by remember { mutableStateOf<Int?>(null) }

    suspend fun load() {
        snapshot = context.readSample { snapshot() }
    }

    suspend fun synchronize() {
        if (busy) return
        busy = true
        error = null
        try {
            val syncError = sampleError {
                val install = PersonalAuthStorage(context).paymentInstallation()
                val api = SampleApi(services.paymentsUrl, token, install)
                val ledger = SampleLedger(context)
                try {
                    SampleSync(ledger, api, SampleCapture(context)).run { snapshot = it }
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) { ledger.close() }
                }
            }
            val readError = sampleError { load() }
            error = syncError ?: readError
        } finally {
            busy = false
        }
    }

    LaunchedEffect(context) {
        error = sampleError { load() }
        // A rotation or dismissal cancels polling. Resume only work the owner already started.
        if (snapshot?.started == true && snapshot?.acknowledged == false) synchronize()
    }
    LaunchedEffect(snapshot?.acknowledged) {
        if (snapshot?.acknowledged == true) {
            evaluationError = sampleError {
                val installation = PersonalAuthStorage(context).paymentInstallation()
                evaluation = SampleApi(services.paymentsUrl, token, installation).evaluation()
            }
        }
    }
    EntrySelectionSheet(R.string.sample_payment_title, onDismiss, dismissLabel = R.string.dashboard_close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.sample_payment_intro), style = MaterialTheme.typography.bodyMedium)
            snapshot?.let { SampleCard(it) }
            when (val result = evaluation) {
                ModelEvaluation.Waiting -> Text(stringResource(R.string.sample_model_waiting))
                is ModelEvaluation.Completed -> Text(stringResource(R.string.sample_model_score, result.passed, result.total))
                null -> if (evaluationError != null) Text(stringResource(R.string.sample_model_unavailable))
            }
            val status = when {
                busy -> R.string.sample_payment_working
                error != null -> error
                snapshot?.acknowledged == true -> R.string.sample_payment_complete
                snapshot?.started == true -> R.string.sample_payment_pending
                else -> null
            }
            status?.let {
                Text(
                    stringResource(it),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
            Button(
                enabled = !busy && (snapshot != null || error != null),
                modifier = Modifier.fillMaxWidth(),
                onClick = { scope.launch { synchronize() } },
            ) {
                val label = when {
                    snapshot?.acknowledged == true -> R.string.sample_payment_verify
                    snapshot?.started == true -> R.string.personal_auth_retry
                    else -> R.string.sample_payment_run
                }
                Text(stringResource(label))
            }
            if (snapshot?.entry == null && snapshot != null) {
                TextButton(onClick = {
                    scope.launch {
                        error = sampleError {
                            snapshot = context.readSample { addManual(); snapshot() }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.sample_payment_manual))
                }
            }
        }
    }
}

@Composable
private fun SampleCard(state: SampleLedgerState) {
    val entry = state.entry ?: return
    val locale = LocalConfiguration.current.locales[0]
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.party, style = MaterialTheme.typography.titleMedium)
            Text(formatMoney(-entry.amountMinor, entry.currency, locale), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.category_coffee), style = MaterialTheme.typography.bodySmall)
            if (entry.manual) Text(stringResource(R.string.sample_payment_manual_origin))
            if (state.evidenceCount == 2) Text(stringResource(R.string.sample_payment_sources))
        }
    }
}

private suspend fun <T> Context.readSample(block: SampleLedger.() -> T): T = withContext(Dispatchers.IO) {
    SampleLedger(this@readSample).use(block)
}

private suspend fun sampleError(action: suspend () -> Unit): Int? = try {
    action()
    null
} catch (error: ServiceFailure) {
    when (error.status) {
        401, 403 -> R.string.sample_payment_signin
        409 -> R.string.sample_payment_conflict
        else -> R.string.sample_payment_unavailable
    }
} catch (_: AuthRejected) {
    R.string.sample_payment_signin
} catch (_: IOException) {
    R.string.sample_payment_unavailable
} catch (_: JSONException) {
    R.string.sample_payment_unavailable
} catch (_: IllegalArgumentException) {
    R.string.sample_payment_unavailable
} catch (_: GeneralSecurityException) {
    R.string.record_local_save_error
} catch (_: SQLException) {
    R.string.record_local_save_error
}
