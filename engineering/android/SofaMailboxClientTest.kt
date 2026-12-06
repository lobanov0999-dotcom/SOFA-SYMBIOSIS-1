package com.sofa.symbiosis.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SofaMailboxClientTest {
    @Test fun acceptsHttpsWorkerRoot() {
        assertEquals("https://sofa-mailbox.example.workers.dev",
            SofaMailboxClient.validateBaseUrl("https://sofa-mailbox.example.workers.dev/"))
    }

    @Test fun rejectsCleartextHttp() {
        assertThrows(IllegalArgumentException::class.java) {
            SofaMailboxClient.validateBaseUrl("http://sofa-mailbox.example.workers.dev")
        }
    }

    @Test fun rejectsEmbeddedCredentialsAndQuery() {
        assertThrows(IllegalArgumentException::class.java) {
            SofaMailboxClient.validateBaseUrl("https://user:pass@sofa.example.workers.dev")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SofaMailboxClient.validateBaseUrl("https://sofa.example.workers.dev?token=secret")
        }
    }

    @Test fun rejectsPathBecauseWorkerBaseUrlIsExpected() {
        assertThrows(IllegalArgumentException::class.java) {
            SofaMailboxClient.validateBaseUrl("https://sofa.example.workers.dev/api")
        }
    }
}
