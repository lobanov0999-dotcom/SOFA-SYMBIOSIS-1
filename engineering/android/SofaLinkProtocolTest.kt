package com.sofa.symbiosis.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SofaLinkProtocolTest {
    private val now = 1_796_554_800_000L

    private fun message(
        from: String = "cloud-runtime",
        to: String = "android-local",
        kind: SofaLinkKind = SofaLinkKind.TASK_PROPOSED,
        privacy: SofaLinkPrivacy = SofaLinkPrivacy.LOCAL_ONLY,
        approvalRef: String? = null,
        expiresAt: String? = "2026-12-07T00:00:00Z",
        payload: Map<String, String> = mapOf("task" to "read-only analysis")
    ) = SofaLinkEnvelope(
        protocol = SofaLinkValidator.PROTOCOL,
        messageId = "8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
        conversationId = "d4e7c5c8-9f41-4f3a-9e2a-1a1f3b5c7d90",
        correlationId = null,
        from = from,
        to = to,
        kind = kind,
        createdAt = "2026-12-06T12:00:00Z",
        expiresAt = expiresAt,
        privacy = privacy,
        approvalRef = approvalRef,
        payload = payload
    )

    @Test fun acceptsValidCloudToLocalTask() {
        assertEquals(SofaLinkValidationResult.Valid, SofaLinkValidator.validate(message(), now))
    }

    @Test fun rejectsUnknownProtocol() {
        val result = SofaLinkValidator.validate(message().copy(protocol = "SOFA-LINK/9"), now)
        assertEquals("UNSUPPORTED_PROTOCOL", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsInvalidMessageId() {
        val result = SofaLinkValidator.validate(message().copy(messageId = "not-a-uuid"), now)
        assertEquals("INVALID_MESSAGE_ID", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsInvalidConversationId() {
        val result = SofaLinkValidator.validate(message().copy(conversationId = "bad"), now)
        assertEquals("INVALID_CONVERSATION_ID", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsInvalidCorrelationId() {
        val result = SofaLinkValidator.validate(message().copy(correlationId = "bad"), now)
        assertEquals("INVALID_CORRELATION_ID", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsEmptyRoute() {
        val result = SofaLinkValidator.validate(message().copy(from = " "), now)
        assertEquals("INVALID_ROUTE", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsSameSenderAndRecipient() {
        val result = SofaLinkValidator.validate(message().copy(to = "cloud-runtime"), now)
        assertEquals("INVALID_ROUTE", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsInvalidCreatedAt() {
        val result = SofaLinkValidator.validate(message().copy(createdAt = "yesterday"), now)
        assertEquals("INVALID_CREATED_AT", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsInvalidExpiresAt() {
        val result = SofaLinkValidator.validate(message().copy(expiresAt = "tomorrow"), now)
        assertEquals("INVALID_EXPIRES_AT", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsExpiryBeforeCreation() {
        val result = SofaLinkValidator.validate(
            message().copy(expiresAt = "2026-12-06T11:00:00Z"), now
        )
        assertEquals("INVALID_EXPIRY_RANGE", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsExpiredMessage() {
        val result = SofaLinkValidator.validate(
            message().copy(
                createdAt = "2026-12-06T10:00:00Z",
                expiresAt = "2026-12-06T11:00:00Z"
            ),
            1_796_554_800_000L
        )
        assertEquals("MESSAGE_EXPIRED", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsLocalOnlyUpload() {
        val result = SofaLinkValidator.validate(
            message(
                from = "android-local",
                to = "cloud-runtime",
                privacy = SofaLinkPrivacy.LOCAL_ONLY
            ), now
        )
        assertEquals("LOCAL_ONLY_TRANSFER_FORBIDDEN", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun requiresApprovalForCloudTransfer() {
        val result = SofaLinkValidator.validate(
            message(
                from = "android-local",
                to = "cloud-runtime",
                privacy = SofaLinkPrivacy.CLOUD_ALLOWED
            ), now
        )
        assertEquals("SCOPED_APPROVAL_REQUIRED", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun acceptsCloudTransferWithScopedApprovalReference() {
        val result = SofaLinkValidator.validate(
            message(
                from = "android-local",
                to = "cloud-runtime",
                privacy = SofaLinkPrivacy.CLOUD_ALLOWED,
                approvalRef = "approval:single-use:123"
            ), now
        )
        assertEquals(SofaLinkValidationResult.Valid, result)
    }

    @Test fun allowsControlHeartbeatWithoutPayloadApproval() {
        val result = SofaLinkValidator.validate(
            message(
                from = "android-local",
                to = "cloud-runtime",
                kind = SofaLinkKind.HEARTBEAT,
                privacy = SofaLinkPrivacy.LOCAL_ONLY
            ), now
        )
        assertEquals(SofaLinkValidationResult.Valid, result)
    }

    @Test fun rejectsTooManyPayloadFields() {
        val oversized = (1..SofaLinkValidator.MAX_PAYLOAD_FIELDS + 1).associate {
            "key$it" to "value"
        }
        val result = SofaLinkValidator.validate(message(payload = oversized), now)
        assertEquals("TOO_MANY_PAYLOAD_FIELDS", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun rejectsOversizedPayload() {
        val result = SofaLinkValidator.validate(
            message(payload = mapOf("body" to "x".repeat(SofaLinkValidator.MAX_PAYLOAD_CHARACTERS + 1))),
            now
        )
        assertEquals("PAYLOAD_TOO_LARGE", (result as SofaLinkValidationResult.Rejected).code)
    }

    @Test fun localToLocalMessagesDoNotNeedCloudApproval() {
        val result = SofaLinkValidator.validate(
            message(from = "android-local", to = "local-model"), now
        )
        assertEquals(SofaLinkValidationResult.Valid, result)
    }

    @Test fun cloudToLocalMessageCanCarryCorrelationId() {
        val result = SofaLinkValidator.validate(
            message().copy(correlationId = "8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00"), now
        )
        assertEquals(SofaLinkValidationResult.Valid, result)
    }

    @Test fun rejectsExpiryWithoutTimezone() {
        val result = SofaLinkValidator.validate(
            message().copy(expiresAt = "2026-12-07T00:00:00"), now
        )
        assertEquals("INVALID_EXPIRES_AT", (result as SofaLinkValidationResult.Rejected).code)
    }
}
