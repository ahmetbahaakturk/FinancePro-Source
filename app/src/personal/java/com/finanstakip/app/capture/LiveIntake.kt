package com.finanstakip.app.capture

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.notifications.hasNotificationAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class LiveState { IDLE, WAITING, SAVED, CHECK_LOGIN, RETRY }

internal object LiveIntake {
    const val SMS = "sms"
    const val PUSH = "bank_push"
    private const val LAST_PROCESSED = "last_processed_ms"
    internal val access = Mutex()
    private val mutableState = MutableStateFlow(LiveState.IDLE)
    val state = mutableState.asStateFlow()
    private fun prefs(context: Context) = context.getSharedPreferences("personal_live_capture", Context.MODE_PRIVATE)

    fun selected(context: Context, channel: String): Boolean = prefs(context).getLong("message_" + channel, 0) > 0
    fun lastProcessed(context: Context): Long = prefs(context).getLong(LAST_PROCESSED, 0)

    fun processed(context: Context, hasPending: Boolean) {
        prefs(context).edit().putLong(LAST_PROCESSED, System.currentTimeMillis()).apply()
        update(if (hasPending) LiveState.WAITING else LiveState.SAVED)
    }

    fun permitted(context: Context, channel: String): Boolean = when (channel) {
        SMS -> ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        PUSH -> hasNotificationAccess(context)
        else -> false
    }

    suspend fun enabled(context: Context, channel: String, source: String): Boolean =
        PersonalServices.configured != null && selected(context, channel) && permitted(context, channel) &&
            (channel == SMS || channel == PUSH && source in FinanceRepository.get(context).snapshot().settings.trackedApps)

    suspend fun select(context: Context, channel: String, on: Boolean) = withContext(Dispatchers.IO) {
        require(channel == SMS || channel == PUSH)
        access.withLock {
            if (on && !permitted(context, channel)) return@withLock
            val since = if (on) System.currentTimeMillis() else 0L
            if (selected(context, channel) != on || !on) {
                val edit = prefs(context).edit().putLong("message_" + channel, since)
                if (!on) edit.remove(channel)
                check(edit.commit())
            }
            if (!on) CaptureQueue(context).use { queue ->
                queue.discardWhere { event -> event.channel == channel }
                MessageInbox.localCount(queue.pendingCount())
                if (queue.nextDueAtMillis() == null) restoreIdleStatus(context)
            }
        }
    }

    suspend fun signOut(context: Context) = withContext(Dispatchers.IO) {
        access.withLock {
            check(prefs(context).edit().clear().commit())
            CaptureQueue(context).use { it.discardWhere { true } }
            MessageInbox.clear(context)
            mutableState.value = LiveState.IDLE
        }
    }

    suspend fun offer(context: Context, id: String, channel: String, source: String, receivedAtMillis: Long, signals: JSONObject) =
        withContext(Dispatchers.IO) {
            access.withLock {
                if (!enabled(context, channel, source)) return@withLock
                if (receivedAtMillis < prefs(context).getLong("message_" + channel, 0)) return@withLock
                CaptureQueue(context).use { queue ->
                    val item = CaptureEvent(id, 1, channel, source, receivedAtMillis, signals.toString())
                    if (queue.enqueue(item) == EnqueueResult.ADDED) {
                        mutableState.value = LiveState.WAITING
                        MessageInbox.localCount(queue.pendingCount())
                        queue.nextDueAtMillis()?.let { LiveJobs.schedule(context, it) }
                    }
                }
            }
        }

    /** Re-check both Android grants and the current bank app selection before delivery and before applying a reply. */
    internal suspend fun prune(context: Context, queue: CaptureQueue) {
        val current = prefs(context)
        for (channel in listOf(SMS, PUSH)) {
            if ((selected(context, channel) || current.contains(channel)) && !permitted(context, channel)) {
                check(current.edit().remove(channel).remove("message_" + channel).commit())
            }
        }
        val sources = if (selected(context, PUSH) || current.getLong(PUSH, 0) > 0) FinanceRepository.get(context).snapshot().settings.trackedApps else emptySet()
        discardRevokedEvents(queue, current, sources)
    }

    internal fun discardRevokedEvents(queue: CaptureQueue, current: SharedPreferences, sources: Set<String>) {
        queue.discardWhere { event ->
            // Queued legacy signals retain their original consent and payload on upgrade.
            val key = if (event.isMessage) "message_" + event.channel else event.channel
            val since = current.getLong(key, if (event.isMessage) 0 else current.getLong("message_" + event.channel, 0))
            since == 0L || event.receivedAtMillis < since ||
                (event.channel == PUSH && event.source !in sources)
        }
    }

    suspend fun resume(context: Context) = withContext(Dispatchers.IO) {
        access.withLock {
            CaptureQueue(context).use { queue ->
                prune(context, queue)
                MessageInbox.refreshCounts(context, queue)
                LiveJobs.schedule(context, 0)
                if (queue.nextDueAtMillis() != null) {
                    if (state.value == LiveState.IDLE || state.value == LiveState.SAVED) update(LiveState.WAITING)
                } else restoreIdleStatus(context)
            }
        }
    }

    internal fun update(value: LiveState) { mutableState.value = value }
    private fun restoreIdleStatus(context: Context) {
        update(if (lastProcessed(context) > 0) LiveState.SAVED else LiveState.IDLE)
    }
}
