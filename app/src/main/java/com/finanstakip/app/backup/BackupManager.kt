package com.finanstakip.app.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.exportBackup
import com.finanstakip.app.core.restoreBackup
import com.finanstakip.app.withRestoreGuard
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class BackupState { LOCAL, BUSY, SAVED, FAILED, RESTORED, CONFLICT }

internal object BackupManager {
    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val progress = MutableStateFlow(BackupState.LOCAL)
    val status = progress.asStateFlow()
    private fun prefs(context: Context) = context.getSharedPreferences("document_backup", Context.MODE_PRIVATE)
    fun linked(context: Context) = prefs(context).contains("uri")
    fun lastSaved(context: Context) = prefs(context).getLong("saved", 0)

    fun resume(context: Context) {
        scope.launch { if (linked(context)) save(context) }
    }

    fun changed(context: Context) {
        if (linked(context)) BackupJobs.schedule(context)
    }

    private suspend fun perform(action: suspend () -> BackupState) = withContext(Dispatchers.IO) {
        lock.withLock {
            progress.value = BackupState.BUSY
            try {
                action()
            } catch (e: CancellationException) {
                progress.value = BackupState.FAILED
                throw e
            } catch (_: Exception) {
                BackupState.FAILED
            }.also { progress.value = it }
        }
    }

    private fun checkDocument(context: Context, uri: Uri) {
        require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
        require(uri.authority != context.packageName + ".attachments")
    }

    // A persisted document grant is the only destination. Never fall back to another account or file.
    suspend fun connect(context: Context, uri: Uri) = perform {
        checkDocument(context, uri)
        check(!linked(context))
        val resolver = context.contentResolver
        resolver.takePersistableUriPermission(uri, ACCESS)
        try {
            require(resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission })
            check(prefs(context).edit().putString("uri", uri.toString()).commit())
            write(context, uri, true)
        } finally {
            if (!prefs(context).contains("hash")) detach(context, uri)
        }
    }

    suspend fun disconnect(context: Context) = perform {
        prefs(context).getString("uri", null)?.let { detach(context, Uri.parse(it)) }
        BackupState.LOCAL
    }

    private fun detach(context: Context, uri: Uri) {
        check(prefs(context).edit().clear().commit())
        try {
            context.contentResolver.releasePersistableUriPermission(uri, ACCESS)
        } catch (_: SecurityException) {
            // The provider may already have revoked the grant.
        }
    }

    suspend fun save(context: Context, force: Boolean = false) = perform {
        val destination = prefs(context).getString("uri", null) ?: return@perform BackupState.LOCAL
        write(context, Uri.parse(destination), force)
    }

    private suspend fun write(context: Context, uri: Uri, force: Boolean): BackupState {
        val saved = prefs(context)
        val resolver = context.contentResolver
        val repo = FinanceRepository.get(context)
        repo.exportBackup().use { snapshot ->
            val previous = saved.getString("hash", null)
            if (!force && previous == snapshot.digest) {
                check(resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission })
                return BackupState.SAVED
            }
            val archive = File.createTempFile("budget-", ".fbp", context.cacheDir)
            try {
                BackupArchive.pack(archive, snapshot)
                val expected = archive.inputStream().use { it.copyChecked() }
                val existing = checkNotNull(resolver.openInputStream(uri)).use { it.copyChecked() }
                if (existing != saved.getString("document", checksum(byteArrayOf())) && existing != expected) {
                    return BackupState.CONFLICT
                }
                if (existing != expected) {
                    // Some document providers only implement the basic write mode.
                    val stream = try {
                        resolver.openOutputStream(uri, "wt")
                    } catch (_: java.io.FileNotFoundException) {
                        resolver.openOutputStream(uri, "w")
                    }
                    checkNotNull(stream).use { out ->
                        archive.inputStream().use { it.copyTo(out) }
                    }
                    check(checkNotNull(resolver.openInputStream(uri)).use { it.copyChecked() } == expected)
                }
                check(saved.edit().putString("hash", snapshot.digest).putString("document", expected)
                    .putLong("saved", System.currentTimeMillis()).commit())
                return BackupState.SAVED
            } finally {
                archive.delete()
            }
        }
    }

    /** A restore never links the input for future writes. Disconnect before selecting an older snapshot. */
    suspend fun restore(context: Context, uri: Uri, localHash: String) = perform {
        checkDocument(context, uri)
        check(!linked(context))
        val temp = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "restore-").toFile()
        try {
            val file = File(temp, "input.fbp")
            checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                file.outputStream().use { input.copyChecked(it) }
            }
            val parts = BackupArchive.unpack(file, temp)
            withRestoreGuard(context) {
                FinanceRepository.get(context).restoreBackup(parts.manifest, parts.blobs, localHash)
            }
            BackupState.RESTORED
        } finally {
            temp.deleteRecursively()
        }
    }
}

internal fun InputStream.copyChecked(output: OutputStream? = null): String {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    var total = 0L
    while (true) {
        val size = read(buffer)
        if (size == -1) break
        total += size
        require(size > 0 && total <= MAX_ARCHIVE)
        hash.update(buffer, 0, size)
        output?.write(buffer, 0, size)
    }
    return hash.digest().hex()
}
