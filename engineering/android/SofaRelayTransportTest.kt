package com.sofa.symbiosis.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SofaRelayTransportTest {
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
