package com.finanstakip.app.rehearsal

import com.finanstakip.app.auth.PersonalServices
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class SampleServiceState { QUEUED, RUNNING, READY, ACKNOWLEDGED }

internal data class SampleReply(val state: SampleServiceState, val decision: SampleDecision?)

internal class ServiceFailure(val status: Int) : IOException("Sample service request failed")

internal class SampleApi(
    baseUrl: String,
    private val token: () -> String,
    private val installation: Installation,
    private val openConnection: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection },
) {
    private val base = requireNotNull(PersonalServices.httpsBase(baseUrl))

    suspend fun register() {
        request("/installation", "PUT")
    }

    suspend fun classify(id: String, input: JSONObject): org.json.JSONArray {
        if (!id.isCanonicalUuid()) throw ProtocolError()
        val response = request("/live/batches/$id", "PUT", input, readTimeout = 65_000)
        if (response.getString("batch_id") != id) throw ProtocolError()
        return response.getJSONArray("groups")
    }

    suspend fun classifyMessages(id: String, input: JSONObject): org.json.JSONArray {
        if (!id.isCanonicalUuid()) throw ProtocolError()
        val response = request("/live/messages/$id", "PUT", input, readTimeout = 65_000)
        if (response.getString("batch_id") != id) throw ProtocolError()
        return response.getJSONArray("groups")
    }

    suspend fun stageMessages(id: String, input: JSONObject) {
        if (!id.isCanonicalUuid()) throw ProtocolError()
        if (request("/live/inbox/$id", "PUT", input).getString("batch_id") != id) throw ProtocolError()
    }

    suspend fun nextMessageResult(after: Long): JSONObject = request("/live/results/$after", "GET")

    suspend fun providerOptions(): JSONObject = request("/model-connection", "GET")

    suspend fun activateProvider(provider: String, model: String, key: String, revision: Long): JSONObject =
        request("/model-connection", "PUT", JSONObject().put("provider", provider).put("model", model)
            .put("key", key).put("revision", revision), readTimeout = 55_000)

    suspend fun evaluation(): ModelEvaluation {
        val json = request("/model-evaluation", "GET")
        if (json.getString("model") != "gpt-6-luna") throw ProtocolError()
        val passed = json.exactInteger("passed")
        val total = json.exactInteger("total")
        if (total !in 0L..10_000L || passed !in 0L..total) throw ProtocolError()
        return when (json.getString("state")) {
            "not_evaluated" -> if (passed == 0L) ModelEvaluation.Waiting else throw ProtocolError()
            "passed" -> if (total > 0 && passed == total) ModelEvaluation.Completed(passed, total) else throw ProtocolError()
            "failed" -> if (passed < total) ModelEvaluation.Completed(passed, total) else throw ProtocolError()
            else -> throw ProtocolError()
        }
    }

    suspend fun submit(batch: SampleBatch): SampleReply {
        val body = JSONObject().put("fixture", COFFEE_FIXTURE).put("context_version", batch.version)
        batch.existingId?.let { body.put("existing_record_id", it) }
        return readReply(request("/batches/${batch.id}", "PUT", body), batch.id)
    }

    suspend fun poll(id: String): SampleReply = readReply(request("/batches/$id", "GET"), id)

    suspend fun report(batchId: String, receipt: SampleReceipt): SampleReply {
        val body = JSONObject().put("status", receipt.status).put("context_version", receipt.version)
        receipt.existingId?.let { body.put("existing_record_id", it) }
        val json = request("/batches/$batchId/receipts/${receipt.decisionId}", "PUT", body)
        return readReply(json, batchId)
    }

    private suspend fun request(path: String, method: String, body: JSONObject? = null, readTimeout: Int = 12_000): JSONObject {
        val bearer = token()
        return withContext(Dispatchers.IO) {
            val connection = openConnection(URI(base + path).toURL())
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.requestMethod = method
                connection.connectTimeout = 8_000
                connection.readTimeout = readTimeout
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Authorization", "Bearer $bearer")
                connection.setRequestProperty("X-Installation-ID", installation.id)
                connection.setRequestProperty("X-Installation-Secret", installation.secret)
                if (body != null) {
                    val encoded = body.toString().toByteArray(Charsets.UTF_8)
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.setFixedLengthStreamingMode(encoded.size)
                    connection.outputStream.use { it.write(encoded) }
                }
                val code = connection.responseCode
                if (code !in 200..299) throw ServiceFailure(code)
                if (code == 204) JSONObject() else connection.readResponse()
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun HttpsURLConnection.readResponse(): JSONObject = inputStream.use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(2048)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > 32 * 1024) throw ProtocolError()
            output.write(buffer, 0, count)
        }
        JSONObject(output.toString(Charsets.UTF_8.name()))
    }

    private fun readReply(json: JSONObject, id: String): SampleReply {
        if (json.getString("batch_id") != id) throw ProtocolError()
        val state = when (json.getString("state")) {
            "queued" -> SampleServiceState.QUEUED
            "running" -> SampleServiceState.RUNNING
            "ready" -> SampleServiceState.READY
            "acknowledged" -> SampleServiceState.ACKNOWLEDGED
            else -> throw ProtocolError()
        }
        val decision = json.optJSONObject("decision")?.let(::readDecision)
        if (state == SampleServiceState.READY && decision == null) throw ProtocolError()
        return SampleReply(state, decision)
    }

    private fun readDecision(json: JSONObject): SampleDecision {
        val id = json.getString("id")
        val target = if (json.isNull("target_record_id")) null else json.getString("target_record_id")
        val action = json.getString("action")
        if (!id.isCanonicalUuid() || !(action == "create" && target == null ||
                    action == "attach" && target?.isCanonicalUuid() == true)) throw ProtocolError()
        val evidence = json.getJSONArray("evidence_ids")
        val sources = (0 until evidence.length()).map { evidence.getString(it) }.toSet()
        val version = json.exactInteger("context_version")
        if (version < 0 || json.exactInteger("amount_minor") != SAMPLE_AMOUNT ||
            json.getString("currency") != "TRY" || json.getString("kind") != "EXPENSE" ||
            json.getString("party") != "Ada Kahve" || json.getString("category_id") != "category_coffee" ||
            evidence.length() != 2 || sources != sampleEvidence
        ) throw ProtocolError()
        return SampleDecision(id, version, action, target, SAMPLE_AMOUNT, "TRY", "Ada Kahve", sources)
    }

    private fun JSONObject.exactInteger(key: String): Long = when (val value = get(key)) {
        is Int -> value.toLong()
        is Long -> value
        else -> throw ProtocolError()
    }
}
