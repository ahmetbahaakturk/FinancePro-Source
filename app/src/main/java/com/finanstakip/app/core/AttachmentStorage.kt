package com.finanstakip.app.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File

internal class AttachmentStorage(private val context: Context, private val previewSession: String? = null) {
    private val folder = if (previewSession == null) File(context.filesDir, "attachments")
    else File(context.cacheDir, "preview_attachments/$previewSession")

    fun writeSample(attachment: Attachment, contents: String) {
        check(previewSession != null)
        runCatching {
            val destination = file(attachment)
            destination.parentFile?.mkdirs()
            destination.writeText(contents)
        }
    }

    fun discardPreview() {
        if (previewSession != null) folder.deleteRecursively()
    }

    fun import(uri: Uri): Attachment? = runCatching {
        val id = newId()
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }?.safeName() ?: id
        val destination = File(folder, "$id/$name")
        destination.parentFile?.mkdirs()
        try {
            val input = resolver.openInputStream(uri) ?: error("Attachment stream unavailable")
            input.use { source -> destination.outputStream().use { source.copyTo(it) } }
        } catch (failure: Exception) {
            destination.delete()
            destination.parentFile?.delete()
            throw failure
        }
        Attachment(id, name, mimeType)
    }.getOrNull()

    fun uri(attachment: Attachment): Uri? = runCatching {
        val file = file(attachment)
        check(file.isFile)
        FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
    }.getOrNull()

    fun open(attachment: Attachment): Boolean = runCatching {
        val uri = uri(attachment) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, attachment.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess

    fun discardUnreferenced(attachment: Attachment, state: FinanceState) {
        if (entries(state).none { it.id == attachment.id }) remove(attachment)
    }

    fun removeUnreferenced(previous: FinanceState, next: FinanceState, held: Set<String> = emptySet()) {
        val retained = entries(next).mapTo(held.toMutableSet()) { it.id }
        entries(previous).filterNot { it.id in retained }.forEach(::remove)
    }

    private fun remove(attachment: Attachment) {
        runCatching {
            val file = file(attachment)
            file.delete()
            file.parentFile?.delete()
        }
    }

    private fun entries(state: FinanceState): List<Attachment> =
        state.transactions.flatMap { it.attachments } + state.debts.flatMap { it.attachments }

    private fun file(attachment: Attachment): File = File(folder, "${attachment.id}/${attachment.name.safeName()}")

    /** Only the attachment identified by this record can participate in a backup. */
    internal fun budgetFile(attachment: Attachment): File {
        require(previewSession == null && Regex("[a-zA-Z0-9_-]{1,128}").matches(attachment.id))
        require(attachment.name == attachment.name.safeName())
        return file(attachment).also {
            require(it.canonicalFile == File(folder.canonicalFile, "${attachment.id}/${attachment.name}"))
        }
    }

    internal fun backupWorkspace(): File = synchronized(snapshotDirectories) {
        val root = File(context.cacheDir, "budget-snapshots")
        check(root.isDirectory || root.mkdirs())
        // The app has one process. Its first export can release hard links left by a killed upload.
        if (snapshotDirectories.add(root.path)) {
            root.listFiles()?.filter { it.isDirectory && it.name.startsWith("export-") }?.forEach { it.deleteRecursively() }
        }
        java.nio.file.Files.createTempDirectory(root.toPath(), "export-").toFile()
    }

    private fun String.safeName(): String =
        substringAfterLast('/').substringAfterLast('\\').replace("\u0000", "")
            .take(160).takeUnless { it.isBlank() || it == "." || it == ".." } ?: "attachment"

    private companion object {
        val snapshotDirectories = mutableSetOf<String>()
    }
}
