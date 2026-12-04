package com.sofa.symbiosis.runtime

import java.io.File

/**
 * Provider-neutral contract for an on-device language model.
 *
 * This is an adapter boundary only: it does not download models, access the
 * network, execute tools, or change CORE/journal state. Implementations must
 * verify the artifact checksum before loading and must keep inference local.
 *
 * Call load/generate/unload from a worker thread, never the Android UI thread.
 */
data class LocalModelArtifact(
    val file: File,
    val modelId: String,
    val version: String,
    /** Expected lowercase SHA-256 hex digest supplied by the owner/import manifest. */
    val expectedSha256: String,
    val licenseId: String,
    val contextLength: Int
) {
    init {
        require(modelId.isNotBlank()) { "modelId is required" }
        require(version.isNotBlank()) { "version is required" }
        require(expectedSha256.matches(Regex("^[a-fA-F0-9]{64}$"))) {
            "expectedSha256 must be a 64-character SHA-256 hex digest"
        }
        require(licenseId.isNotBlank()) { "licenseId is required" }
        require(contextLength > 0) { "contextLength must be positive" }
    }
}

enum class LocalRuntimeState {
    UNLOADED,
    LOADING,
    READY,
    GENERATING,
    ERROR
}

data class LocalGenerationRequest(
    val prompt: String,
    val maxNewTokens: Int = 256,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f
) {
    init {
        require(prompt.isNotBlank()) { "prompt is required" }
        require(prompt.length <= MAX_PROMPT_CHARACTERS) {
            "prompt exceeds $MAX_PROMPT_CHARACTERS characters"
        }
        require(maxNewTokens in 1..MAX_NEW_TOKENS) {
            "maxNewTokens must be between 1 and $MAX_NEW_TOKENS"
        }
        require(temperature.isFinite() && temperature in 0.0f..2.0f) {
            "temperature must be finite and between 0 and 2"
        }
        require(topP.isFinite() && topP > 0.0f && topP <= 1.0f) {
            "topP must be finite and in (0, 1]"
        }
    }

    companion object {
        const val MAX_PROMPT_CHARACTERS = 32_000
        const val MAX_NEW_TOKENS = 2_048
    }
}

data class LocalGenerationResult(
    val text: String,
    val generatedTokens: Int,
    val elapsedMillis: Long,
    val modelId: String
) {
    init {
        require(generatedTokens >= 0) { "generatedTokens cannot be negative" }
        require(elapsedMillis >= 0) { "elapsedMillis cannot be negative" }
        require(modelId.isNotBlank()) { "modelId is required" }
    }
}

/**
 * A local-only inference adapter. Implementations must not silently fall back
 * to a remote provider. Tool/action execution is deliberately outside this API.
 */
interface LocalModelRuntime {
    fun state(): LocalRuntimeState

    /** Verify file existence, SHA-256, metadata and available memory before activation. */
    fun load(artifact: LocalModelArtifact)

    /** Generate text only; this method must not execute commands or mutate app data. */
    fun generate(request: LocalGenerationRequest): LocalGenerationResult

    /** Stop active generation where supported and release model resources. */
    fun unload()
}
