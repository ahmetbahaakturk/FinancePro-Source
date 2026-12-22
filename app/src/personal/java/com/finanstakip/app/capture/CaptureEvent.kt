package com.finanstakip.app.capture

import org.json.JSONObject
import java.time.Instant

/** The producer assigns the same identity and timestamps when retrying the same delivery. */
internal data class CaptureEvent(
    val id: String,
    val revision: Int,
    val channel: String,
    val source: String,
    val receivedAtMillis: Long,
    val text: String,
) {
    init {
        require(id.isNotBlank() && id.toByteArray().size <= 256)
        require(revision >= 1 && channel in setOf("sms", "bank_push"))
        require(source.isNotBlank() && source.toByteArray().size <= 256)
        require(receivedAtMillis >= 0 && text.isNotEmpty())
    }

    val isMessage: Boolean get() = text.startsWith("{\"message\":")

    // Event bodies can include private account details and verification codes.
    override fun toString(): String = "CaptureEvent(revision=$revision, channel=$channel)"

    internal fun encode(): String = JSONObject()
        .put("id", id)
        .put("revision", revision)
        .put("channel", channel)
        .put("source", source)
        .put("received_at", Instant.ofEpochMilli(receivedAtMillis).toString())
        .put("text", text)
        .toString()

    internal companion object {
        fun decode(encoded: String): CaptureEvent = JSONObject(encoded).run {
            CaptureEvent(
                getString("id"), getInt("revision"), getString("channel"),
                getString("source"), Instant.parse(getString("received_at")).toEpochMilli(), getString("text"),
            )
        }
    }
}

internal data class CaptureBatch(val id: String, val events: List<CaptureEvent>)

internal enum class EnqueueResult { ADDED, REPLAY, CONFLICT, TOO_LARGE }
