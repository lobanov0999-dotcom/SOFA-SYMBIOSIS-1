package com.sofa.symbiosis.gateway

import java.time.OffsetDateTime
import java.util.UUID

enum class SofaLinkPrivacy { LOCAL_ONLY, CLOUD_ALLOWED }

enum class SofaLinkKind {
    HELLO, HELLO_ACK, HEARTBEAT,
    TASK_PROPOSED, TASK_ACCEPTED, TASK_REJECTED, TASK_PROGRESS, TASK_RESULT,
    CHAT_REQUEST, CHAT_RESPONSE,
    APPROVAL_REQUIRED, APPROVAL_GRANTED, APPROVAL_DENIED,
    SYNC_OFFER, SYNC_ACK, ERROR
}

data class SofaLinkEnvelope(
    val protocol: String,
    val messageId: String,
    val conversationId: String,
    val correlationId: String?,
    val from: String,
    val to: String,
    val kind: SofaLinkKind,
    val createdAt: String,
    val expiresAt: String?,
    val privacy: SofaLinkPrivacy,
    val approvalRef: String?,
    val payload: Map<String, String> = emptyMap()
)

sealed class SofaLinkValidationResult {
    object Valid : SofaLinkValidationResult()
    data class Rejected(val code: String) : SofaLinkValidationResult()
}

/**
 * Pure protocol validation. It performs no I/O, networking, persistence,
 * model invocation, or CORE mutation.
 */
object SofaLinkValidator {
    const val PROTOCOL = "SOFA-LINK/1.0"
    const val MAX_PAYLOAD_FIELDS = 128
    const val MAX_PAYLOAD_CHARACTERS = 64_000

    private val controlKinds = setOf(
        SofaLinkKind.HELLO,
        SofaLinkKind.HELLO_ACK,
        SofaLinkKind.HEARTBEAT
    )

    fun validate(
        message: SofaLinkEnvelope,
        nowEpochMillis: Long
    ): SofaLinkValidationResult {
        if (message.protocol != PROTOCOL) return reject("UNSUPPORTED_PROTOCOL")
        if (!isUuid(message.messageId)) return reject("INVALID_MESSAGE_ID")
        if (!isUuid(message.conversationId)) return reject("INVALID_CONVERSATION_ID")
        if (message.correlationId != null && !isUuid(message.correlationId)) {
            return reject("INVALID_CORRELATION_ID")
        }
        if (message.from.isBlank() || message.to.isBlank() || message.from == message.to) {
            return reject("INVALID_ROUTE")
        }

        val created = parseTimestamp(message.createdAt) ?: return reject("INVALID_CREATED_AT")
        val expiry = message.expiresAt?.let {
            parseTimestamp(it) ?: return reject("INVALID_EXPIRES_AT")
        }
        if (expiry != null && expiry <= created) return reject("INVALID_EXPIRY_RANGE")
        if (expiry != null && expiry <= nowEpochMillis) return reject("MESSAGE_EXPIRED")

        if (message.payload.size > MAX_PAYLOAD_FIELDS) return reject("TOO_MANY_PAYLOAD_FIELDS")
        val payloadCharacters = message.payload.entries.sumOf { it.key.length + it.value.length }
        if (payloadCharacters > MAX_PAYLOAD_CHARACTERS) return reject("PAYLOAD_TOO_LARGE")

        val localToCloud = message.from == "android-local" && message.to == "cloud-runtime"
        if (localToCloud && message.kind !in controlKinds) {
            if (message.privacy == SofaLinkPrivacy.LOCAL_ONLY) {
                return reject("LOCAL_ONLY_TRANSFER_FORBIDDEN")
            }
            if (message.approvalRef.isNullOrBlank()) {
                return reject("SCOPED_APPROVAL_REQUIRED")
            }
        }

        if (message.approvalRef != null && message.approvalRef.isBlank()) {
            return reject("INVALID_APPROVAL_REF")
        }
        return SofaLinkValidationResult.Valid
    }

    private fun isUuid(value: String): Boolean {
        if (!UUID_PATTERN.matches(value)) return false
        return runCatching { UUID.fromString(value) }.isSuccess
    }

    private fun parseTimestamp(value: String): Long? =
        runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()

    private fun reject(code: String) = SofaLinkValidationResult.Rejected(code)

    private val UUID_PATTERN = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$"
    )
}
