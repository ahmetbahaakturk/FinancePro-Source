package com.finanstakip.app.capture

import android.content.Context
import com.finanstakip.app.auth.AuthRejected
import com.finanstakip.app.auth.OwnerSessions
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.LiveMoney
import com.finanstakip.app.core.isSupported
import com.finanstakip.app.rehearsal.ProtocolError
import com.finanstakip.app.rehearsal.SampleApi
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object LiveDelivery {
    private val sending = Mutex()

    suspend fun drain(context: Context, flush: Boolean) = withContext(Dispatchers.IO) {
        sending.withLock {
            val services = PersonalServices.configured ?: return@withLock
            val repo = FinanceRepository.get(context)
            CaptureQueue(context).use { queue ->
                val storage = PersonalAuthStorage(context)
                val session = OwnerSessions.current(services.auth, storage) ?: throw AuthRejected()
                val api = SampleApi(services.paymentsUrl, { session.accessToken },
                    storage.paymentInstallation())
                api.register()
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
                        val active = LiveIntake.access.withLock {
                            LiveIntake.prune(context, queue)
                            queue.isActive(batch.id)
                        }
                        if (!active) break
                        if (part.events.first().isMessage) {
                            api.stageMessages(part.id, messageRequest(part, repo.snapshot()))
                            MessageInbox.schedulePoll(context)
                            continue
                        }
                        val events = encodeEvents(part)
                        val groups = api.classify(part.id, JSONObject().put("events", events).put("prior", repo.livePrior()))
                        LiveIntake.access.withLock {
                            LiveIntake.prune(context, queue)
                            if (queue.isActive(batch.id) && !repo.applyLiveBatch(part.id, events, groups)) throw ProtocolError()
                        }
                    }
                    LiveIntake.access.withLock {
                        LiveIntake.prune(context, queue)
                        if (queue.isActive(batch.id)) {
                            check(queue.acknowledge(batch.id))
                            MessageInbox.localCount(queue.pendingCount())
                            if (batch.events.none { it.isMessage }) LiveIntake.processed(context, queue.nextDueAtMillis() != null)
                        }
                    }
                }
                MessageInbox.collect(context, repo, api::nextMessageResult)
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
