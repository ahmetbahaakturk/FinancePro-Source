package com.finanstakip.app.backup

import android.content.ContextWrapper
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.auth.AuthRejected
import com.finanstakip.app.auth.OwnerSessions
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.core.FinanceDatabase
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.exportBackup
import com.finanstakip.app.core.restoreBackup
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Owner-authorized real backup verification. Recovered data stays in a disposable database and files directory. */
@RunWith(AndroidJUnit4::class)
class OwnerBackupSmokeTest {
    @Test fun recoverConfirmedOwnerBackupToIsolatedStorage() = runBlocking(Dispatchers.IO) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOwnerBackup") == "true")
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext.applicationContext
        var phase = BackupManager.sync(context)
        if (phase == BackupPhase.PENDING) phase = BackupManager.sync(context)
        assertEquals(BackupPhase.SAVED, phase)
        val storage = PersonalAuthStorage(context)
        val services = requireNotNull(PersonalServices.configured)
        val api = BackupApi(services.paymentsUrl, {
            OwnerSessions.current(services.auth, storage)?.accessToken ?: throw AuthRejected()
        }, storage.paymentInstallation())
        val head = api.head()
        val workspace = File(context.cacheDir, "verify-budget-" + UUID.randomUUID()).apply { check(mkdirs()) }
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir(): File = File(workspace, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(workspace, "cache").apply { mkdirs() }
        }
        val name = "verify-budget-" + UUID.randomUUID() + ".db"
        try {
            val archive = File(workspace, "download")
            BackupTransfer(api).download(head, archive)
            val parts = BackupArchive.unpack(archive, workspace)
            val sourceHash = FinanceRepository.get(context).exportBackup().use { it.digest }
            assertEquals("Downloaded snapshot differs from local budget", sourceHash, checksum(parts.manifest))
            FinanceDatabase(isolated, name).use { db ->
                val recovered = FinanceRepository(isolated, db)
                val emptyFingerprint = recovered.exportBackup().use { it.digest }
                recovered.restoreBackup(parts.manifest, parts.blobs, emptyFingerprint)
                val after = recovered.exportBackup().use { it.digest }
                assertEquals("Restored budget or attachment differs", sourceHash, after)
                val state = recovered.snapshot()
                runner.sendStatus(0, Bundle().apply {
                    putInt("protectedTransactions", state.transactions.size)
                    putInt("protectedDebts", state.debts.size)
                    putInt("protectedPlans", state.plans.size)
                    putInt("protectedNames", state.names.size)
                    putInt("protectedFiles", parts.blobs.size)
                })
            }
        } finally {
            context.deleteDatabase(name)
            workspace.deleteRecursively()
        }
        Unit
    }
}
