package com.finanstakip.app.capture

import android.app.job.JobScheduler
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.FinanceRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The host sends real emulator modem and notification deliveries while this test is running. */
@RunWith(AndroidJUnit4::class)
class PlatformCaptureTest {
    @Test fun platformCapturesAmountlessSmsAndExcludesSecurityCodes() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("live_os_roundtrip") == "true")
        val qemu = ProcessBuilder("/system/bin/getprop", "ro.kernel.qemu").start()
        assumeTrue(qemu.inputStream.bufferedReader().use { it.readText().trim() == "1" } && qemu.waitFor() == 0)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(LiveIntake.permitted(context, LiveIntake.SMS))
        check(!LiveIntake.selected(context, LiveIntake.SMS) && !LiveIntake.selected(context, LiveIntake.PUSH))
        val repo = FinanceRepository.get(context)
        val snapshot = runBlocking { repo.snapshot() }
        val scheduler = context.getSystemService(JobScheduler::class.java)
        // Exercise intake without a usable credential. Even an early scheduler run cannot contact a provider.
        val keyPrefs = context.getSharedPreferences("direct-provider-v1", 0)
        check(!keyPrefs.contains("cipher"))
        val previousJobs = scheduler.allPendingJobs.map { it.id }.toSet()
        val ready = File(context.cacheDir, "platform-capture-test-ready")
        val grant = File(context.cacheDir, "platform-capture-test-grant")
        CaptureQueue(context).use { queue ->
            check(queue.nextDueAtMillis() == null) { "Dedicated emulator must start with an empty capture queue" }
            try {
                check(keyPrefs.edit().putString("cipher", "").commit())
                grant.writeText("listener")
                val grantDeadline = SystemClock.elapsedRealtime() + 15_000L
                while (!LiveIntake.permitted(context, LiveIntake.PUSH) && SystemClock.elapsedRealtime() < grantDeadline) {
                    SystemClock.sleep(100)
                }
                assertTrue(LiveIntake.permitted(context, LiveIntake.PUSH))
                runBlocking {
                    repo.updateSettings { it.copy(trackedApps = it.trackedApps + TEST_SOURCE) }
                    LiveIntake.select(context, LiveIntake.SMS, true)
                    LiveIntake.select(context, LiveIntake.PUSH, true)
                }
                ready.writeText("ready")
                val deadline = SystemClock.elapsedRealtime() + 45_000L
                while (queued(queue).size < 4 && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(150)
                val events = queued(queue)
                assertEquals("Eligible modem deliveries", 3, events.count { it.channel == LiveIntake.SMS })
                assertEquals("Selected app notifications", 1, events.count { it.channel == LiveIntake.PUSH && it.source == TEST_SOURCE })
                assertEquals(4, events.size)
                val texts = events.map { JSONObject(it.text).getString("message") }
                for (amount in listOf("150,00 TL", "42,00 TL", "99,00 TL")) {
                    assertEquals(1, texts.count { amount in it })
                }
                assertFalse(texts.any { "643291" in it || "175,00 TL" in it })
                assertEquals(1, texts.count { it == "Iadeniz hesabiniza yatirildi." })
                assertEquals(3, texts.count { "DEMO-ref" in it })
                assertTrue(scheduler.allPendingJobs.any {
                    it.service.className == LiveCaptureJob::class.java.name && it.isPersisted && it.id !in previousJobs
                })
                assertEquals(snapshot.transactions, runBlocking { repo.snapshot().transactions })
            } finally {
                keyPrefs.edit().remove("cipher").commit()
                ready.delete()
                grant.delete()
                runBlocking {
                    LiveIntake.select(context, LiveIntake.SMS, false)
                    LiveIntake.select(context, LiveIntake.PUSH, false)
                    repo.updateSettings { it.copy(trackedApps = snapshot.settings.trackedApps) }
                }
                scheduler.allPendingJobs.filter {
                    it.service.className == LiveCaptureJob::class.java.name && it.id !in previousJobs
                }.forEach { scheduler.cancel(it.id) }
            }
        }
    }

    private fun queued(queue: CaptureQueue) =
        queue.readableDatabase.rawQuery("SELECT payload FROM outbox ORDER BY sequence", null).use { rows ->
            buildList { while (rows.moveToNext()) add(CaptureEvent.decode(rows.getString(0))) }
        }

    private companion object {
        const val TEST_SOURCE = "com.android.shell"
    }
}
