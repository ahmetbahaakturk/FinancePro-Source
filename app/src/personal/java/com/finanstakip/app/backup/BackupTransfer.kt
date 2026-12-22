package com.finanstakip.app.backup

import java.io.DataInputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class BackupTransfer(private val api: BackupApi) {
    suspend fun upload(file: File, previous: BackupHead, beforeCommit: (BackupHead) -> Unit = {}): BackupHead {
        val contents = MessageDigest.getInstance("SHA-256")
        val known = previous.chunks.toMutableSet()
        val chunks = mutableListOf<String>()
        DataInputStream(file.inputStream().buffered()).use { input ->
            var remaining = file.length()
            while (remaining > 0) {
                currentCoroutineContext().ensureActive()
                val bytes = ByteArray(minOf(remaining, CHUNK_BYTES.toLong()).toInt()).also(input::readFully)
                contents.update(bytes)
                val hash = checksum(bytes)
                if (known.add(hash) && !api.present(hash)) api.put(hash, bytes)
                chunks += hash
                remaining -= bytes.size
            }
        }
        val candidate = BackupHead(previous.revision, file.length(), contents.digest().hex(), chunks)
        beforeCommit(candidate)
        val confirmed = api.commit(candidate, previous.revision)
        require(confirmed.sha256 == candidate.sha256 && confirmed.chunks == candidate.chunks && confirmed.bytes == candidate.bytes)
        return confirmed
    }

    suspend fun download(head: BackupHead, file: File) {
        val total = MessageDigest.getInstance("SHA-256")
        RandomAccessFile(file, "rw").use { out ->
            var remaining = head.bytes
            for (hash in head.chunks) {
                currentCoroutineContext().ensureActive()
                val count = minOf(CHUNK_BYTES.toLong(), remaining).toInt()
                val start = out.filePointer
                if (out.length() - start >= count) {
                    val cached = ByteArray(count).also(out::readFully)
                    if (checksum(cached) == hash) {
                        total.update(cached)
                        remaining -= count
                        continue
                    }
                    out.seek(start)
                }
                val bytes = api.read(hash)
                require(bytes.size == count && checksum(bytes) == hash)
                total.update(bytes)
                out.write(bytes)
                remaining -= bytes.size
            }
            require(remaining == 0L)
            out.setLength(head.bytes)
        }
        require(total.digest().hex() == head.sha256)
    }
}
