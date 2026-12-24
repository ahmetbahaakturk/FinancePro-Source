package com.finanstakip.app.rehearsal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class SampleSync(private val ledger: SampleLedger, private val capture: SampleCapture) {
    suspend fun run(onChange: (SampleLedgerState) -> Unit) {
        val state = withContext(Dispatchers.IO) {
            val id = capture.claim()
            if (id == null && !ledger.snapshot().acknowledged) throw ProtocolError()
            val batch = ledger.startOrResume(id)
            var version = batch.version
            var target = batch.existingId
            while (!ledger.snapshot().acknowledged) {
                val decision = SampleDecision(
                    batch.id + "-" + version, version, if (target == null) "create" else "attach",
                    target, SAMPLE_AMOUNT, "TRY", "Ada Kahve", sampleEvidence,
                )
                val receipt = ledger.apply(batch.id, decision)
                if (receipt.status == "applied") ledger.acknowledge(batch.id, decision.id)
                else {
                    check(receipt.version > version)
                    version = receipt.version
                    target = receipt.existingId
                }
            }
            id?.let(capture::acknowledge)
            ledger.snapshot()
        }
        onChange(state)
    }
}
