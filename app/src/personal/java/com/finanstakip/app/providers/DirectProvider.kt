package com.finanstakip.app.providers

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONArray
import org.json.JSONObject

internal class ServiceFailure(val status: Int) : IOException()

private fun post(account: Account, body: JSONObject): JSONObject {
    val provider = account.connection.provider
    val endpoint = when (provider) {
        "openai" -> "https://api.openai.com/v1/responses"
        "anthropic" -> "https://api.anthropic.com/v1/messages"
        "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
        else -> throw ServiceFailure(400)
    }
    val http = URL(endpoint).openConnection() as HttpsURLConnection
    try {
        http.instanceFollowRedirects = false
        http.useCaches = false
        http.connectTimeout = 15_000
        http.readTimeout = 75_000
        http.requestMethod = "POST"
        http.doOutput = true
        http.setRequestProperty("Content-Type", "application/json")
        if (provider == "anthropic") {
            http.setRequestProperty("x-api-key", account.key)
            http.setRequestProperty("anthropic-version", "2023-06-01")
        } else http.setRequestProperty("Authorization", "Bearer " + account.key)
        val bytes = body.toString().toByteArray()
        http.setFixedLengthStreamingMode(bytes.size)
        http.outputStream.use { it.write(bytes) }
        if (http.responseCode != 200) throw ServiceFailure(http.responseCode)
        return http.inputStream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val size = input.read(buffer)
                if (size < 0) break
                if (size == 0 || output.size() + size > 512 * 1024) throw ServiceFailure(422)
                output.write(buffer, 0, size)
            }
            JSONObject(output.toString("UTF-8"))
        }
    } finally {
        http.disconnect()
    }
}

internal class DirectProvider(
    private val context: Context,
    private val send: (Account, JSONObject) -> JSONObject = ::post,
) {
    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    fun test(account: Account) {
        val event = JSONObject().put("message", "Fictional purchase at Ada Coffee completed for 12.34 USD.")
            .put("channel", "sms").put("received_at_ms", 1760000000000L)
        val input = JSONObject().put("events", JSONArray().put(event)).put("rules", JSONArray()).put("prior", JSONArray())
        val groups = classify(account, input)
        val group = groups.getJSONObject(0)
        if (groups.length() != 1 || group.getString("kind") != "expense" || group.getLong("amount_minor") != 1234L ||
            group.getString("currency") != "USD" || group.getJSONArray("events").toString() != "[1]") {
            throw ServiceFailure(422)
        }
    }

    fun classify(account: Account, input: JSONObject): JSONArray {
        val connection = account.connection
        require(catalog.any { it.choice.id == connection.provider && it.models.any { m -> m.id == connection.model } })
        val prompt = asset("payment_prompt.txt")
        val categories = JSONObject(asset("message_categories.json"))
        val data = modelInput(input, categories).toString()
        val schema = JSONObject(asset("message_schema.json"))
        val strict = JSONObject().put("name", "payment_notices_v2").put("strict", true).put("schema", schema)
        val user = JSONObject().put("role", "user").put("content", data)
        val request = JSONObject().put("model", connection.model)
        when (connection.provider) {
            "openai" -> request.put("instructions", prompt).put("input", data).put("store", false)
                .put("max_output_tokens", 6144).put("text", JSONObject().put("format", strict.put("type", "json_schema")))
            "anthropic" -> request.put("system", prompt).put("messages", JSONArray().put(user)).put("max_tokens", 6144)
                .put("output_config", JSONObject().put("format", JSONObject().put("type", "json_schema").put("schema", schema)))
            "openrouter" -> request.put("messages", JSONArray().put(JSONObject().put("role", "system").put("content", prompt)).put(user))
                .put("max_tokens", 6144).put("provider", JSONObject().put("data_collection", "deny").put("require_parameters", true))
                .put("response_format", JSONObject().put("type", "json_schema").put("json_schema", strict))
        }
        return try {
            val response = send(account, request)
            val groups = JSONObject(response.textFor(connection.provider)).getJSONArray("groups")
            validateGroups(input, groups, categories)
            groups
        } catch (e: IOException) {
            throw e
        } catch (_: Exception) {
            throw ServiceFailure(422)
        }
    }
}

private fun JSONObject.textFor(provider: String): String = when (provider) {
    "openai" -> {
        require(getString("status") == "completed")
        val messages = getJSONArray("output")
        val message = (0 until messages.length()).map { messages.getJSONObject(it) }.single { it.getString("type") == "message" }
        message.getJSONArray("content").singleBlock("output_text")
    }
    "anthropic" -> {
        require(getString("stop_reason") == "end_turn")
        getJSONArray("content").singleBlock("text")
    }
    else -> {
        val choice = getJSONArray("choices").getJSONObject(0)
        require(choice.getString("finish_reason") == "stop")
        choice.getJSONObject("message").getString("content")
    }
}

private fun JSONArray.singleBlock(type: String): String =
    (0 until length()).map { getJSONObject(it) }.single { it.getString("type") == type }.getString("text")
