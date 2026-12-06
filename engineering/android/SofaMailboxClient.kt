package com.sofa.symbiosis.gateway

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SofaMailboxMessage(
    val id: Long,
    val text: String,
    val createdAt: String
)

/** HTTPS-only polling client. Credentials are supplied at runtime and never logged. */
object SofaMailboxClient {
    fun validateBaseUrl(value: String): String {
        val uri = java.net.URI(value.trim())
        require(uri.scheme.equals("https", ignoreCase = true)) { "Mailbox requires HTTPS" }
        require(!uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null) {
            "Invalid mailbox URL"
        }
        require(uri.path.isNullOrEmpty() || uri.path == "/") { "Use the Worker base URL, without a path" }
        return value.trim().trimEnd('/')
    }

    fun poll(baseUrl: String, token: String, afterId: Long): List<SofaMailboxMessage> {
        require(token.isNotBlank()) { "Phone token is required" }
        val url = validateBaseUrl(baseUrl) + "/v1/inbox?after=" + afterId + "&limit=50"
        val response = request(url, token, "GET", null)
        val messages = response.optJSONArray("messages") ?: return emptyList()
        return (0 until messages.length()).mapNotNull { index ->
            val item = messages.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").toLongOrNull() ?: return@mapNotNull null
            val text = item.optString("text")
            if (text.isBlank()) null else SofaMailboxMessage(id, text, item.optString("created_at"))
        }
    }

    fun postReply(baseUrl: String, token: String, text: String): SofaMailboxMessage {
        require(token.isNotBlank()) { "Phone token is required" }
        require(text.isNotBlank() && text.length <= 12000) { "Reply must contain 1–12000 characters" }
        val payload = JSONObject().put("text", text.trim())
        val response = request(validateBaseUrl(baseUrl) + "/v1/replies", token, "POST", payload)
        val item = response.optJSONObject("message") ?: error("Mailbox response is missing message")
        return SofaMailboxMessage(
            item.optString("id").toLongOrNull() ?: error("Invalid mailbox message ID"),
            item.optString("text"),
            item.optString("created_at")
        )
    }

    private fun request(url: String, token: String, method: String, body: JSONObject?): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 12000
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-store")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 65536) { "Mailbox response is too large" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: ByteArray(0)
            if (status !in 200..299) error("Mailbox HTTP $status")
            return JSONObject(String(bytes, Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }
}
