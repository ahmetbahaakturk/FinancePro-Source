package com.finanstakip.app.backup

import com.finanstakip.app.core.BudgetBackup
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal const val CHUNK_BYTES = 1_048_576
internal const val MAX_ARCHIVE = 512L * CHUNK_BYTES
internal val checksumPattern = Regex("[0-9a-f]{64}")
private const val FORMAT = 0x46425032 // FBP2

internal fun ByteArray.hex(): String {
    val alphabet = "0123456789abcdef"
    return buildString(size * 2) {
        for (byte in this@hex) {
            val value = byte.toInt() and 255
            append(alphabet[value ushr 4])
            append(alphabet[value and 15])
        }
    }
}

internal fun checksum(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()

internal class BackupSizeExceeded : IOException()

internal data class ArchiveParts(val manifest: ByteArray, val blobs: Map<String, File>)

internal object BackupArchive {
    // Attachments come first so changing a ledger entry keeps existing attachment chunks reusable.
    fun pack(file: File, snapshot: BudgetBackup) {
        val projected = 44L + snapshot.manifest.size + snapshot.blobs.values.sumOf { 72L + it.length() }
        if (projected > MAX_ARCHIVE) throw BackupSizeExceeded()
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(FORMAT)
            out.writeInt(snapshot.blobs.size)
            snapshot.blobs.toSortedMap().forEach { (digest, source) ->
                require(checksumPattern.matches(digest))
                out.write(digest.toByteArray(Charsets.US_ASCII))
                out.writeLong(source.length())
                source.inputStream().use { it.copyTo(out) }
            }
            out.writeInt(snapshot.manifest.size)
            out.write(snapshot.manifest)
            out.write(MessageDigest.getInstance("SHA-256").digest(snapshot.manifest))
        }
        check(file.length() == projected)
    }

    fun unpack(file: File, directory: File): ArchiveParts = DataInputStream(file.inputStream().buffered()).use { input ->
        require(file.length() in 44L..MAX_ARCHIVE && input.readInt() == FORMAT)
        val count = input.readInt()
        require(count >= 0 && count <= (file.length() - 44) / 72)
        val blobs = mutableMapOf<String, File>()
        var remaining = file.length() - 44
        repeat(count) {
            val name = ByteArray(64).also(input::readFully).toString(Charsets.US_ASCII)
            val size = input.readLong()
            require(checksumPattern.matches(name) && name !in blobs && size in 0L..(remaining - 72))
            val target = File(directory, name)
            val hash = MessageDigest.getInstance("SHA-256")
            target.outputStream().buffered().use { out -> input.copyExact(size, out, hash) }
            require(hash.digest().hex() == name)
            blobs[name] = target
            remaining -= 72 + size
        }
        val manifestSize = input.readInt()
        require(manifestSize > 0 && manifestSize.toLong() == remaining && manifestSize <= MAX_MANIFEST)
        val manifest = ByteArray(manifestSize).also(input::readFully)
        val expected = ByteArray(32).also(input::readFully)
        require(expected.contentEquals(MessageDigest.getInstance("SHA-256").digest(manifest)))
        require(input.read() == -1)
        ArchiveParts(manifest, blobs)
    }

    private const val MAX_MANIFEST = 16 * CHUNK_BYTES
}

internal fun InputStream.copyExact(count: Long, output: OutputStream, hash: MessageDigest) {
    val buffer = ByteArray(32 * 1024)
    var remaining = count
    while (remaining > 0) {
        val size = read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (size <= 0) throw IOException("Incomplete backup")
        output.write(buffer, 0, size)
        hash.update(buffer, 0, size)
        remaining -= size
    }
}
