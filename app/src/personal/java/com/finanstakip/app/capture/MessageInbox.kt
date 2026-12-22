package com.finanstakip.app.capture

import android.content.Context
import com.finanstakip.app.auth.AuthRejected
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.backup.BackupManager
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.rehearsal.ProtocolError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

internal data class QueueCounts(val phone: Long = 0, val server: Long? = null)

internal object MessageInbox {
    private val mutableCounts = MutableStateFlow(QueueCounts())
    val counts = mutableCounts.asStateFlow()
    private fun prefs(context: Context) = context.getSharedPreferences("payment_result_inbox", Context.MODE_PRIVATE)

    fun localCount(count: Long) = mutableCounts.update { it.copy(phone = count) }

    fun refreshCounts(context: Context, queue: CaptureQueue) {
        val saved = prefs(context)
        mutableCounts.value = QueueCounts(queue.pendingCount(), saved.getLong("pending", -1).takeIf { it >= 0 })
    }

    fun clear(context: Context) {
        check(prefs(context).edit().clear().commit())
        mutableCounts.value = QueueCounts()
    }

    fun schedulePoll(context: Context) {
        val interval = 120_000L
        LiveJobs.schedule(context, (System.currentTimeMillis() / interval + 1) * interval)
    }

    suspend fun collect(context: Context, repo: FinanceRepository, next: suspend (Long) -> JSONObject) {
        val saved = prefs(context)
        var position = saved.getLong("position", 0)
        // The phone may have restored an older snapshot since the last successful poll.
        var anchor = saved.getString("batch", null)
        if (anchor == null || !repo.hasLiveReceipt(anchor)) position = 0
        while (true) {
            val page = next(position)
            val pending = page.getLong("pending")
            require(pending >= 0)
            saved.edit().putLong("pending", pending).apply()
            mutableCounts.update { it.copy(server = pending) }
            val result = page.optJSONObject("result")
            if (result == null) {
                if (pending > 0) schedulePoll(context)
                return
            }
            val id = page.getString("batch_id")
            val nextPosition = page.getLong("position")
            if (nextPosition <= position) throw ProtocolError()
            var rewind = false
            val ready = BackupManager.withRecoveredBudget(context) {
                if (PersonalAuthStorage(context).refreshToken() == null) throw AuthRejected()
                if (position > 0 && anchor?.let { repo.hasLiveReceipt(it) } != true) {
                    rewind = true
                    return@withRecoveredBudget
                }
                if (!repo.hasLiveReceipt(id)) {
                    val (events, groups) = ledgerMessageResult(result.getJSONArray("events"), result.getJSONArray("groups"))
                    if (!repo.applyLiveBatch(id, events, groups)) throw ProtocolError()
                    LiveIntake.processed(context, pending > 0 || counts.value.phone > 0)
                }
                check(saved.edit().putLong("position", nextPosition).putString("batch", id).commit())
            }
            if (!ready) {
                schedulePoll(context)
                return
            }
            position = if (rewind) 0 else nextPosition
            anchor = if (rewind) null else id
        }
    }
}
