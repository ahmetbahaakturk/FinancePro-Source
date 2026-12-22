package com.finanstakip.app.rehearsal

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SampleLedgerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "payment-test-${UUID.randomUUID()}.db"

    @After fun cleanup() { context.deleteDatabase(name) }

    @Test fun replayAfterProcessRestartPreservesOneExpenseAndItsReceipt() {
        val decision = createDecision(0)
        val (batch, receipt) = SampleLedger(context, name).use { db ->
            val batch = db.startOrResume()
            batch to db.apply(batch.id, decision)
        }
        SampleLedger(context, name).use { db ->
            assertEquals(batch, db.startOrResume())
            assertEquals(receipt, db.apply(batch.id, decision))
            assertEquals("applied", receipt.status)
            db.acknowledge(batch.id, decision.id)
            val state = db.snapshot()
            assertEquals(SAMPLE_AMOUNT, state.entry?.amountMinor)
            assertFalse(state.entry!!.manual)
            assertTrue(state.acknowledged)
            assertEquals(2, state.evidenceCount)
        }
    }

    @Test fun manualEntryWhileDecisionIsRunningRequiresReconciliation() {
        SampleLedger(context, name).use { db ->
            val batch = db.startOrResume()
            db.addManual()
            val old = db.apply(batch.id, createDecision(0))
            assertEquals("stale", old.status)
            assertEquals(0, db.snapshot().evidenceCount)
            val manualId = db.snapshot().entry!!.id
            assertEquals(manualId, old.existingId)
            val fresh = createDecision(old.version).copy(action = "attach", target = manualId)
            val applied = db.apply(batch.id, fresh)
            assertEquals("applied", applied.status)
            db.acknowledge(batch.id, fresh.id)
            val state = db.snapshot()
            assertEquals(manualId, state.entry?.id)
            assertTrue(state.entry!!.manual)
            assertEquals(2, state.evidenceCount)
        }
    }

    @Test fun acknowledgmentWithoutALocalCommitIsRejected() {
        SampleLedger(context, name).use { db ->
            val batch = db.startOrResume()
            val failure = runCatching { db.acknowledge(batch.id, null) }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue(failure is ProtocolError)
            assertFalse(db.snapshot().acknowledged)
        }
    }

    private fun createDecision(version: Long) = SampleDecision(
        UUID.randomUUID().toString(), version, "create", null, SAMPLE_AMOUNT, "TRY", "Ada Kahve", sampleEvidence,
    )
}
