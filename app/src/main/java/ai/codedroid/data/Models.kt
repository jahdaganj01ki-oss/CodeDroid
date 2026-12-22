package ai.codedroid.data

enum class ProviderKind(val label: String, val defaultBaseUrl: String) {
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1"),
    GENERIC("OpenAI-kompatibel", "")
}

data class Account(
    val id: String,
    val provider: ProviderKind,
    val name: String,
    val baseUrl: String,
    val apiKey: String
)

data class ModelInfo(
    val id: String,
    val name: String,
    val providerLabel: String,
    val contextLength: Int,
    val promptPrice: Double,
    val completionPrice: Double,
    val inputModalities: List<String>,
    val supportedParameters: List<String>
) {
    val isFree: Boolean get() = promptPrice == 0.0 && completionPrice == 0.0
    val isVision: Boolean get() = inputModalities.any { it.equals("image", ignoreCase = true) }
    val supportsTools: Boolean get() = supportedParameters.any { it == "tools" || it == "tool_choice" }
    val supportsReasoning: Boolean
        get() = supportedParameters.any { it == "reasoning" || it == "include_reasoning" }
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

data class AppSettings(
    val reasoningEffort: ReasoningEffort = ReasoningEffort.MEDIUM,
    val reasoningExclude: Boolean = false,
    val reasoningMaxTokens: Int? = null,
    val switchStrategy: SwitchStrategy = SwitchStrategy.AUTO_ON_ERROR,
    val selectedModelId: String = "",
    val selectedProviderLabel: String = "",
    val diffApproval: Boolean = true,
    val fixLoopRounds: Int = 3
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
