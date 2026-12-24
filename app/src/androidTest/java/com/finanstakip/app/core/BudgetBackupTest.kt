package com.finanstakip.app.core

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.backup.BackupArchive
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class BudgetBackupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val area = File(context.cacheDir, "backup-instrumentation-${newId()}").apply { mkdirs() }
    private val stores = mutableListOf<FinanceDatabase>()

    private inner class Device(name: String) : ContextWrapper(context) {
        val root = File(area, name).apply { mkdirs() }
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
        override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        val db = FinanceDatabase(this, "backup-test-${newId()}.db").also(stores::add)
        val repo = FinanceRepository(this, db)
        val attachment = Attachment(newId(), "Voucher.pdf", "application/pdf")
        val file get() = File(filesDir, "attachments/${attachment.id}/${attachment.name}")
    }

    @Test fun documentRoundTripRejectsEditedManifestAndTruncation() = runBlocking {
        val original = Device("export")
        val file = File(area, "backup.fbp")
        original.repo.exportBackup().use { snapshot ->
            BackupArchive.pack(file, snapshot)
            val bytes = file.readBytes()
            val restored = BackupArchive.unpack(file, area)
            assertArrayEquals(snapshot.manifest, restored.manifest)
            file.writeBytes(bytes.dropLast(1).toByteArray())
            assertTrue(runCatching { BackupArchive.unpack(file, area) }.isFailure)
            bytes[12] = (bytes[12].toInt() xor 1).toByte()
            file.writeBytes(bytes)
            assertTrue(runCatching { BackupArchive.unpack(file, area) }.isFailure)
        }
    }

    @After fun cleanup() {
        stores.forEach { it.close(); context.deleteDatabase(it.databaseName) }
        area.deleteRecursively()
    }

    @Test fun newInstallRestoresBudgetFilesPreferencesAndAiReceipts() = runBlocking {
        val old = Device("old")
        val fresh = Device("new")
        val date = LocalDate.of(2026, 1, 2)
        val payment = Transaction(kind = TransactionKind.EXPENSE, amount = 15000, currency = "TRY", party = "Cafe",
            date = date, time = LocalTime.NOON, description = "Handwritten note", attachments = listOf(old.attachment))
        val debt = Debt(receivable = true, amount = 1400, currency = "EUR", party = "Friend", date = date,
            attachments = listOf(old.attachment))
        val plan = RecurringPlan(kind = TransactionKind.INCOME, amount = 3500, currency = "USD", party = "Salary",
            category = "category_salary", startDate = date)
        val name = SavedName(name = "Cafe", category = "category_other")
        val fixture = byteArrayOf(37, 80, 68, 70, -42, 0)
        old.file.parentFile!!.mkdirs()
        old.file.writeBytes(fixture)
        assertTrue(old.repo.saveTransaction(payment))
        assertTrue(old.repo.saveDebt(debt))
        assertTrue(old.repo.savePlan(plan))
        assertTrue(old.repo.saveName(name))
        assertTrue(old.repo.updateSettings { it.copy(language = "de", darkMode = true, trackedApps = setOf("fixture.bank")) })
        val beforeNotice = old.repo.backupChanges.value
        assertTrue(old.repo.addNotice(BankNotice(newId(), "fixture.bank", "Bank", "private-inbox-only", date, LocalTime.NOON)))
        assertEquals(beforeNotice, old.repo.backupChanges.value)
        val id = newId()
        val batch = newId()
        val events = JSONArray().put(JSONObject().put("id", id).put("revision", 1).put("channel", "sms")
            .put("source_id", "b".repeat(64)).put("received_at_ms", 1_795_000_000_000L)
            .put("signals", JSONObject().put("clues", JSONArray(listOf("completed","credit","salary")))
                .put("reference", "a".repeat(64)).put("amounts", JSONArray().put(
                    JSONObject().put("currency","TRY").put("amount_minor", 55000)))))
        val groups = JSONArray().put(JSONObject().put("event_ids", JSONArray(listOf(id))).put("action","create")
            .put("kind","income").put("amount_minor",55000).put("currency","TRY").put("target",JSONObject.NULL)
            .put("category","category_salary"))
        assertTrue(old.repo.applyLiveBatch(batch, events, groups))
        val prior = old.repo.livePrior().toString()
        val emptyHash = fresh.repo.exportBackup().use { assertFalse(it.hasData); it.digest }

        old.repo.exportBackup().use { backup ->
            assertTrue(backup.hasData)
            assertFalse(String(backup.manifest).contains("private-inbox-only"))
            assertEquals(1, backup.blobs.size)
            fresh.repo.restoreBackup(backup.manifest, backup.blobs, emptyHash)
            val restored = fresh.repo.snapshot()
            val expected = old.repo.snapshot()
            assertEquals(expected.copy(notices = emptyList(), transactions = expected.transactions.sortedBy { it.id }),
                restored.copy(transactions = restored.transactions.sortedBy { it.id }))
            assertArrayEquals(fixture, File(fresh.filesDir, "attachments/${old.attachment.id}/Voucher.pdf").readBytes())
            assertEquals(prior, fresh.repo.livePrior().toString())
            assertTrue(fresh.repo.applyLiveBatch(batch, events, groups))
            assertEquals(2, fresh.repo.snapshot().transactions.size)
            fresh.repo.exportBackup().use { assertEquals(backup.digest, it.digest) }
            assertTrue(old.repo.saveDebt(debt.copy(attachments = emptyList())))
            assertTrue(old.repo.saveTransaction(payment.copy(attachments = emptyList())))
            assertFalse(old.file.exists())
            assertArrayEquals(fixture, backup.blobs.values.single().readBytes())
        }
    }

    @Test fun staleSnapshotAndCorruptDataLeaveExistingBudgetIntact() = runBlocking {
        val source = Device("origin")
        val target = Device("destination")
        source.file.parentFile!!.mkdirs()
        source.file.writeBytes(byteArrayOf(1,2,3,4))
        val debt = Debt(receivable = false, amount = 50, currency = "TRY", party = "Fixture", date = LocalDate.now(),
            attachments = listOf(source.attachment))
        assertTrue(source.repo.saveDebt(debt))
        val beforeEdit = target.repo.exportBackup().use { it.digest }
        assertTrue(target.repo.updateSettings { it.copy(language = "es", fontScale = 1.25f) })
        val beforeRestore = target.repo.exportBackup().use { assertTrue(it.hasData); it.digest }
        source.repo.exportBackup().use { backup ->
            assertTrue(runCatching { target.repo.restoreBackup(backup.manifest, backup.blobs, beforeEdit) }.isFailure)
            val badFile = File(area, "invalid.pdf").apply { writeBytes(byteArrayOf(4,3,2,1)) }
            val corruptedBlob = mapOf(backup.blobs.keys.single() to badFile)
            assertTrue(runCatching { target.repo.restoreBackup(backup.manifest, corruptedBlob, beforeRestore) }.isFailure)
            val broken = JSONObject(backup.manifest.decodeToString()).apply {
                getJSONArray("live_evidence").put(JSONArray().put(newId()).put(1).put(newId()))
            }.toString().toByteArray()
            assertTrue(runCatching { target.repo.restoreBackup(broken, backup.blobs, beforeRestore) }.isFailure)
            target.repo.exportBackup().use { assertEquals(beforeRestore, it.digest) }
            assertFalse(File(target.filesDir, "attachments/${source.attachment.id}/Voucher.pdf").exists())
        }
    }
}
