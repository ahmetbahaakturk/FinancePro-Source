package com.finanstakip.app.capture

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureQueueTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "capture-test-${UUID.randomUUID()}.db"
    private val first = 1_000L
    private val due = first + 300_000L

    @After fun cleanup() { context.deleteDatabase(name) }

    @Test fun fixedWindowAndRetrySurviveRestartEvenWithNewEventsWaiting() {
        val push = event("first")
        val sms = event("second").copy(channel = "sms")
        CaptureQueue(context, name).use { queue ->
            assertNull(queue.nextDueAtMillis())
            assertNull(queue.claim(first, flushNow = true))
            assertEquals(EnqueueResult.ADDED, queue.enqueue(push, first))
            assertEquals(EnqueueResult.ADDED, queue.enqueue(sms, due - 1))
            assertNull(queue.claim(due - 1))
            assertEquals(due, queue.nextDueAtMillis())
        }
        val batch = CaptureQueue(context, name).use { queue ->
            // The worker woke late; a delivery at the deadline starts a different window.
            queue.enqueue(event("later"), due)
            requireNotNull(queue.claim(due + 1000)).also { assertEquals(listOf(push, sms), it.events) }
        }
        CaptureQueue(context, name).use { queue ->
            assertEquals(batch, queue.claim(due + 2000))
            assertFalse(queue.acknowledge("unrelated"))
            assertTrue(queue.acknowledge(batch.id))
            assertNull(queue.claim(due + 2000))
            val next = requireNotNull(queue.claim(due + 2000, flushNow = true))
            assertEquals(listOf(event("later")), next.events)
            assertTrue(queue.acknowledge(batch.id))
            assertEquals(next, queue.claim(due + 2500))
            assertTrue(queue.acknowledge(next.id))
            assertNull(queue.nextDueAtMillis())
        }
    }

    @Test fun pendingSmsAndPushSurviveALongOutageWhileSourceRevocationsStillApply() {
        val preferencesName = "queue-grants-" + UUID.randomUUID()
        val grants = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        val received = System.currentTimeMillis() - 35L * 24 * 60 * 60 * 1000
        val sms = event("old-sms").copy(channel = LiveIntake.SMS, receivedAtMillis = received,
            text = """{"message":"Synthetic SMS payment of 12 TRY"}""")
        val push = event("old-push").copy(receivedAtMillis = received,
            text = """{"message":"Synthetic bank notification for 12 TRY"}""")
        val selectedBanks = setOf(push.source)
        try {
            check(grants.edit().putLong("message_sms", received - 1).putLong("message_bank_push", received - 1).commit())
            val original = CaptureQueue(context, name).use { queue ->
                queue.enqueue(sms, received)
                queue.enqueue(push, received)
                requireNotNull(queue.claim(received, flushNow = true))
            }

            // The first request received no acknowledgment. Reopen the database as a later job would.
            CaptureQueue(context, name).use { queue ->
                queue.enqueue(push.copy(id = "unselected", source = "deselected-bank"), received + 1)
                queue.enqueue(sms.copy(id = "before-consent", receivedAtMillis = received - 2), received + 1)
                LiveIntake.discardRevokedEvents(queue, grants, selectedBanks)
                val retry = requireNotNull(queue.claim(flushNow = true))
                assertEquals(original, retry)
                assertEquals(listOf(sms, push), retry.events)
                assertTrue(queue.acknowledge(retry.id))
                assertNull(queue.nextDueAtMillis())
            }
        } finally {
            context.deleteSharedPreferences(preferencesName)
        }
    }

    @Test fun identityAndRevisionDetectOnlyTransportReplaysAndKeepConflictsOut() {
        val purchase = event("persistent")
        CaptureQueue(context, name).use { queue ->
            queue.enqueue(purchase, first)
            assertEquals(EnqueueResult.REPLAY, queue.enqueue(purchase, first + 1))
            val edit = purchase.copy(text = "Tamamlandı.")
            assertEquals(EnqueueResult.CONFLICT, queue.enqueue(edit, first + 1))
            assertEquals(EnqueueResult.ADDED, queue.enqueue(edit.copy(revision = 2), first + 1))
            assertEquals(EnqueueResult.ADDED, queue.enqueue(purchase.copy(id = "another"), first + 1))
            val batch = requireNotNull(queue.claim(first, flushNow = true))
            assertEquals(listOf(purchase, edit.copy(revision = 2), purchase.copy(id = "another")), batch.events)
            assertTrue(queue.acknowledge(batch.id))
        }
        CaptureQueue(context, name).use { queue ->
            assertEquals(EnqueueResult.REPLAY, queue.enqueue(purchase, due))
            assertEquals(EnqueueResult.CONFLICT, queue.enqueue(purchase.copy(text = "Farklı"), due))
            assertNull(queue.claim(due, flushNow = true))
        }
    }

    @Test fun countAndUtf8LimitsSplitOnEventBoundaries() {
        CaptureQueue(context, name).use { queue ->
            repeat(13) { queue.enqueue(event(it.toString()), first) }
            val a = requireNotNull(queue.claim(due))
            assertEquals((0..11).map(Int::toString), a.events.map { it.id })
            queue.acknowledge(a.id)
            val b = requireNotNull(queue.claim(due))
            assertEquals(listOf("12"), b.events.map { it.id })
            assertNotEquals(a.id, b.id)
            queue.acknowledge(b.id)
            val large = event("large").copy(text = "₺".repeat(15_000))
            queue.enqueue(large, due)
            queue.enqueue(large.copy(id = "large-2"), due)
            assertEquals(listOf(large), queue.claim(due, flushNow = true)?.events)
            assertEquals(EnqueueResult.TOO_LARGE, queue.enqueue(large.copy(text = "₺".repeat(22_000)), due))
        }
    }

    @Test fun serializedEscapesCannotExceedWireLimitOrBlockLaterEvents() {
        CaptureQueue(context, name).use { queue ->
            val escaped = event("escaped").copy(text = "\u0001".repeat(23_000))
            assertEquals(EnqueueResult.TOO_LARGE, queue.enqueue(escaped, first))
            val small = event("small")
            queue.enqueue(small, first)
            assertEquals(listOf(small), queue.claim(due)?.events)
        }
    }

    @Test fun overlappingWorkersReuseOneClaim() {
        CaptureQueue(context, name).use { it.enqueue(event("one"), first) }
        val workers = Executors.newFixedThreadPool(2)
        try {
            val claims = workers.invokeAll(List(2) {
                Callable { CaptureQueue(context, name).use { queue -> queue.claim(due) } }
            }).map { requireNotNull(it.get()) }
            assertEquals(claims.first(), claims.last())
        } finally {
            workers.shutdownNow()
        }
    }

    private fun event(id: String) = CaptureEvent(id, 1, "bank_push", "demo-bank", first, "Örnek ödeme")
}
