package com.finanstakip.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.finanstakip.app.core.BudgetLoadState
import com.finanstakip.app.core.FinanceRepository

@Composable
internal fun BudgetStartup(repository: FinanceRepository, content: @Composable () -> Unit) {
    val status by repository.loadState.collectAsState()
    when (status) {
        BudgetLoadState.READY -> content()
        BudgetLoadState.LOADING, BudgetLoadState.FAILED -> StartupMessage(status, repository::retryLoad)
    }
}

@Composable
private fun StartupMessage(status: BudgetLoadState, onRetry: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState())
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (status == BudgetLoadState.LOADING) {
                    CircularProgressIndicator(Modifier.size(32.dp))
                    Text(stringResource(R.string.startup_loading), textAlign = TextAlign.Center)
                } else {
                    Text(
                        stringResource(R.string.startup_read_failed),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    )
                    Button(onClick = onRetry, shape = MaterialTheme.shapes.small) { Text(stringResource(R.string.startup_retry)) }
                }
            }
        }
    }
}
