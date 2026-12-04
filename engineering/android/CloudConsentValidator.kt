package com.sofa.symbiosis.runtime

/**
 * Shared fail-closed consent check for every concrete cloud provider adapter.
 * A consent token only authorizes the exact provider/model and a subset of
 * the explicitly approved data categories.
 */
object CloudConsentValidator {
    fun isAuthorized(
        config: CloudProviderConfig,
        consent: CloudConsent,
        request: CloudGenerationRequest
    ): Boolean {
        if (consent.approvedProviderId != config.providerId) return false
        if (consent.approvedModelId != config.modelId) return false
        if (request.dataScopes.isEmpty()) return false
        return request.dataScopes.all { it in consent.approvedDataScopes }
    }
}
