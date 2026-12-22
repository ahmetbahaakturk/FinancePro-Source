package com.finanstakip.app.backup

import android.content.Context
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.core.*
import com.finanstakip.app.rehearsal.Installation
import com.finanstakip.app.rehearsal.localTls
import java.io.File
import java.net.URI
import java.time.LocalDate
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupReinstallTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val args = InstrumentationRegistry.getArguments()
    private val context: Context = instrumentation.targetContext
    private val repo by lazy { FinanceRepository.get(context) }
    private val endpoint = args.getString("backupEndpoint").orEmpty()
    private val certificate by lazy { localTls(requireNotNull(args.getString("sampleCa"))) }
    private val attachment = Attachment("backup-lab-receipt", "receipt.pdf", "application/pdf")
    private val file get() = File(context.filesDir, "attachments/${attachment.id}/${attachment.name}")
    // Cross the chunk boundary so a metadata-only upload would fail this restore.
    private val receipt get() = ByteArray(CHUNK_BYTES + 64) { (it * 7).toByte() }
    private val original = Debt("backup-lab-debt", false, 12300, "TRY", "Local lab",
        LocalDate.of(2026, 11, 1), description = "Fictional invoice", attachments = listOf(attachment))

    private fun fixtureOnly() {
        assumeTrue("Requires the disposable emulator harness", endpoint.isNotEmpty())
        require(Build.HARDWARE in setOf("ranchu", "goldfish") && URI(endpoint).host == "localhost" &&
            URI(endpoint).scheme == "https")
    }

    private fun client(installation: Installation): BackupApi =
        BackupApi(endpoint, { requireNotNull(args.getString("sampleToken")) }, installation) { url ->
            (url.openConnection() as HttpsURLConnection).apply { sslSocketFactory = certificate.socketFactory }
        }

    private suspend fun sync(choice: BackupResolution? = null) =
        BackupManager.syncWithApi(context, choice) { _, id -> client(id) }

    @Test fun uploadBeforeUninstall() = runBlocking {
        fixtureOnly()
        assertTrue(repo.snapshot().debts.isEmpty())
        file.parentFile!!.mkdirs()
        file.writeBytes(receipt)
        assertTrue(repo.saveDebt(original))
        assertTrue(repo.saveName(SavedName("retired-contact", "Fixture store", "category_groceries")))
        assertTrue(repo.updateSettings { it.copy(language = "tr", showDate = false) })
        assertEquals(BackupPhase.PENDING, sync()) // The gateway lost the first server commit acknowledgment.
        assertTrue(repo.saveDebt(original.copy(description = "Second offline edit")))
        assertTrue(BackupManager.pending(context))
    }

    @Test fun reconnectAfterProcessRestart() = runBlocking {
        fixtureOnly()
        val network = MutableStateFlow(false)
        val phases = Channel<BackupPhase>(Channel.UNLIMITED)
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            observeBudgetChanges(repo.backupChanges, network) { phases.send(sync()) }
        }
        try {
            assertEquals("Second offline edit", repo.snapshot().debts.single().description)
            assertTrue(BackupManager.pending(context))
            assertEquals("retired-contact", repo.snapshot().names.single().id)
            assertTrue(repo.deleteName("retired-contact"))
            network.value = true
            assertEquals(BackupPhase.SAVED, withTimeout(30_000) { phases.receive() })
            // Further edits on a connected phone trigger a write without manually invoking sync.
            assertTrue(repo.saveDebt(original.copy(description = "Third online edit")))
            assertEquals(BackupPhase.SAVED, withTimeout(30_000) { phases.receive() })
        } finally {
            watcher.cancelAndJoin()
        }
        val head = client(PersonalAuthStorage(context).paymentInstallation()).head()
        assertEquals(3L, head.revision)
        assertTrue(head.chunks.size >= 2)
    }

    @Test fun restoreAfterUninstall() = runBlocking {
        fixtureOnly()
        assertTrue(repo.snapshot().debts.isEmpty())
        assertTrue(BackupManager.lastSaved(context) == 0L)
        assertFalse(file.exists())
        val storage = PersonalAuthStorage(context)
        val created = storage.paymentInstallation()
        assertEquals(BackupPhase.PENDING, sync()) // The new installation's recovery response was lost.
        assertTrue(repo.snapshot().debts.isEmpty())
        assertEquals(BackupPhase.SAVED, sync())
        val bound = storage.paymentInstallation()
        assertNotEquals(created.id, bound.id)
        assertEquals(created.secret, bound.secret)
        assertEquals(listOf(original.copy(description = "Third online edit")), repo.snapshot().debts)
        assertFalse(repo.snapshot().settings.showDate)
        assertTrue(repo.snapshot().names.isEmpty())
        assertArrayEquals(receipt, file.readBytes())
        assertEquals(3L, client(bound).head().revision)
    }

    @Test fun divergentChangesRequireAChoice() = runBlocking {
        fixtureOnly()
        assertEquals(listOf(original.copy(description = "Third online edit")), repo.snapshot().debts)
        val api = client(PersonalAuthStorage(context).paymentInstallation())
        val remote = original.copy(id = "other-debt", party = "Remote revision", attachments = emptyList())
        val name = "divergence-${newId()}.db"
        val archive = File(context.cacheDir, "divergence.fbp")
        try {
            FinanceDatabase(context, name).use { db ->
                val other = FinanceRepository(context, db)
                assertTrue(other.saveDebt(remote))
                other.exportBackup().use { BackupArchive.pack(archive, it) }
            }
            val next = BackupTransfer(api).upload(archive, api.head())
            assertEquals(4L, next.revision)
            assertTrue(repo.saveDebt(original.copy(party = "Local edit")))
            assertEquals(BackupPhase.CONFLICT, sync())
            val conflict = requireNotNull(BackupManager.status.value.conflict)
            assertEquals("Local edit", repo.snapshot().debts.single().party)
            assertTrue(repo.saveDebt(original.copy(party = "Newer edit")))
            assertEquals(BackupPhase.CONFLICT, sync(BackupResolution(conflict, BackupChoice.SERVER)))
            val latest = requireNotNull(BackupManager.status.value.conflict)
            assertNotEquals(conflict, latest)
            assertEquals(BackupPhase.SAVED, sync(BackupResolution(latest, BackupChoice.SERVER)))
            assertEquals(listOf(remote), repo.snapshot().debts)
            assertFalse(file.exists())
        } finally {
            context.deleteDatabase(name)
            archive.delete()
        }
    }
}
