package com.finanstakip.app.demo

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A sample budget survives configuration changes and expires when its session ends. */
internal class PreviewBudgetModel : ViewModel() {
    var repository by mutableStateOf<FinanceRepository?>(null)
        private set
    var sessionId = ""
        private set

    suspend fun open(context: Context) {
        if (repository != null) return
        val data = withContext(Dispatchers.Default) { demoBudget(context) }
        sessionId = newId()
        repository = FinanceRepository.preview(context, data)
    }

    fun close() {
        repository?.discardPreview()
        repository = null
    }

    override fun onCleared() = close()
}

@Composable
internal fun BudgetSession(
    liveState: FinanceState,
    liveRepository: FinanceRepository,
    preview: PreviewBudgetModel,
    content: @Composable (FinanceState, FinanceRepository) -> Unit,
) {
    val context = LocalContext.current
    val demoMode = liveState.settings.demoMode
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(demoMode, preview) {
        if (demoMode) preview.open(context) else preview.close()
    }
    if (!demoMode) {
        // A visit to the sample budget must not discard a paused personal transaction draft.
        holder.SaveableStateProvider("personal-budget") { content(liveState, liveRepository) }
        return
    }

    val repository = preview.repository
    if (repository == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val sample by repository.state.collectAsState()
    val settings = sample.settings.copy(
        language = liveState.settings.language,
        darkMode = liveState.settings.darkMode,
    )
    key(preview.sessionId) { content(sample.copy(settings = settings), repository) }
}
