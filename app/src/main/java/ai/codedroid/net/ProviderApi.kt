package ai.codedroid.net

import ai.codedroid.data.Account
import ai.codedroid.data.ModelInfo
import ai.codedroid.data.ProviderKind
import org.json.JSONObject
import java.util.Base64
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

    private fun httpGetBasic(url: String, password: String): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("Accept", "application/json")
        if (password.isNotBlank()) {
            val credentials = Base64.getEncoder()
                .encodeToString("opencode:$password".toByteArray(Charsets.UTF_8))
            connection.setRequestProperty("Authorization", "Basic $credentials")
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        connection.disconnect()
        return code to body
    }

    /**
     * Models of a self-hosted OpenCode 2 server (GET /api/model). This is the
     * supported route to the Zen free models: they run inside OpenCode itself.
     * Only zero-cost models and OpenCode's own provider models are listed.
     */
    private fun fetchOpenCodeServerModels(account: Account): List<ModelInfo> {
        val baseUrl = account.baseUrl.ifBlank { account.provider.defaultBaseUrl }.trimEnd('/')
        val password =
            if (baseUrl.contains("127.0.0.1") || baseUrl.contains("localhost")) {
                ai.codedroid.agent.OpenCodeRuntime.PASSWORD
            } else account.apiKey
        val (code, body) = httpGetBasic("$baseUrl/api/model", password)
        if (code !in 200..299) {
            throw IllegalStateException(
                "HTTP $code vom OpenCode-Server — läuft 'opencode serve' und stimmt die IP?"
            )
        }
        val root = JSONObject(body)
        val dataArray = root.optJSONArray("data")
            ?: root.optJSONArray("models")
            ?: root.optJSONObject("data")?.let { obj ->
                val array = org.json.JSONArray()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    obj.optJSONObject(keys.next())?.let { array.put(it) }
                }
                array
            }
            ?: return emptyList()
        val all = mutableListOf<ModelInfo>()
        for (i in 0 until dataArray.length()) {
            val item = dataArray.optJSONObject(i) ?: continue
            val providerID = item.optString("providerID")
            val modelID = item.optString("modelID").ifBlank { item.optString("id") }
            if (providerID.isBlank() || modelID.isBlank()) continue
            val cost = item.optJSONArray("cost")?.optJSONObject(0)
            val inputPrice = cost?.optDouble("input", 0.0) ?: 0.0
            val outputPrice = cost?.optDouble("output", 0.0) ?: 0.0
            val freeById = modelID.contains("free", ignoreCase = true)
            val capabilities = item.optJSONObject("capabilities")
            val modalities = mutableListOf<String>()
            capabilities?.optJSONArray("input")?.let { array ->
                for (j in 0 until array.length()) modalities.add(array.optString(j))
            }
            val supported = mutableListOf<String>()
            if (capabilities?.optBoolean("tools", false) == true) supported.add("tools")
            if ((item.optJSONArray("variants")?.length() ?: 0) > 0) supported.add("reasoning")
            all.add(
                ModelInfo(
                    id = "$providerID/$modelID",
                    name = item.optString("name", modelID),
                    providerLabel = account.providerLabel,
                    contextLength = item.optJSONObject("limit")?.optInt("context", 0) ?: 0,
                    promptPrice = if (freeById) 0.0 else inputPrice,
                    completionPrice = if (freeById) 0.0 else outputPrice,
                    inputModalities = modalities,
                    supportedParameters = supported,
                    pricingKnown = cost != null || freeById
                )
            )
        }
        val preferred = all.filter {
            it.isFree || it.id.startsWith("opencode")
        }
        val result = if (preferred.isNotEmpty()) preferred else all
        return result.sortedWith(
            compareByDescending<ModelInfo> { it.isFree }.thenBy { it.name.lowercase() }
        ).take(400)
    }

    /** Loads the model catalog. Without an account, the public OpenRouter catalog is used. */
    fun fetchModels(account: Account?): List<ModelInfo> {
        if (account?.provider == ProviderKind.OPENCODE_SERVER) {
            return fetchOpenCodeServerModels(account)
        }
        val baseUrl = (account?.baseUrl?.ifBlank { account.provider.defaultBaseUrl }
            ?: ProviderKind.OPENROUTER.defaultBaseUrl).trimEnd('/')
        val label = account?.providerLabel ?: ProviderKind.OPENROUTER.label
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
            if (account.provider == ProviderKind.OPENCODE_SERVER) {
                val models = fetchOpenCodeServerModels(account)
                val free = models.count { it.isFree }
                return "OK — OpenCode-Server erreichbar, ${models.size} Modelle ($free kostenlos)"
            }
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
