package com.sofa.symbiosis.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SofaRelayTransportTest {
    private fun envelope(
        privacy: SofaLinkPrivacy = SofaLinkPrivacy.CLOUD_ALLOWED,
        approvalRef: String? = "single-use:test"
    ) = SofaLinkEnvelope(
        protocol = SofaLinkValidator.PROTOCOL,
        messageId = "8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
        conversationId = "d4e7c5c8-9f41-4f3a-9e2a-1a1f3b5c7d90",
        correlationId = null,
        from = SofaRelayTransport.LOCAL_PEER,
        to = SofaRelayTransport.CLOUD_PEER,
        kind = SofaLinkKind.CHAT_REQUEST,
        createdAt = "2026-12-06T12:00:00Z",
        expiresAt = "2026-12-06T12:10:00Z",
        privacy = privacy,
        approvalRef = approvalRef,
        payload = mapOf("text" to "approved sample")
    )

    @Test fun refusesCloudSendWithoutScopedApprovalBeforeOpeningConnection() {
        val result = runCatching {
            SofaRelayTransport().send(
                "https://relay.example.org/v1/messages",
                "temporary-token",
                envelope(approvalRef = null),
                java.time.Instant.parse("2026-12-06T12:01:00Z").toEpochMilli()
            )
        }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("approval") == true)
    }

    @Test fun refusesLocalOnlyContentBeforeOpeningConnection() {
        val result = runCatching {
            SofaRelayTransport().send(
                "https://relay.example.org/v1/messages",
                "temporary-token",
                envelope(privacy = SofaLinkPrivacy.LOCAL_ONLY),
                java.time.Instant.parse("2026-12-06T12:01:00Z").toEpochMilli()
            )
        }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Local-only") == true)
    }


    private fun responseJson(correlationId: String) = """
        {
          "protocol":"SOFA-LINK/1.0",
          "messageId":"8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
          "conversationId":"d4e7c5c8-9f41-4f3a-9e2a-1a1f3b5c7d90",
          "correlationId":"$correlationId",
          "from":"cloud-runtime",
          "to":"android-local",
          "kind":"CHAT_RESPONSE",
          "createdAt":"2026-12-06T12:00:30Z",
          "expiresAt":"2026-12-06T12:10:00Z",
          "privacy":"CLOUD_ALLOWED",
          "approvalRef":null,
          "payload":{"text":"Ответ внешней модели"}
        }
    """.trimIndent()

    @Test fun acceptsOnlyCorrelatedChatResponseFromRelay() {
        val response = SofaRelayTransport.decodeChatResponse(
            responseJson("8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00"),
            "8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
            java.time.Instant.parse("2026-12-06T12:01:00Z").toEpochMilli()
        )
        assertEquals("Ответ внешней модели", response.payload["text"])
        assertEquals(SofaLinkKind.CHAT_RESPONSE, response.kind)
    }

    @Test fun rejectsResponseForAnotherRequest() {
        val result = runCatching {
            SofaRelayTransport.decodeChatResponse(
                responseJson("d4e7c5c8-9f41-4f3a-9e2a-1a1f3b5c7d90"),
                "8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
                java.time.Instant.parse("2026-12-06T12:01:00Z").toEpochMilli()
            )
        }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("correlation") == true)
    }

    @Test fun rejectsResponseFromUnexpectedPeer() {
        val body = responseJson("8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00")
            .replace("\"from\":\"cloud-runtime\"", "\"from\":\"attacker\"")
        val result = runCatching {
            SofaRelayTransport.decodeChatResponse(
                body,
                "8f9f6f34-8c3c-4a1c-ae8b-2b1c1c2e9f00",
                java.time.Instant.parse("2026-12-06T12:01:00Z").toEpochMilli()
            )
        }
        assertTrue(result.isFailure)
    }

    @Test fun acceptsHttpsEndpoint() {
        val uri = SofaRelayTransport.validateEndpoint("https://relay.example.org/v1/messages")
        assertEquals("https", uri.scheme)
        assertEquals("relay.example.org", uri.host)
    }

    @Test fun rejectsPlainHttpEndpoint() {
        val result = runCatching {
            SofaRelayTransport.validateEndpoint("http://relay.example.org/v1/messages")
        }
        assertTrue(result.isFailure)
    }

    @Test fun rejectsEndpointWithEmbeddedCredentials() {
        val result = runCatching {
            SofaRelayTransport.validateEndpoint("https://user:pass@relay.example.org/v1/messages")
        }
        assertTrue(result.isFailure)
    }

    @Test fun rejectsEndpointWithQueryString() {
        val result = runCatching {
            SofaRelayTransport.validateEndpoint("https://relay.example.org/v1/messages?token=secret")
        }
        assertTrue(result.isFailure)
    }

    @Test fun rejectsEndpointWithFragment() {
        val result = runCatching {
            SofaRelayTransport.validateEndpoint("https://relay.example.org/v1/messages#fragment")
        }
        assertTrue(result.isFailure)
    }

    @Test fun generatesDistinctSingleUseApprovalReferences() {
        val first = SofaRelayTransport.newApprovalReference()
        val second = SofaRelayTransport.newApprovalReference()
        assertTrue(first.startsWith("single-use:"))
        assertTrue(second.startsWith("single-use:"))
        assertTrue(first != second)
    }
}
