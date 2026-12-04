package com.sofa.symbiosis.runtime

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeContractTest {
    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun validModelArtifactPassesStreamingChecksumVerification() {
        val bytes = "SOFA test model payload".toByteArray()
        val file = File.createTempFile("sofa-model", ".bin")
        try {
            file.writeBytes(bytes)
            val artifact = LocalModelArtifact(file, "test-model", "1", sha256(bytes), "test-license", 2048)
            assertEquals(ModelArtifactVerification.Valid, LocalModelArtifactVerifier.verify(artifact))
        } finally {
            file.delete()
        }
    }

    @Test fun alteredModelArtifactFailsChecksumVerification() {
        val file = File.createTempFile("sofa-model", ".bin")
        try {
            file.writeText("changed payload")
            val artifact = LocalModelArtifact(
                file, "test-model", "1", "0".repeat(64), "test-license", 2048
            )
            assertEquals(
                ModelArtifactVerification.Invalid("SHA-256 checksum mismatch"),
                LocalModelArtifactVerifier.verify(artifact)
            )
        } finally {
            file.delete()
        }
    }

    @Test fun emptyModelArtifactIsRejected() {
        val file = File.createTempFile("sofa-model", ".bin")
        try {
            val artifact = LocalModelArtifact(
                file, "test-model", "1", sha256(ByteArray(0)), "test-license", 2048
            )
            assertEquals(
                ModelArtifactVerification.Invalid("Model file is empty"),
                LocalModelArtifactVerifier.verify(artifact)
            )
        } finally {
            file.delete()
        }
    }

    @Test fun cloudConsentMustMatchExactProviderAndModel() {
        val config = CloudProviderConfig("provider-a", "https://api.example.test/v1", "model-a")
        val consent = CloudConsent("provider-a", "model-a", setOf(CloudDataScope.CURRENT_PROMPT))
        val request = CloudGenerationRequest("hello", setOf(CloudDataScope.CURRENT_PROMPT))
        assertTrue(CloudConsentValidator.isAuthorized(config, consent, request))
        assertFalse(CloudConsentValidator.isAuthorized(
            config.copy(providerId = "provider-b"), consent, request
        ))
        assertFalse(CloudConsentValidator.isAuthorized(
            config.copy(modelId = "model-b"), consent, request
        ))
    }

    @Test fun cloudConsentCannotExpandApprovedDataScopes() {
        val config = CloudProviderConfig("provider-a", "https://api.example.test/v1", "model-a")
        val consent = CloudConsent("provider-a", "model-a", setOf(CloudDataScope.CURRENT_PROMPT))
        val request = CloudGenerationRequest(
            "hello",
            setOf(CloudDataScope.CURRENT_PROMPT, CloudDataScope.SELECTED_MEMORY)
        )
        assertFalse(CloudConsentValidator.isAuthorized(config, consent, request))
    }

    @Test fun cloudEndpointMustUseHttpsAndMustNotEmbedCredentials() {
        assertEquals(
            "Cloud endpoint must be an absolute HTTPS URL",
            runCatching {
                CloudProviderConfig("p", "http://api.example.test", "m")
            }.exceptionOrNull()?.message
        )
        assertEquals(
            "Credentials must not be embedded in endpoint URLs",
            runCatching {
                CloudProviderConfig("p", "https://user:secret@api.example.test", "m")
            }.exceptionOrNull()?.message
        )
    }
}
