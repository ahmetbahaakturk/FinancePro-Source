package com.finanstakip.app.rehearsal

import java.io.IOException
import java.util.UUID

internal const val COFFEE_FIXTURE = "coffee-pair-v1"
internal const val SAMPLE_AMOUNT = 15_000L
internal val sampleEvidence = setOf("coffee-sms", "coffee-push")

internal class ProtocolError : IOException("Unexpected sample payment response")

internal sealed interface ModelEvaluation {
    data object Waiting : ModelEvaluation
    data class Completed(val passed: Long, val total: Long) : ModelEvaluation
}

internal class Installation(val id: String, val secret: String)

internal data class SampleBatch(val id: String, val version: Long, val existingId: String?)

internal data class SampleDecision(
    val id: String,
    val version: Long,
    val action: String,
    val target: String?,
    val amountMinor: Long,
    val currency: String,
    val party: String,
    val evidence: Set<String>,
)

internal data class SampleReceipt(val decisionId: String, val status: String, val version: Long, val existingId: String?)

internal data class SampleEntry(
    val id: String,
    val party: String,
    val amountMinor: Long,
    val currency: String,
    val manual: Boolean,
)

internal data class SampleLedgerState(
    val entry: SampleEntry?,
    val evidenceCount: Int,
    val acknowledged: Boolean,
    val started: Boolean,
)

internal fun String.isCanonicalUuid(): Boolean =
    runCatching { UUID.fromString(this).toString() == this }.getOrDefault(false)
