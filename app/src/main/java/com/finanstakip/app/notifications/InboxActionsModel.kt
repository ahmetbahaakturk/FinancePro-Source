package com.finanstakip.app.notifications

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finanstakip.app.core.FinanceRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps the current undo in memory across rotation without saving bank content in the activity bundle. */
internal class InboxActionsModel : ViewModel() {
    internal class Undo(
        val repository: FinanceRepository,
        val restore: suspend () -> Boolean,
    )

    var pending by mutableStateOf<Undo?>(null)
        private set
    private val removing = mutableSetOf<Pair<FinanceRepository, String>>()
    private var expiry: Job? = null

    fun ignore(repository: FinanceRepository, id: String, timeoutMillis: Long, onFailure: () -> Unit) {
        val key = repository to id
        if (repository.state.value.notices.none { it.id == id } || !removing.add(key)) return
        viewModelScope.launch {
            try {
                val restore = repository.dismissNoticeWithUndo(id)
                if (restore == null) {
                    if (repository.state.value.notices.any { it.id == id }) onFailure()
                    return@launch
                }
                expiry?.cancel()
                val action = Undo(repository, restore)
                pending = action
                expiry = viewModelScope.launch {
                    delay(timeoutMillis)
                    if (pending === action) pending = null
                }
            } finally {
                removing.remove(key)
            }
        }
    }

    fun undo(action: Undo, onFailure: () -> Unit) {
        if (pending !== action) return
        pending = null
        expiry?.cancel()
        viewModelScope.launch { if (!action.restore()) onFailure() }
    }
}
