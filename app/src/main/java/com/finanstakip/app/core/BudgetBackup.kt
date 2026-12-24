package com.finanstakip.app.core

import android.system.Os
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.security.MessageDigest

private const val MAX_MANIFEST_BYTES = 16 * 1024 * 1024
internal class BudgetManifestTooLarge : java.io.IOException("Budget index exceeds the archive limit")
private val sha256Pattern = Regex("[0-9a-f]{64}")
private val hex = "0123456789abcdef".toCharArray()

/** The caller owns this immutable staging area until the transfer has finished. */
internal class BudgetBackup internal constructor(
    val manifest: ByteArray,
    val blobs: Map<String, File>,
    val hasData: Boolean,
    private val staging: File,
) : AutoCloseable {
    val digest: String = hashBytes(manifest)
    override fun close() { staging.deleteRecursively() }
}

private fun ByteArray.toHex(): String = buildString(size * 2) {
    for (byte in this@toHex) {
        val n = byte.toInt() and 255
        append(hex[n ushr 4])
        append(hex[n and 15])
    }
}

private fun hashBytes(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

private fun hashFile(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().toHex()
}

// Imported private files are immutable: edits remove an attachment or import a new ID.
// Reuse their digest when ordinary ledger edits trigger another snapshot.
private val fileDigests = LruCache<String, String>(2048)

private fun immutableDigest(file: File): String {
    val stat = Os.stat(file.path)
    val key = "${file.path}|${stat.st_dev}|${stat.st_ino}|${stat.st_mtime}|${stat.st_size}"
    return fileDigests.get(key) ?: hashFile(file).also { fileDigests.put(key, it) }
}

private fun FinanceState.attachmentsById(): Map<String, Attachment> = buildMap {
    val all = transactions.asSequence().flatMap { it.attachments } + debts.asSequence().flatMap { it.attachments }
    for (attachment in all) {
        val previous = put(attachment.id, attachment)
        require(previous == null || previous == attachment) { "Conflicting attachment identity" }
    }
}

private fun writeManifest(db: FinanceDatabase, files: AttachmentStorage, stage: File?, blobs: MutableMap<String, File>): JSONObject {
    val manifest = db.exportBudgetTables()
    val docs = manifest.budgetState().attachmentsById().toSortedMap()
    val entries = JSONArray()
    for ((id, attachment) in docs) {
        val source = files.budgetFile(attachment)
        check(source.isFile) { "A referenced attachment is missing" }
        val hash = immutableDigest(source)
        if (stage != null && hash !in blobs) {
            val target = File(stage, hash)
            try {
                Files.createLink(target.toPath(), source.toPath())
            } catch (_: java.io.IOException) {
                source.copyTo(target)
            }
            blobs[hash] = target
        }
        entries.put(JSONArray().put(id).put(hash).put(source.length()))
    }
    return manifest.put("attachments", entries)
}

private fun JSONObject.encoded(): ByteArray = toString().toByteArray(Charsets.UTF_8).also {
    if (it.size > MAX_MANIFEST_BYTES) throw BudgetManifestTooLarge()
}

internal suspend fun FinanceRepository.exportBackup(): BudgetBackup = withBudgetStorage { db, files ->
    val stage = files.backupWorkspace()
    var ready = false
    try {
        val blobs = mutableMapOf<String, File>()
        val document = writeManifest(db, files, stage, blobs)
        BudgetBackup(document.encoded(), blobs, document.hasBudgetData(), stage).also { ready = true }
    } finally {
        if (!ready) stage.deleteRecursively()
    }
}

private data class BackupFile(val attachment: Attachment, val hash: String, val bytes: Long)

private fun JSONObject.backupFiles(state: FinanceState): List<BackupFile> {
    val byId = state.attachmentsById()
    val entries = getJSONArray("attachments")
    val seen = mutableSetOf<String>()
    require(entries.length() == byId.size)
    return List(entries.length()) { i ->
        val e = entries.getJSONArray(i)
        val id = e.getString(0)
        val hash = e.getString(1)
        val bytes = e.get(2)
        require(e.length() == 3 && seen.add(id) && sha256Pattern.matches(hash) && (bytes is Int || bytes is Long))
        BackupFile(byId.getValue(id), hash, (bytes as Number).toLong().also { require(it >= 0) })
    }
}

/** Fails on a stale local snapshot. No referenced local file is overwritten, even on a partially failed restore. */
internal suspend fun FinanceRepository.restoreBackup(
    manifest: ByteArray,
    blobs: Map<String, File>,
    expectedLocalHash: String,
): Unit = withContext(Dispatchers.IO) {
    require(manifest.size <= MAX_MANIFEST_BYTES && sha256Pattern.matches(expectedLocalHash))
    val document = JSONObject(manifest.toString(Charsets.UTF_8))
    val docs = document.backupFiles(document.budgetState())
    require(blobs.keys == docs.mapTo(mutableSetOf()) { it.hash })
    // Verify every supplied blob, including blobs which might already exist on the phone.
    val sizes = docs.groupBy { it.hash }.mapValues { (_, values) -> values.map { it.bytes }.distinct().single() }
    for ((hash, source) in blobs) {
        require(source.isFile && source.length() == sizes.getValue(hash) && hashFile(source) == hash) { "Damaged attachment" }
    }
    withBudgetStorage(refreshAfter = true) { db, files ->
        val current = writeManifest(db, files, null, mutableMapOf()).encoded()
        check(hashBytes(current) == expectedLocalHash) { "Local budget changed during restore" }
        val installed = mutableListOf<File>()
        var committed = false
        try {
            for (doc in docs) {
                val destination = files.budgetFile(doc.attachment)
                if (destination.exists()) {
                    require(destination.isFile && destination.length() == doc.bytes && hashFile(destination) == doc.hash) {
                        "Conflicting local attachment"
                    }
                } else {
                    installBlob(blobs.getValue(doc.hash), destination, doc)
                    installed += destination
                }
            }
            db.replaceBudgetTables(document)
            committed = true
        } finally {
            if (!committed) installed.forEach { it.delete(); it.parentFile?.delete() }
        }
    }
}

private fun installBlob(source: File, destination: File, doc: BackupFile) {
    val parent = checkNotNull(destination.parentFile)
    check(parent.isDirectory || parent.mkdirs())
    val temp = File.createTempFile(".restore-", ".part", parent)
    try {
        FileOutputStream(temp).use { out ->
            source.inputStream().use { it.copyTo(out, 65536) }
            out.fd.sync()
        }
        require(temp.length() == doc.bytes && hashFile(temp) == doc.hash)
        Files.move(temp.toPath(), destination.toPath())
    } finally { temp.delete() }
}
