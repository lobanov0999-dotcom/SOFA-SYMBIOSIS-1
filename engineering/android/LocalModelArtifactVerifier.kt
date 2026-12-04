package com.sofa.symbiosis.runtime

import java.security.MessageDigest

sealed class ModelArtifactVerification {
    object Valid : ModelArtifactVerification()
    data class Invalid(val reason: String) : ModelArtifactVerification()
}

/**
 * Streaming SHA-256 verifier. It reads the model in bounded chunks and never
 * loads the complete model file into memory.
 */
object LocalModelArtifactVerifier {
    private const val BUFFER_SIZE = 64 * 1024

    fun verify(artifact: LocalModelArtifact): ModelArtifactVerification {
        val file = artifact.file
        if (!file.exists()) return ModelArtifactVerification.Invalid("Model file does not exist")
        if (!file.isFile) return ModelArtifactVerification.Invalid("Model path is not a regular file")
        if (!file.canRead()) return ModelArtifactVerification.Invalid("Model file is not readable")
        if (file.length() <= 0L) return ModelArtifactVerification.Invalid("Model file is empty")

        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered(BUFFER_SIZE).use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual.equals(artifact.expectedSha256, ignoreCase = true)) {
                ModelArtifactVerification.Valid
            } else {
                ModelArtifactVerification.Invalid("SHA-256 checksum mismatch")
            }
        } catch (_: Exception) {
            ModelArtifactVerification.Invalid("Unable to read or verify model file")
        }
    }
}
