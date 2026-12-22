package com.finanstakip.app.backup

import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.rehearsal.Installation
import com.finanstakip.app.rehearsal.ServiceFailure
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray
import org.json.JSONObject

internal data class BackupHead(
    val revision: Long, val bytes: Long = 0, val sha256: String = "",
    val chunks: List<String> = emptyList(), val savedAt: Long = 0,
) {
    fun body(base: Long): ByteArray = JSONObject().put("base_revision", base).put("bytes", bytes)
        .put("sha256", sha256).put("chunks", JSONArray(chunks)).toString().toByteArray()

    companion object {
        fun parse(data: ByteArray): BackupHead {
            val j = JSONObject(data.toString(Charsets.UTF_8))
            val revision = j.getLong("revision")
            if (revision == 0L) return BackupHead(0)
            val size = j.getLong("bytes")
            val digest = j.getString("sha256")
            val savedAt = j.getLong("saved_at_ms")
            val list = j.getJSONArray("chunks")
            require(revision > 0 && size in 1..MAX_ARCHIVE && checksumPattern.matches(digest) && savedAt > 0)
            require(list.length().toLong() == (size + CHUNK_BYTES - 1) / CHUNK_BYTES)
            return BackupHead(revision, size, digest, List(list.length()) {
                list.getString(it).also { hash -> require(checksumPattern.matches(hash)) }
            }, savedAt)
        }
    }
}

/** Calls are made from the backup worker's IO context. Only the owner's HTTPS service receives backup bytes. */
internal class BackupApi(
    base: String,
    private val bearer: suspend () -> String,
    private val installation: Installation,
    private val connect: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection },
) {
    private val root = URI(requireNotNull(PersonalServices.httpsBase(base)) + "/")

    suspend fun head() = BackupHead.parse(request("GET", "backup/head"))
    suspend fun register() { request("PUT", "installation", byteArrayOf()) }
    suspend fun recover(revision: Long): String {
        val data = request("PUT", "backup/recover", JSONObject().put("revision", revision).toString().toByteArray())
        val id = JSONObject(data.toString(Charsets.UTF_8)).getString("installation_id")
        require(java.util.UUID.fromString(id).toString() == id)
        return id
    }
    suspend fun commit(head: BackupHead, base: Long) = BackupHead.parse(request("PUT", "backup/head", head.body(base)))
    suspend fun read(hash: String): ByteArray = request("GET", blobPath(hash), limit = CHUNK_BYTES)
    suspend fun present(hash: String): Boolean = try {
        request("HEAD", blobPath(hash))
        true
    } catch (failure: ServiceFailure) {
        if (failure.status != 404) throw failure
        false
    }
    suspend fun put(hash: String, bytes: ByteArray) {
        request("PUT", blobPath(hash), bytes, binary = true)
    }
    private fun blobPath(hash: String): String {
        require(checksumPattern.matches(hash))
        return "backup/blobs/" + hash
    }

    private suspend fun request(method: String, path: String, body: ByteArray? = null, binary: Boolean = false,
                                limit: Int = 128 * 1024): ByteArray {
        val token = bearer()
        val connection = connect(root.resolve(path).toURL())
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 125_000
            connection.setRequestProperty("Authorization", "Bearer " + token)
            connection.setRequestProperty("X-Installation-ID", installation.id)
            connection.setRequestProperty("X-Installation-Secret", installation.secret)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", if (binary) "application/octet-stream" else "application/json")
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw ServiceFailure(status)
            if (status == 204 || method == "HEAD") return byteArrayOf()
            return connection.inputStream.use { input ->
                val result = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    if (result.size() + n > limit) throw IOException("Invalid backup response size")
                    result.write(buf, 0, n)
                }
                result.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
}
