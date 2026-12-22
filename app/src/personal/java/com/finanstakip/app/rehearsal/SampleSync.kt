package com.finanstakip.app.rehearsal

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal class SampleSync(
    private val ledger: SampleLedger,
    private val api: SampleApi,
    private val capture: SampleCapture,
) {
    suspend fun run(onChange: (SampleLedgerState) -> Unit = {}) {
        val (queueId, batch) = withContext(Dispatchers.IO) {
            val queueId = capture.claim()
            if (queueId == null && !ledger.snapshot().acknowledged) throw ProtocolError()
            queueId to ledger.startOrResume(queueId)
        }
        api.register()
        var reply = api.submit(batch)
        repeat(30) {
            when (reply.state) {
                SampleServiceState.QUEUED, SampleServiceState.RUNNING -> {
                    delay(1_000)
                    reply = api.poll(batch.id)
                }
                SampleServiceState.READY -> {
                    val decision = reply.decision ?: throw ProtocolError()
                    val receipt = withContext(Dispatchers.IO) { ledger.apply(batch.id, decision) }
                    onChange(withContext(Dispatchers.IO) { ledger.snapshot() })
                    reply = api.report(batch.id, receipt)
                }
                SampleServiceState.ACKNOWLEDGED -> {
                    val decision = reply.decision
                    onChange(withContext(Dispatchers.IO) {
                        ledger.acknowledge(batch.id, decision?.id)
                        queueId?.let(capture::acknowledge)
                        ledger.snapshot()
                    })
                    return
                }
            }
        }
        throw IOException("Sample still processing")
    }
}
