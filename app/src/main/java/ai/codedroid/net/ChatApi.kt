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
import java.util.Base64

data class Attachment(
    val name: String,
    val mimeType: String,
    val base64: String = "",
    val text: String = ""
) {
    val isImage: Boolean get() = mimeType.startsWith("image/")
    val isPdf: Boolean get() = mimeType == "application/pdf"
    val dataUri: String get() = "data:$mimeType;base64,$base64"
}

data class ChatMessage(
    val role: String,
    val content: String,
    val reasoning: String = "",
    val attachments: List<Attachment> = emptyList()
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


    private fun textWithAttachments(message: ChatMessage): String {
        val builder = StringBuilder(message.content)
        message.attachments.forEach { attachment ->
            if (attachment.text.isNotBlank()) {
                builder.append("\n\n--- Datei: ").append(attachment.name).append(" ---\n")
                builder.append(attachment.text.take(100_000))
            }
        }
        return builder.toString()
    }

    /** OpenAI-compatible content: text plus image_url / file parts. */
    private fun openAiContent(message: ChatMessage): Any {
        val binary = message.attachments.filter { it.text.isBlank() && it.base64.isNotBlank() }
        if (binary.isEmpty()) return textWithAttachments(message)
        val parts = JSONArray()
        parts.put(JSONObject().put("type", "text").put("text", textWithAttachments(message)))
        binary.forEach { attachment ->
            if (attachment.isImage) {
                parts.put(
                    JSONObject().put("type", "image_url")
                        .put("image_url", JSONObject().put("url", attachment.dataUri))
                )
            } else {
                parts.put(
                    JSONObject().put("type", "file").put(
                        "file",
                        JSONObject().put("filename", attachment.name)
                            .put("file_data", attachment.dataUri)
                    )
                )
            }
        }
        return parts
    }

    /** OpenAI Responses content parts. */
    private fun responsesContent(message: ChatMessage): Any {
        val binary = message.attachments.filter { it.text.isBlank() && it.base64.isNotBlank() }
        if (binary.isEmpty()) return textWithAttachments(message)
        val parts = JSONArray()
        parts.put(JSONObject().put("type", "input_text").put("text", textWithAttachments(message)))
        binary.forEach { attachment ->
            if (attachment.isImage) {
                parts.put(
                    JSONObject().put("type", "input_image")
                        .put("image_url", attachment.dataUri)
                )
            } else {
                parts.put(
                    JSONObject().put("type", "input_file")
                        .put("filename", attachment.name)
                        .put("file_data", attachment.dataUri)
                )
            }
        }
        return parts
    }

    /** Anthropic Messages content blocks. */
    private fun anthropicContent(message: ChatMessage): Any {
        val binary = message.attachments.filter { it.text.isBlank() && it.base64.isNotBlank() }
        if (binary.isEmpty()) return textWithAttachments(message)
        val parts = JSONArray()
        binary.forEach { attachment ->
            when {
                attachment.isImage -> parts.put(
                    JSONObject().put("type", "image").put(
                        "source",
                        JSONObject().put("type", "base64")
                            .put("media_type", attachment.mimeType)
                            .put("data", attachment.base64)
                    )
                )
                attachment.isPdf -> parts.put(
                    JSONObject().put("type", "document").put(
                        "source",
                        JSONObject().put("type", "base64")
                            .put("media_type", "application/pdf")
                            .put("data", attachment.base64)
                    )
                )
                else -> parts.put(
                    JSONObject().put("type", "text")
                        .put("text", "[Datei ${attachment.name} kann hier nicht direkt gelesen werden]")
                )
            }
        }
        parts.put(JSONObject().put("type", "text").put("text", textWithAttachments(message)))
        return parts
    }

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
        if (account.provider == ProviderKind.OPENCODE_SERVER) {
            streamOpenCodeServer(account, modelId, messages, settings, onDelta)
            return
        }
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

    /**
     * Chat via a self-hosted OpenCode 2 server. The Zen free models only run
     * inside OpenCode itself, so CodeDroid talks to the user's own
     * `opencode serve` instance: create a session with the model, generate
     * text (stateless, no tools), delete the session.
     */
    private fun streamOpenCodeServer(
        account: Account,
        modelId: String,
        messages: List<ChatMessage>,
        settings: AppSettings,
        onDelta: (String, String) -> Unit
    ) {
        val baseUrl = account.baseUrl.ifBlank { account.provider.defaultBaseUrl }.trimEnd('/')
        val providerID = modelId.substringBefore("/", "opencode")
        val modelName = modelId.substringAfter("/", modelId)
        val variant = when (settings.reasoningEffort) {
            ReasoningEffort.LOW -> "low"
            ReasoningEffort.HIGH -> "high"
            ReasoningEffort.XHIGH -> "max"
            else -> null
        }
        val model = JSONObject().put("providerID", providerID).put("id", modelName)
        if (variant != null) model.put("variant", variant)

        fun request(method: String, path: String, body: JSONObject?): Pair<Int, String> {
            val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 300_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "CodeDroid/0.1 (Android)")
            val password =
                if (baseUrl.contains("127.0.0.1") || baseUrl.contains("localhost")) {
                    ai.codedroid.agent.OpenCodeRuntime.PASSWORD
                } else account.apiKey
            if (password.isNotBlank()) {
                val credentials = Base64.getEncoder()
                    .encodeToString("opencode:$password".toByteArray(Charsets.UTF_8))
                connection.setRequestProperty("Authorization", "Basic $credentials")
            }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            connection.disconnect()
            return code to text
        }

        fun fail(code: Int, body: String): Nothing {
            val detail = runCatching {
                val json = JSONObject(body)
                json.optJSONObject("error")?.optString("message")
                    ?: json.optString("message")
            }.getOrNull()?.ifBlank { null } ?: body.take(300)
            throw ChatException(
                code,
                "HTTP $code vom OpenCode-Server: $detail — läuft 'opencode serve' " +
                    "auf dem PC und stimmt die IP in den Einstellungen?"
            )
        }

        val (createCode, createBody) = request(
            "POST", "/api/session", JSONObject().put("model", model)
        )
        if (createCode !in 200..299) fail(createCode, createBody)
        val sessionId = JSONObject(createBody).optJSONObject("data")?.optString("id").orEmpty()
        if (sessionId.isBlank()) {
            throw ChatException(500, "OpenCode-Server hat keine Session-ID geliefert")
        }
        try {
            val prompt = messages.joinToString("\n\n") { message ->
                val binaryNotes = message.attachments
                    .filter { it.text.isBlank() && it.base64.isNotBlank() }
                    .joinToString("\n") {
                        "[Anhang ${it.name} (${it.mimeType}) kann über den " +
                            "OpenCode-Generate-Endpunkt nicht direkt gelesen werden]"
                    }
                val full = textWithAttachments(message) +
                    if (binaryNotes.isBlank()) "" else "\n$binaryNotes"
                when (message.role) {
                    "system" -> full
                    "user" -> "User:\n$full"
                    "assistant" -> "Assistant:\n$full"
                    else -> full
                }
            }
            val (code, body) = request(
                "POST", "/api/session/$sessionId/generate",
                JSONObject().put("prompt", prompt)
            )
            if (code !in 200..299) fail(code, body)
            val text = JSONObject(body).optJSONObject("data")?.optString("text").orEmpty()
            if (text.isBlank()) {
                throw ChatException(500, "Leere Antwort vom OpenCode-Server")
            }
            onDelta(text, "")
        } finally {
            runCatching { request("DELETE", "/api/session/$sessionId", null) }
        }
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
                    "Für die Free-Modelle den Provider \"OpenCode Server (Free-Modelle)\" mit " +
                    "eigenem opencode serve nutzen, sonst bezahlte Zen-Modelle, " +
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
                        put(JSONObject().put("role", message.role).put("content", openAiContent(message)))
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
                        put(JSONObject().put("role", message.role).put("content", responsesContent(message)))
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
                        put(JSONObject().put("role", message.role).put("content", anthropicContent(message)))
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
