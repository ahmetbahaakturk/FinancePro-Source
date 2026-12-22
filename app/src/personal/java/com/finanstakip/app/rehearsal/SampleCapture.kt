package com.finanstakip.app.rehearsal

import android.content.Context
import com.finanstakip.app.capture.CaptureEvent
import com.finanstakip.app.capture.CaptureQueue
import com.finanstakip.app.capture.EnqueueResult

/** Sample envelopes use their own queue. The transport sends only the agreed fixture identifier. */
internal class SampleCapture(private val context: Context, private val name: String = "personal_sample_queue.db") {
    fun claim(): String? = CaptureQueue(context, name).use { queue ->
        listOf(
            CaptureEvent("coffee-sms", 1, "sms", "sample-bank", 1_795_500_000_000L,
                "Örnek banka: Ada Kahve 150,00 TL ödendi. Ref EXAMPLE-COFFEE-01."),
            CaptureEvent("coffee-push", 1, "bank_push", "sample-bank", 1_795_500_008_000L,
                "Ada Kahve · 150,00 TL ödeme tamamlandı. Ref EXAMPLE-COFFEE-01."),
        ).forEach { event ->
            // Replaying the fixture after a crash must preserve the original eight-second spacing.
            when (queue.enqueue(event, nowMillis = event.receivedAtMillis)) {
                EnqueueResult.ADDED, EnqueueResult.REPLAY -> Unit
                EnqueueResult.CONFLICT, EnqueueResult.TOO_LARGE -> throw ProtocolError()
            }
        }
        // Opening the rehearsal is the foreground flush. Background batches use the five-minute deadline.
        val batch = queue.claim(flushNow = true) ?: return@use null
        if (batch.events.size != sampleEvidence.size || batch.events.map { it.id }.toSet() != sampleEvidence) {
            throw ProtocolError()
        }
        batch.id
    }

    fun acknowledge(id: String) {
        CaptureQueue(context, name).use { if (!it.acknowledge(id)) throw ProtocolError() }
    }
}
