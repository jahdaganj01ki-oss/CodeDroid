package ai.codedroid.net

import ai.codedroid.data.Account
import ai.codedroid.data.AppSettings
import ai.codedroid.data.ProviderKind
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
    /** Provider restricts its free models to its own client (e.g. OpenCode Zen). */
    val isFreeTierGate: Boolean
        get() = message?.let {
            it.contains("Free usage limit", ignoreCase = true) ||
                it.contains("FreeTier", ignoreCase = true) ||
                it.contains("Free models work in OpenCode", ignoreCase = true) ||
                it.contains("only be used from within OpenCode", ignoreCase = true)
        } ?: false

    val isRetryableWithNextAccount: Boolean
        get() = httpCode == 401 || httpCode == 402 || httpCode == 403 ||
            httpCode == 429 || httpCode >= 500
}

object ChatApi {

    /**
     * Streams a chat answer. Most providers use OpenAI-compatible
     * /chat/completions; OpenCode Zen routes per model family:
     * GPT/Grok/Muse Spark -> /responses, Claude/Qwen -> /messages,
     * everything else -> /chat/completions.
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
        if (account.provider == ProviderKind.OPENCODE_ZEN) {
            val lower = modelId.lowercase()
            when {
                lower.startsWith("claude") ||
                    (lower.startsWith("qwen") && (lower.contains("max") || lower.contains("plus"))) ->
                    streamAnthropicMessages(account, modelId, messages, settings, onDelta)
                lower.startsWith("gpt-") || lower.startsWith("grok") ||
                    lower.contains("muse-spark") ->
                    streamResponses(account, modelId, messages, settings, onDelta)
                else -> streamChatCompletions(
                    account, modelId, messages, settings, modelSupportsReasoning, onDelta
                )
            }
            return
        }
        streamChatCompletions(account, modelId, messages, settings, modelSupportsReasoning, onDelta)
    }

    private fun openConnection(
        account: Account,
        path: String,
        anthropicAuth: Boolean = false
    ): HttpURLConnection {
        val baseUrl = account.baseUrl.ifBlank { account.provider.defaultBaseUrl }.trimEnd('/')
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 20_000
        connection.readTimeout = 180_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "text/event-stream")
        connection.setRequestProperty("User-Agent", "CodeDroid/0.1 (Android)")
        connection.setRequestProperty("X-Title", "CodeDroid")
        if (account.apiKey.isNotBlank()) {
            if (anthropicAuth) {
                connection.setRequestProperty("x-api-key", account.apiKey)
                connection.setRequestProperty("anthropic-version", "2023-06-01")
            } else {
                connection.setRequestProperty("Authorization", "Bearer ${account.apiKey}")
            }
        }
        return connection
    }

    private fun sendAndStream(
        connection: HttpURLConnection,
        body: JSONObject,
        handlePayload: (JSONObject) -> Unit
    ) {
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        if (code !in 200..299) {
            val errorBody = connection.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            connection.disconnect()
            val detail = runCatching {
                val json = JSONObject(errorBody)
                json.optJSONObject("error")?.optString("message")
                    ?: json.optString("message")
            }.getOrNull()?.ifBlank { null } ?: errorBody.take(300)
            val hint = if (detail.contains("FreeTier", ignoreCase = true) ||
                detail.contains("Free usage limit", ignoreCase = true) ||
                detail.contains("Free models work in OpenCode", ignoreCase = true) ||
                detail.contains("only be used from within OpenCode", ignoreCase = true)
            ) {
                " — OpenCode Zen gibt seine Free-Modelle nur in OpenCode selbst frei. " +
                    "In CodeDroid funktionieren bezahlte Zen-Modelle mit eigenem Key, " +
                    "OpenCode Go oder Free-Modelle anderer Provider."
            } else ""
            throw ChatException(code, "HTTP $code: $detail$hint")
        }
        BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                if (payload == "[DONE]") break
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                json.optJSONObject("error")?.let { error ->
                    val message = error.optString("message", "Provider-Fehler")
                    if (message.isNotBlank() && json.optJSONArray("choices") == null) {
                        throw ChatException(error.optInt("code", 500), message)
                    }
                }
                handlePayload(json)
            }
        }
        connection.disconnect()
    }

    private fun streamChatCompletions(
        account: Account,
        modelId: String,
        messages: List<ChatMessage>,
        settings: AppSettings,
        modelSupportsReasoning: Boolean,
        onDelta: (String, String) -> Unit
    ) {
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

        val reasoningObjectSupported = account.provider == ProviderKind.OPENROUTER ||
            account.provider == ProviderKind.KILO
        if (modelSupportsReasoning && reasoningObjectSupported) {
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

        sendAndStream(openConnection(account, "/chat/completions"), body) { json ->
            val delta = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("delta")
                ?: return@sendAndStream
            val content = delta.optString("content", "")
            val reasoning = delta.optString("reasoning", "")
                .ifBlank { delta.optString("reasoning_content", "") }
            if (content.isNotEmpty() || reasoning.isNotEmpty()) {
                onDelta(content, reasoning)
            }
        }
    }

    /** OpenAI Responses API (OpenCode Zen GPT/Grok/Muse Spark models). */
    private fun streamResponses(
        account: Account,
        modelId: String,
        messages: List<ChatMessage>,
        settings: AppSettings,
        onDelta: (String, String) -> Unit
    ) {
        val body = JSONObject()
            .put("model", modelId)
            .put("stream", true)
            .put(
                "input",
                JSONArray().apply {
                    messages.forEach { message ->
                        put(JSONObject().put("role", message.role).put("content", message.content))
                    }
                }
            )
        if (settings.reasoningEffort != ReasoningEffort.OFF) {
            body.put(
                "reasoning",
                JSONObject().put("effort", settings.reasoningEffort.apiValue)
            )
        }
        sendAndStream(openConnection(account, "/responses"), body) { json ->
            when (json.optString("type")) {
                "response.output_text.delta" -> {
                    val delta = json.optString("delta", "")
                    if (delta.isNotEmpty()) onDelta(delta, "")
                }
                "response.reasoning_summary_text.delta",
                "response.reasoning_text.delta" -> {
                    val delta = json.optString("delta", "")
                    if (delta.isNotEmpty() && !settings.reasoningExclude) onDelta("", delta)
                }
            }
        }
    }

    /** Anthropic Messages API (OpenCode Zen Claude/Qwen models). */
    private fun streamAnthropicMessages(
        account: Account,
        modelId: String,
        messages: List<ChatMessage>,
        settings: AppSettings,
        onDelta: (String, String) -> Unit
    ) {
        val system = messages.filter { it.role == "system" }.joinToString("\n") { it.content }
        val budget = settings.reasoningMaxTokens ?: when (settings.reasoningEffort) {
            ReasoningEffort.OFF -> 0
            ReasoningEffort.LOW -> 2_048
            ReasoningEffort.MEDIUM -> 8_192
            ReasoningEffort.HIGH -> 16_384
            ReasoningEffort.XHIGH -> 32_768
        }
        val body = JSONObject()
            .put("model", modelId)
            .put("stream", true)
            .put("max_tokens", maxOf(8_192, budget + 4_096))
            .put(
                "messages",
                JSONArray().apply {
                    messages.filter { it.role != "system" }.forEach { message ->
                        put(JSONObject().put("role", message.role).put("content", message.content))
                    }
                }
            )
        if (system.isNotBlank()) body.put("system", system)
        if (budget > 0) {
            body.put(
                "thinking",
                JSONObject().put("type", "enabled").put("budget_tokens", budget)
            )
        }
        sendAndStream(openConnection(account, "/messages", anthropicAuth = true), body) { json ->
            if (json.optString("type") != "content_block_delta") return@sendAndStream
            val delta = json.optJSONObject("delta") ?: return@sendAndStream
            when (delta.optString("type")) {
                "text_delta" -> {
                    val text = delta.optString("text", "")
                    if (text.isNotEmpty()) onDelta(text, "")
                }
                "thinking_delta" -> {
                    val thinking = delta.optString("thinking", "")
                    if (thinking.isNotEmpty() && !settings.reasoningExclude) onDelta("", thinking)
                }
            }
        }
    }
}
