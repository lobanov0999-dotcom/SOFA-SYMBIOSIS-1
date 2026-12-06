package com.sofa.symbiosis.gateway

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * HTTPS-only relay adapter. It never chooses an endpoint or obtains credentials itself.
 * The caller must provide a one-message approval reference and an in-memory bearer token.
 * Redirects are disabled so credentials cannot be forwarded to another host.
 */
class SofaRelayTransport(
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 15_000
) {
    data class RelayReply(
        val httpStatus: Int,
        val responseBody: String,
        val responseEnvelope: SofaLinkEnvelope?
    )

    fun send(
        endpoint: String,
        bearerToken: String,
        envelope: SofaLinkEnvelope,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): RelayReply {
        require(bearerToken.isNotBlank() && bearerToken.length <= MAX_TOKEN_CHARACTERS) {
            "A valid in-memory relay token is required"
        }
        require(envelope.from == LOCAL_PEER && envelope.to == CLOUD_PEER) {
            "Only local-to-relay messages may be sent"
        }
        require(envelope.privacy == SofaLinkPrivacy.CLOUD_ALLOWED) {
            "Local-only content cannot be transmitted"
        }
        require(!envelope.approvalRef.isNullOrBlank()) {
            "A scoped user approval is required for every outbound message"
        }
        when (val validation = SofaLinkValidator.validate(envelope, nowEpochMillis)) {
            SofaLinkValidationResult.Valid -> Unit
            is SofaLinkValidationResult.Rejected ->
                throw IllegalArgumentException("SOFA-LINK rejected envelope: ${validation.code}")
        }

        val uri = validateEndpoint(endpoint)
        val connection = (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            instanceFollowRedirects = false
            doOutput = true
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-store")
        }

        return try {
            val body = envelope.toJson().toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(2048)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_RESPONSE_BYTES) { "Relay response exceeds size limit" }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            } ?: ""
            val responseEnvelope = if (status in 200..299) {
                require(response.isNotBlank()) { "Relay returned an empty success response" }
                decodeChatResponse(response, envelope.messageId, nowEpochMillis)
            } else null
            RelayReply(status, response, responseEnvelope)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val LOCAL_PEER = "android-local"
        const val CLOUD_PEER = "cloud-runtime"
        const val MAX_TOKEN_CHARACTERS = 4_096
        const val MAX_RESPONSE_BYTES = 65_536

        fun validateEndpoint(endpoint: String): URI {
            require(endpoint.length <= 2_048) { "Relay endpoint is too long" }
            val uri = runCatching { URI(endpoint.trim()) }
                .getOrElse { throw IllegalArgumentException("Relay endpoint is invalid") }
            require(uri.scheme.equals("https", ignoreCase = true)) {
                "Relay endpoint must use HTTPS"
            }
            require(!uri.host.isNullOrBlank() && uri.userInfo == null &&
                uri.query == null && uri.fragment == null) {
                "Relay endpoint must be an HTTPS URL without credentials, query, or fragment"
            }
            require(uri.port == -1 || uri.port in 1..65_535) { "Invalid relay port" }
            return uri
        }

        fun newApprovalReference(): String = "single-use:${java.util.UUID.randomUUID()}"

        fun decodeChatResponse(
            body: String,
            requestMessageId: String,
            nowEpochMillis: Long = System.currentTimeMillis()
        ): SofaLinkEnvelope {
            require(body.toByteArray(Charsets.UTF_8).size <= MAX_RESPONSE_BYTES) {
                "Relay response exceeds size limit"
            }
            val json = JSONObject(body)
            val payloadJson = json.getJSONObject("payload")
            val payload = buildMap {
                val keys = payloadJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = payloadJson.get(key)
                    require(value is String) { "Relay response payload values must be text" }
                    put(key, value)
                }
            }
            fun nullableString(key: String): String? =
                if (!json.has(key) || json.isNull(key)) null else json.getString(key)
            val envelope = SofaLinkEnvelope(
                protocol = json.getString("protocol"),
                messageId = json.getString("messageId"),
                conversationId = json.getString("conversationId"),
                correlationId = nullableString("correlationId"),
                from = json.getString("from"),
                to = json.getString("to"),
                kind = SofaLinkKind.valueOf(json.getString("kind")),
                createdAt = json.getString("createdAt"),
                expiresAt = nullableString("expiresAt"),
                privacy = SofaLinkPrivacy.valueOf(json.getString("privacy")),
                approvalRef = nullableString("approvalRef"),
                payload = payload
            )
            when (val validation = SofaLinkValidator.validate(envelope, nowEpochMillis)) {
                SofaLinkValidationResult.Valid -> Unit
                is SofaLinkValidationResult.Rejected ->
                    throw IllegalArgumentException("SOFA-LINK response rejected: ${validation.code}")
            }
            require(envelope.from == CLOUD_PEER && envelope.to == LOCAL_PEER) {
                "Relay response route is invalid"
            }
            require(envelope.kind == SofaLinkKind.CHAT_RESPONSE) {
                "Relay returned an unexpected message kind"
            }
            require(envelope.correlationId == requestMessageId) {
                "Relay response correlation does not match the request"
            }
            require(envelope.payload["text"].isNullOrBlank().not()) {
                "Relay response does not contain chat text"
            }
            return envelope
        }
    }
}

private fun SofaLinkEnvelope.toJson(): JSONObject = JSONObject().apply {
    put("protocol", protocol)
    put("messageId", messageId)
    put("conversationId", conversationId)
    put("correlationId", correlationId ?: JSONObject.NULL)
    put("from", from)
    put("to", to)
    put("kind", kind.name)
    put("createdAt", createdAt)
    put("expiresAt", expiresAt ?: JSONObject.NULL)
    put("privacy", privacy.name)
    put("approvalRef", approvalRef ?: JSONObject.NULL)
    put("payload", JSONObject().apply {
        payload.forEach { (key, value) -> put(key, value) }
    })
}
