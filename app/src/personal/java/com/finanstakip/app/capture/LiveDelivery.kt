package com.finanstakip.app.capture

import android.content.Context
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.LiveMoney
import com.finanstakip.app.core.isSupported
import com.finanstakip.app.providers.DeviceKey
import com.finanstakip.app.providers.DirectProvider
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object LiveDelivery {
    private val sending = Mutex()

    suspend fun drain(
        context: Context,
        flush: Boolean,
        provider: DirectProvider = DirectProvider(context),
        repo: FinanceRepository = FinanceRepository.get(context),
    ) = withContext(Dispatchers.IO) {
        sending.withLock {
            if (!DeviceKey.configured(context)) return@withLock
            CaptureQueue(context).use { queue ->
                while (true) {
                    val batch = LiveIntake.access.withLock {
                        LiveIntake.prune(context, queue)
                        queue.claim(flushNow = flush)
                    }
                    if (batch == null) {
                        queue.nextDueAtMillis()?.let { LiveJobs.schedule(context, it) }
                        break
                    }
                    for (part in batch.deliveryParts()) {
                        if (repo.hasLiveReceipt(part.id)) continue
                        val input = messageRequest(part, repo.snapshot())
                        val account = LiveIntake.access.withLock {
                            LiveIntake.prune(context, queue)
                            if (queue.isActive(batch.id) && DeviceKey.configured(context)) DeviceKey.current(context) else null
                        } ?: return@withContext
                        require(part.events.all { it.isMessage })
                        val result = provider.classify(account, input)
                        val (events, groups) = normalizeMessageReply(part, result)
                        LiveIntake.access.withLock {
                            LiveIntake.prune(context, queue)
                            if (queue.isActive(batch.id) && !repo.applyLiveBatch(part.id, events, groups)) {
                                throw com.finanstakip.app.providers.ServiceFailure(422)
                            }
                        }
                    }
                    LiveIntake.access.withLock {
                        LiveIntake.prune(context, queue)
                        if (queue.isActive(batch.id)) {
                            check(queue.acknowledge(batch.id))
                            MessageInbox.localCount(queue.pendingCount())
                            LiveIntake.processed(context, queue.nextDueAtMillis() != null)
                        }
                    }
                }
            }
        }
    }

    internal fun encodeEvents(batch: CaptureBatch): JSONArray = JSONArray().apply {
        for (event in batch.events) {
            val signals = JSONObject(event.text)
            val clues = signals.getJSONArray("clues")
            val amounts = signals.getJSONArray("amounts")
            val normalizedClues = JSONArray()
            val normalizedAmounts = JSONArray()
            require(clues.length() in 1..supportedClues.size && amounts.length() in 1..4)
            for (i in 0 until clues.length()) {
                normalizedClues.put(clues.getString(i).also { require(it in supportedClues) })
            }
            for (i in 0 until amounts.length()) {
                val item = amounts.getJSONObject(i)
                val minor = item.getLong("amount_minor")
                val currency = item.getString("currency")
                require(LiveMoney(minor, currency).isSupported())
                normalizedAmounts.put(JSONObject().put("amount_minor", minor).put("currency", currency))
            }
            val reference = signals.optString("reference").takeUnless { it == "null" || it.isEmpty() }
            require(reference == null || reference.matches(Regex("[a-f0-9]{64}")))
            val safeSignals = JSONObject().put("clues", normalizedClues).put("amounts", normalizedAmounts)
                .put("reference", reference ?: JSONObject.NULL)
            put(eventHeader(event).put("signals", safeSignals))
        }
    }

    private val supportedClues = setOf("purchase", "credit", "debit", "transfer", "own", "refund", "salary",
        "completed", "pending", "declined", "balance", "fee")

}

internal fun eventHeader(event: CaptureEvent): JSONObject = JSONObject().put("id", event.id)
    .put("revision", event.revision).put("channel", event.channel).put("received_at_ms", event.receivedAtMillis)
    .put("source_id", sourceHash(event.source))

private fun sourceHash(source: String): String = MessageDigest.getInstance("SHA-256")
        .digest(source.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
