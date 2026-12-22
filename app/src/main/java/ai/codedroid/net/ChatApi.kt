package ai.codedroid.net

import ai.codedroid.data.Account
import ai.codedroid.data.AppSettings
import ai.codedroid.data.ReasoningEffort
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class ChatMessage(
    val role: String,
    val content: String,
    val reasoning: String = ""
)

class ChatException(val httpCode: Int, message: String) : Exception(message) {
    val isRetryableWithNextAccount: Boolean
        get() = httpCode == 401 || httpCode == 402 || httpCode == 403 ||
            httpCode == 429 || httpCode >= 500
}

object ChatApi {

    /**
     * Streams a chat completion (OpenAI-compatible SSE).
     * [onDelta] receives (contentDelta, reasoningDelta) pairs.
     * Must be called from a background dispatcher.
     */
    fun streamChat(
        account: Account,
        modelId: String,
        messages: List<ChatMessage>,
        settings: AppSettings,
        modelSupportsReasoning: Boolean,
        onDelta: (String, String) -> Unit
    ) {
        val baseUrl = account.baseUrl.ifBlank { account.provider.defaultBaseUrl }.trimEnd('/')
        val body = JSONObject()
            .put("model", modelId)
            .put("stream", true)
            .put(
                "messages",
                JSONArray().apply {
                    messages.forEach { message ->
                        put(JSONObject().put("role", message.role).put("content", message.content))
                    }
                }
            )

        if (modelSupportsReasoning) {
            val reasoning = JSONObject()
            if (settings.reasoningEffort == ReasoningEffort.OFF) {
                reasoning.put("enabled", false)
            } else {
                reasoning.put("effort", settings.reasoningEffort.apiValue)
            }
            if (settings.reasoningExclude) reasoning.put("exclude", true)
            settings.reasoningMaxTokens?.let { reasoning.put("max_tokens", it) }
            body.put("reasoning", reasoning)
        }

        val connection = URL("$baseUrl/chat/completions").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 20_000
        connection.readTimeout = 180_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "text/event-stream")
        connection.setRequestProperty("X-Title", "CodeDroid")
        if (account.apiKey.isNotBlank()) {
            connection.setRequestProperty("Authorization", "Bearer ${account.apiKey}")
        }
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

        val code = connection.responseCode
        if (code !in 200..299) {
            val errorBody = connection.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            connection.disconnect()
            val detail = runCatching {
                JSONObject(errorBody).optJSONObject("error")?.optString("message")
            }.getOrNull()?.ifBlank { null } ?: errorBody.take(300)
            throw ChatException(code, "HTTP $code: $detail")
        }

        BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                if (payload == "[DONE]") break
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                json.optJSONObject("error")?.let { error ->
                    throw ChatException(
                        error.optInt("code", 500),
                        error.optString("message", "Provider-Fehler")
                    )
                }
                val delta = json.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("delta")
                    ?: continue
                val content = delta.optString("content", "")
                val reasoning = delta.optString("reasoning", "")
                    .ifBlank { delta.optString("reasoning_content", "") }
                if (content.isNotEmpty() || reasoning.isNotEmpty()) {
                    onDelta(content, reasoning)
                }
            }
        }
        connection.disconnect()
    }
}
