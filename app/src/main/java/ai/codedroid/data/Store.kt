package ai.codedroid.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** API keys are encrypted with an Android Keystore AES/GCM key before storage. */
private object Crypto {
    private const val ALIAS = "codedroid_account_keys"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        return "$iv:$data"
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty() || !stored.contains(":")) return ""
        return try {
            val (ivPart, dataPart) = stored.split(":", limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                key(),
                GCMParameterSpec(128, Base64.decode(ivPart, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(dataPart, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }

}

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("codedroid", Context.MODE_PRIVATE)

    fun loadAccounts(): List<Account> {
        val raw = prefs.getString("accounts", "[]") ?: "[]"
        val array = JSONArray(raw)
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Account(
                id = o.optString("id", UUID.randomUUID().toString()),
                provider = runCatching { ProviderKind.valueOf(o.optString("provider")) }
                    .getOrDefault(ProviderKind.OPENROUTER),
                name = o.optString("name"),
                baseUrl = o.optString("baseUrl"),
                apiKey = Crypto.decrypt(o.optString("apiKey")),
                displayProvider = o.optString("displayProvider")
            )
        }
    }

    fun saveAccounts(accounts: List<Account>) {
        val array = JSONArray()
        accounts.forEach { account ->
            array.put(
                JSONObject()
                    .put("id", account.id)
                    .put("provider", account.provider.name)
                    .put("name", account.name)
                    .put("baseUrl", account.baseUrl)
                    .put("apiKey", Crypto.encrypt(account.apiKey))
                    .put("displayProvider", account.displayProvider)
            )
        }
        prefs.edit().putString("accounts", array.toString()).apply()
    }

    fun loadProjects(): List<Project> {
        val raw = prefs.getString("projects", "[]") ?: "[]"
        val array = JSONArray(raw)
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Project(
                id = o.optString("id"),
                name = o.optString("name"),
                owner = o.optString("owner"),
                repo = o.optString("repo"),
                branch = o.optString("branch", "main"),
                packageName = o.optString("packageName")
            )
        }
    }

    fun saveProjects(projects: List<Project>) {
        val array = JSONArray()
        projects.forEach { project ->
            array.put(
                JSONObject()
                    .put("id", project.id)
                    .put("name", project.name)
                    .put("owner", project.owner)
                    .put("repo", project.repo)
                    .put("branch", project.branch)
                    .put("packageName", project.packageName)
            )
        }
        prefs.edit().putString("projects", array.toString()).apply()
    }

    fun loadSelectedProjectId(): String = prefs.getString("selectedProjectId", "") ?: ""

    fun saveSelectedProjectId(id: String) {
        prefs.edit().putString("selectedProjectId", id).apply()
    }

    fun loadGitHubToken(): String = Crypto.decrypt(prefs.getString("githubToken", "") ?: "")

    fun saveGitHubToken(token: String) {
        prefs.edit().putString("githubToken", Crypto.encrypt(token)).apply()
    }

    fun loadSettings(): AppSettings = AppSettings(
        reasoningEffort = runCatching {
            ReasoningEffort.valueOf(prefs.getString("reasoningEffort", "MEDIUM") ?: "MEDIUM")
        }.getOrDefault(ReasoningEffort.MEDIUM),
        reasoningExclude = prefs.getBoolean("reasoningExclude", false),
        reasoningMaxTokens = prefs.getInt("reasoningMaxTokens", 0).takeIf { it > 0 },
        switchStrategy = runCatching {
            SwitchStrategy.valueOf(prefs.getString("switchStrategy", "AUTO_ON_ERROR") ?: "AUTO_ON_ERROR")
        }.getOrDefault(SwitchStrategy.AUTO_ON_ERROR),
        selectedModelId = prefs.getString("selectedModelId", "") ?: "",
        selectedProviderLabel = prefs.getString("selectedProviderLabel", "") ?: "",
        diffApproval = prefs.getBoolean("diffApproval", true),
        fixLoopRounds = prefs.getInt("fixLoopRounds", 3),
        autoFreeModel = prefs.getBoolean("autoFreeModel", false),
        autoModelProfile = runCatching {
            AutoModelProfile.valueOf(prefs.getString("autoModelProfile", "BALANCED") ?: "BALANCED")
        }.getOrDefault(AutoModelProfile.BALANCED),
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString("themeMode", "DARK") ?: "DARK")
        }.getOrDefault(ThemeMode.DARK),
        accentArgb = prefs.getLong("accentArgb", 0xFF7C4DFF),
        dynamicColor = prefs.getBoolean("dynamicColor", false),
        cornerDp = prefs.getInt("cornerDp", 20),
        fontScalePct = prefs.getInt("fontScalePct", 100)
    )

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString("reasoningEffort", settings.reasoningEffort.name)
            .putBoolean("reasoningExclude", settings.reasoningExclude)
            .putInt("reasoningMaxTokens", settings.reasoningMaxTokens ?: 0)
            .putString("switchStrategy", settings.switchStrategy.name)
            .putString("selectedModelId", settings.selectedModelId)
            .putString("selectedProviderLabel", settings.selectedProviderLabel)
            .putBoolean("diffApproval", settings.diffApproval)
            .putInt("fixLoopRounds", settings.fixLoopRounds)
            .putBoolean("autoFreeModel", settings.autoFreeModel)
            .putString("autoModelProfile", settings.autoModelProfile.name)
            .putString("themeMode", settings.themeMode.name)
            .putLong("accentArgb", settings.accentArgb)
            .putBoolean("dynamicColor", settings.dynamicColor)
            .putInt("cornerDp", settings.cornerDp)
            .putInt("fontScalePct", settings.fontScalePct)
            .apply()
    }
    /** Learned model health: key "provider|model" -> "failCount,lastFailMs,successCount". */
    fun loadModelHealth(): MutableMap<String, String> {
        val raw = prefs.getString("modelHealth", "") ?: ""
        val map = mutableMapOf<String, String>()
        raw.split("\n").forEach { line ->
            val idx = line.lastIndexOf('=')
            if (idx > 0) map[line.substring(0, idx)] = line.substring(idx + 1)
        }
        return map
    }

    fun saveModelHealth(map: Map<String, String>) {
        prefs.edit().putString(
            "modelHealth",
            map.entries.joinToString("\n") { "${it.key}=${it.value}" }
        ).apply()
    }

    fun saveCachedModels(models: List<ModelInfo>) {
        val array = JSONArray()
        models.take(2000).forEach { model ->
            array.put(
                JSONObject()
                    .put("id", model.id).put("name", model.name)
                    .put("providerLabel", model.providerLabel)
                    .put("contextLength", model.contextLength)
                    .put("promptPrice", model.promptPrice)
                    .put("completionPrice", model.completionPrice)
                    .put("inputModalities", JSONArray(model.inputModalities))
                    .put("supportedParameters", JSONArray(model.supportedParameters))
                    .put("pricingKnown", model.pricingKnown)
            )
        }
        prefs.edit().putString("cachedModels", array.toString()).apply()
    }

    fun loadCachedModels(): List<ModelInfo> {
        val raw = prefs.getString("cachedModels", "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                fun strings(key: String): List<String> {
                    val a = o.optJSONArray(key) ?: return emptyList()
                    return List(a.length()) { j -> a.optString(j) }
                }
                ModelInfo(
                    id = o.optString("id"), name = o.optString("name"),
                    providerLabel = o.optString("providerLabel"),
                    contextLength = o.optInt("contextLength"),
                    promptPrice = o.optDouble("promptPrice"),
                    completionPrice = o.optDouble("completionPrice"),
                    inputModalities = strings("inputModalities"),
                    supportedParameters = strings("supportedParameters"),
                    pricingKnown = o.optBoolean("pricingKnown", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveChat(projectId: String, messages: List<Pair<String, String>>) {
        val array = JSONArray()
        messages.takeLast(100).forEach { (role, content) ->
            array.put(JSONObject().put("role", role).put("content", content))
        }
        prefs.edit().putString("chat_" + projectId.ifBlank { "global" }, array.toString()).apply()
    }

    fun loadChat(projectId: String): List<Pair<String, String>> {
        val raw = prefs.getString("chat_" + projectId.ifBlank { "global" }, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                o.optString("role") to o.optString("content")
            }
        }.getOrDefault(emptyList())
    }
}
