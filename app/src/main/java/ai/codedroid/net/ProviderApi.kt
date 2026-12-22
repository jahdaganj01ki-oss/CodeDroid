package ai.codedroid.net

import ai.codedroid.data.Account
import ai.codedroid.data.ModelInfo
import ai.codedroid.data.ProviderKind
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ProviderApi {

    private fun httpGet(url: String, apiKey: String): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("X-Title", "CodeDroid")
        if (apiKey.isNotBlank()) {
            connection.setRequestProperty("Authorization", "Bearer $apiKey")
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        return code to body
    }

    /** Loads the model catalog. Without an account, the public OpenRouter catalog is used. */
    fun fetchModels(account: Account?): List<ModelInfo> {
        val baseUrl = (account?.baseUrl?.ifBlank { account.provider.defaultBaseUrl }
            ?: ProviderKind.OPENROUTER.defaultBaseUrl).trimEnd('/')
        val label = account?.provider?.label ?: ProviderKind.OPENROUTER.label
        val (code, body) = httpGet("$baseUrl/models", account?.apiKey ?: "")
        if (code !in 200..299) {
            throw IllegalStateException("HTTP $code beim Laden der Modelle")
        }
        val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val models = mutableListOf<ModelInfo>()
        for (i in 0 until data.length()) {
            val item = data.getJSONObject(i)
            val pricing = item.optJSONObject("pricing")
            val architecture = item.optJSONObject("architecture")
            val modalities = mutableListOf<String>()
            architecture?.optJSONArray("input_modalities")?.let { array ->
                for (j in 0 until array.length()) modalities.add(array.optString(j))
            }
            if (modalities.isEmpty()) {
                architecture?.optString("modality")?.let { modality ->
                    if (modality.contains("image")) modalities.add("image")
                    if (modality.contains("text")) modalities.add("text")
                }
            }
            val supported = mutableListOf<String>()
            item.optJSONArray("supported_parameters")?.let { array ->
                for (j in 0 until array.length()) supported.add(array.optString(j))
            }
            models.add(
                ModelInfo(
                    id = item.optString("id"),
                    name = item.optString("name", item.optString("id")),
                    providerLabel = label,
                    contextLength = item.optInt("context_length", 0),
                    promptPrice = pricing?.optString("prompt")?.toDoubleOrNull() ?: 0.0,
                    completionPrice = pricing?.optString("completion")?.toDoubleOrNull() ?: 0.0,
                    inputModalities = modalities,
                    supportedParameters = supported,
                    pricingKnown = pricing != null
                )
            )
        }
        val nonChat = listOf("embed", "rerank", "whisper", "tts", "text-to-speech", "image-generation", "moderation")
        return models
            .filter { it.id.isNotBlank() }
            .filter { model -> nonChat.none { model.id.lowercase().contains(it) } }
            .sortedBy { it.name.lowercase() }
    }

    /** Returns a human-readable result of a connection test. */
    fun testConnection(account: Account): String {
        val baseUrl = account.baseUrl.ifBlank { account.provider.defaultBaseUrl }.trimEnd('/')
        if (baseUrl.isBlank()) return "Base-URL fehlt"
        return try {
            val (code, body) = httpGet("$baseUrl/models", account.apiKey)
            when (code) {
                in 200..299 -> {
                    val count = JSONObject(body).optJSONArray("data")?.length() ?: 0
                    "OK — $count Modelle erreichbar"
                }
                401, 403 -> "HTTP $code — Key ungültig oder keine Berechtigung"
                429 -> "HTTP 429 — Rate-Limit"
                else -> "HTTP $code"
            }
        } catch (e: Exception) {
            "Fehler: ${e.message ?: e.javaClass.simpleName}"
        }
    }
}
