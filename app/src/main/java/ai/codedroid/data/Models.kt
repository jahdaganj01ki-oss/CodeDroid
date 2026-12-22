package ai.codedroid.data

enum class ProviderKind(val label: String, val defaultBaseUrl: String) {
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1"),
    KILO("Kilo Gateway", "https://ai-gateway.kilo.ai/api/v1"),
    NVIDIA("NVIDIA NIM", "https://integrate.api.nvidia.com/v1"),
    OPENCODE_ZEN("OpenCode Zen", "https://opencode.ai/zen/v1"),
    OPENCODE_SERVER("OpenCode Server", "http://127.0.0.1:4097"),
    CLOUDFLARE("Cloudflare Workers AI", ""),
    GENERIC("OpenAI-kompatibel", "")
}

data class Account(
    val id: String,
    val provider: ProviderKind,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val displayProvider: String = ""
) {
    /** Grouping label in the model picker (preset name for generic providers). */
    val providerLabel: String get() = displayProvider.ifBlank { provider.label }
}

data class ModelInfo(
    val id: String,
    val name: String,
    val providerLabel: String,
    val contextLength: Int,
    val promptPrice: Double,
    val completionPrice: Double,
    val inputModalities: List<String>,
    val supportedParameters: List<String>,
    val pricingKnown: Boolean = true
) {
    val isFree: Boolean
        get() = (pricingKnown && promptPrice == 0.0 && completionPrice == 0.0) ||
            id.endsWith(":free") || id.endsWith("-free") || id.contains("/free") ||
            id == "big-pickle"
    val isVision: Boolean
        get() = inputModalities.any { it.equals("image", ignoreCase = true) } ||
            listOf("vision", "-vl", "llava", "pixtral").any { id.lowercase().contains(it) }
    val supportsTools: Boolean get() = supportedParameters.any { it == "tools" || it == "tool_choice" }
    val supportsReasoning: Boolean
        get() = supportedParameters.any { it == "reasoning" || it == "include_reasoning" } ||
            listOf("reasoning", "thinking", "qwq", "deepseek-r", "-r1")
                .any { id.lowercase().contains(it) }
}

enum class ReasoningEffort(val label: String, val apiValue: String?) {
    OFF("Aus", null),
    LOW("Niedrig", "low"),
    MEDIUM("Mittel", "medium"),
    HIGH("Hoch", "high"),
    XHIGH("Extra hoch", "xhigh")
}

enum class SwitchStrategy(val label: String) {
    MANUAL("Manuell"),
    AUTO_ON_ERROR("Automatisch bei Fehlern"),
    ROUND_ROBIN("Round Robin"),
    PRIORITY("Priorität / Fallback-Kette")
}

enum class AgentMode(val label: String) {
    ASK("Ask"),
    PLAN("Plan"),
    BUILD("Build")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"), LIGHT("Hell"), DARK("Dunkel"), AMOLED("AMOLED")
}

enum class AutoModelProfile(val label: String) {
    QUALITY("Qualität"), BALANCED("Ausgewogen"), SPEED("Geschwindigkeit")
}

data class AppSettings(
    val reasoningEffort: ReasoningEffort = ReasoningEffort.MEDIUM,
    val reasoningExclude: Boolean = false,
    val reasoningMaxTokens: Int? = null,
    val switchStrategy: SwitchStrategy = SwitchStrategy.AUTO_ON_ERROR,
    val selectedModelId: String = "",
    val selectedProviderLabel: String = "",
    val diffApproval: Boolean = true,
    val fixLoopRounds: Int = 3,
    val autoFreeModel: Boolean = false,
    val autoModelProfile: AutoModelProfile = AutoModelProfile.BALANCED,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentArgb: Long = 0xFF7C4DFF,
    val dynamicColor: Boolean = false,
    val cornerDp: Int = 20,
    val fontScalePct: Int = 100
)

data class Project(
    val id: String,
    val name: String,
    val owner: String,
    val repo: String,
    val branch: String,
    val packageName: String = ""
) {
    val fullName: String get() = "$owner/$repo"
}
