package com.sofa.symbiosis.runtime

/**
 * Optional remote inference boundary. This contract contains no HTTP client
 * and performs no network operation by itself.
 *
 * A concrete provider adapter must be added and reviewed separately.
 * Secrets must come from Android Keystore-backed storage, never source code,
 * Git, logs, exported journals, or model prompts.
 */
data class CloudProviderConfig(
    val providerId: String,
    val endpoint: String,
    val modelId: String
) {
    init {
        require(providerId.isNotBlank()) { "providerId is required" }
        require(modelId.isNotBlank()) { "modelId is required" }
        val uri = java.net.URI(endpoint)
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
            "Cloud endpoint must be an absolute HTTPS URL"
        }
        require(uri.userInfo == null) { "Credentials must not be embedded in endpoint URLs" }
        require(uri.fragment == null) { "Endpoint URL must not contain a fragment" }
    }
}

data class CloudConsent(
    val approvedProviderId: String,
    val approvedModelId: String,
    /** Exact data categories the owner approved for transmission. */
    val approvedDataScopes: Set<CloudDataScope>
) {
    init {
        require(approvedProviderId.isNotBlank())
        require(approvedModelId.isNotBlank())
        require(approvedDataScopes.isNotEmpty())
    }
}

enum class CloudDataScope {
    CURRENT_PROMPT,
    SELECTED_MEMORY,
    ATTACHED_FILES,
    ATTACHED_MEDIA
}

data class CloudGenerationRequest(
    val prompt: String,
    val dataScopes: Set<CloudDataScope>
) {
    init {
        require(prompt.isNotBlank())
        require(prompt.length <= LocalGenerationRequest.MAX_PROMPT_CHARACTERS)
        require(dataScopes.isNotEmpty())
    }
}

data class CloudGenerationResult(
    val text: String,
    val providerId: String,
    val modelId: String
)

/**
 * Provider-neutral remote interface. Implementations must validate consent
 * for every request and must never silently receive local memory or files.
 */
interface CloudModelProvider {
    fun generate(
        config: CloudProviderConfig,
        consent: CloudConsent,
        request: CloudGenerationRequest
    ): CloudGenerationResult
}
