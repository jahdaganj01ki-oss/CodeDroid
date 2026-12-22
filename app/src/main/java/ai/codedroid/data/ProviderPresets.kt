package ai.codedroid.data

/**
 * Curated provider presets for coding, selected from
 * https://github.com/KhairallahA/awesome-free-ai (checked 2026-12-22):
 * OpenAI-compatible APIs with a permanent free tier or renewing free quota
 * and coding-capable models. One-time trials only where the provider is
 * established and useful for coding. Image/voice/embedding-only services,
 * region-locked offers and log-everything services were left out.
 */
data class ProviderPreset(
    val name: String,
    val kind: ProviderKind,
    val baseUrl: String,
    val note: String,
    val keyOptional: Boolean = false,
    val editableBaseUrl: Boolean = false
)

object ProviderPresets {
    val all: List<ProviderPreset> = listOf(
        // Core providers
        ProviderPreset("OpenRouter", ProviderKind.OPENROUTER, "https://openrouter.ai/api/v1",
            "Free-Modelle (:free), 50 Anfragen/Tag im Free-Plan"),
        ProviderPreset("Kilo Gateway", ProviderKind.KILO, "https://ai-gateway.kilo.ai/api/v1",
            "Free-Modelle inkl. Auto-Free-Router"),
        ProviderPreset("NVIDIA NIM", ProviderKind.NVIDIA, "https://integrate.api.nvidia.com/v1",
            "Free Endpoints für Prototyping (Developer Program)"),
        ProviderPreset("OpenCode Zen", ProviderKind.OPENCODE_ZEN, "https://opencode.ai/zen/v1",
            "Kuratierte Coding-Modelle, Endpunkt-Routing pro Modell"),
        ProviderPreset("OpenCode Server (Free-Modelle)", ProviderKind.OPENCODE_SERVER, "http://192.168.1.10:4096",
            "Eigener OpenCode-2-Server (opencode serve) im Heimnetz — nur so laufen die Zen-Free-Modelle, " +
                "weil sie an OpenCode selbst gebunden sind. IP des PCs eintragen, " +
                "Server-Passwort optional als Key", keyOptional = true, editableBaseUrl = true),
        ProviderPreset("OpenCode Go", ProviderKind.OPENCODE_ZEN, "https://opencode.ai/zen/go/v1",
            "Abo-Modelle über den Go-Endpunkt, gleiches Endpunkt-Routing wie Zen"),
        ProviderPreset("Cloudflare Workers AI", ProviderKind.CLOUDFLARE, "",
            "10.000 Neurons/Tag gratis, Account-ID nötig"),
        ProviderPreset("OpenAI-kompatibel (eigene URL)", ProviderKind.GENERIC, "",
            "Beliebiger OpenAI-kompatibler Provider", editableBaseUrl = true),

        // Always free / renewing, coding-capable
        ProviderPreset("Groq", ProviderKind.GENERIC, "https://api.groq.com/openai/v1",
            "Sehr schnell, Free-Plan mit Limits pro Modell (u. a. GPT-OSS, Llama, Qwen)"),
        ProviderPreset("Google AI Studio (Gemini)", ProviderKind.GENERIC,
            "https://generativelanguage.googleapis.com/v1beta/openai",
            "Gemini/Gemma im Free Tier, ohne Karte"),
        ProviderPreset("Cerebras", ProviderKind.GENERIC, "https://api.cerebras.ai/v1",
            "Extrem schnelle Inference, Trial-Credits"),
        ProviderPreset("Z.ai (GLM Flash)", ProviderKind.GENERIC, "https://api.z.ai/api/paas/v4",
            "GLM-Flash-Modelle gratis, stark beim Coden"),
        ProviderPreset("SiliconFlow", ProviderKind.GENERIC, "https://api.siliconflow.com/v1",
            "Start-Credits, viele Open Models (Qwen, DeepSeek, GLM)"),
        ProviderPreset("Together AI", ProviderKind.GENERIC, "https://api.together.ai/v1",
            "Großer Open-Model-Katalog, ein Free-Modell"),
        ProviderPreset("Cohere", ProviderKind.GENERIC, "https://api.cohere.ai/compatibility/v1",
            "Trial-Key: 1.000 Calls/Monat, Command-Modelle"),
        ProviderPreset("Requesty", ProviderKind.GENERIC, "https://router.requesty.ai/v1",
            "Free-Modelle, 200 Anfragen/Tag, ohne Karte"),
        ProviderPreset("Routeway", ProviderKind.GENERIC, "https://api.routeway.ai/v1",
            "Free-Modelle (:free), 200 Anfragen/Tag"),
        ProviderPreset("Nous Portal", ProviderKind.GENERIC, "https://inference-api.nousresearch.com/v1",
            "Free-Modell im Katalog, Hermes-Modelle"),
        ProviderPreset("Vercel AI Gateway", ProviderKind.GENERIC, "https://ai-gateway.vercel.sh/v1",
            "5 USD Free-Credits/Monat auf ausgewählte Modelle"),
        ProviderPreset("AIHubMix", ProviderKind.GENERIC, "https://aihubmix.com/v1",
            "Viele Free-Modelle, Trial-Calls ohne Karte"),
        ProviderPreset("AnyAPI", ProviderKind.GENERIC, "https://api.anyapi.ai/v1",
            "100K Tokens/Tag auf Free-Modelle, ohne Karte"),
        ProviderPreset("BazaarLink", ProviderKind.GENERIC, "https://api.bazaarlink.ai/v1",
            "6 Free-Modelle, ohne Karte, Tageslimit"),
        ProviderPreset("Inferbase", ProviderKind.GENERIC, "https://api.inferbase.ai/v1",
            "5.000 Anfragen/Monat gratis, Gateway"),
        ProviderPreset("Munito AI", ProviderKind.GENERIC, "https://api.munito.ai/inference/v1",
            "Millionen Tokens/Tag im Free Tier, 256K Kontext"),
        ProviderPreset("Synap", ProviderKind.GENERIC, "https://synap402.com/v1",
            "Qwen3-Coder gratis mit Tageslimit"),
        ProviderPreset("Gonka Broker", ProviderKind.GENERIC, "https://proxy.gonkabroker.com/v1",
            "Mind. 1M Tokens/Monat auf alle Modelle"),
        ProviderPreset("LLM.kiwi", ProviderKind.GENERIC, "https://api.llm.kiwi/v1",
            "Free-Plan ohne Karte"),
        ProviderPreset("Merkium", ProviderKind.GENERIC, "https://chat.merkium.nl/api/v1",
            "Modelle aktuell gratis, 30 Anfragen/Min"),
        ProviderPreset("BeatAPI", ProviderKind.GENERIC, "https://api.beatapi.io/v1",
            "DeepSeek/GLM Flash zeitweise gratis"),
        ProviderPreset("BlockRun", ProviderKind.GENERIC, "https://blockrun.ai/api/v1",
            "9 Open Models gratis, kein Key nötig", keyOptional = true),
        ProviderPreset("OVHcloud AI Endpoints", ProviderKind.GENERIC,
            "https://oai.endpoints.kepler.ai.cloud.ovh.net/v1",
            "Anonym nutzbar, einige Modelle 0 EUR, 2 Anfragen/Min", keyOptional = true),
        ProviderPreset("VLM Run Gateway", ProviderKind.GENERIC, "https://gateway.vlm.run/v1/openai",
            "Anonym 100 Anfragen/Tag, Vision-Modelle", keyOptional = true),
        ProviderPreset("FreeInference", ProviderKind.GENERIC, "https://freeinference.org/v1",
            "Frontier Open Models gratis (Prompts werden für Forschung geloggt)"),

        // Established providers with starter credits, useful for coding
        ProviderPreset("Novita AI", ProviderKind.GENERIC, "https://api.novita.ai/openai",
            "Trial-Credits, großer Open-Model-Katalog"),
        ProviderPreset("Nscale", ProviderKind.GENERIC, "https://inference.api.nscale.com/v1",
            "5 USD Start-Credit"),
        ProviderPreset("Regolo.ai", ProviderKind.GENERIC, "https://api.regolo.ai/v1",
            "30 Tage Trial, bis 1M Tokens/Tag, ohne Karte"),
        ProviderPreset("Dahl Inference", ProviderKind.GENERIC, "https://inference.dahl.global/v1",
            "Erste 100M Tokens gratis"),
        ProviderPreset("BF16", ProviderKind.GENERIC, "https://api.bf16.ai/v1",
            "Start-Credit, hohe Rate-Limits"),
        ProviderPreset("Public AI", ProviderKind.GENERIC, "https://api.publicai.co/v1",
            "2 USD Start-Credit"),
        ProviderPreset("Liquid AI", ProviderKind.GENERIC, "https://api.liquid.ai/openai/v1",
            "2 USD Start-Credit, LFM-Modelle"),
        ProviderPreset("Tencent TokenHub", ProviderKind.GENERIC,
            "https://tokenhub-intl.tencentcloudmaas.com/v1",
            "1M Tokens Trial-Quota, Hunyuan/DeepSeek/Kimi"),

        // Local / self-hosted (replace localhost with your PC's LAN IP)
        ProviderPreset("Ollama (lokal)", ProviderKind.GENERIC, "http://localhost:11434/v1",
            "Lokale Modelle, IP des PCs eintragen", keyOptional = true, editableBaseUrl = true),
        ProviderPreset("LM Studio (lokal)", ProviderKind.GENERIC, "http://localhost:1234/v1",
            "Lokale Modelle, IP des PCs eintragen", keyOptional = true, editableBaseUrl = true),
        ProviderPreset("Jan (lokal)", ProviderKind.GENERIC, "http://127.0.0.1:1337/v1",
            "Lokale Modelle, IP des PCs eintragen", keyOptional = true, editableBaseUrl = true),
        ProviderPreset("LocalAI (lokal)", ProviderKind.GENERIC, "http://localhost:8080/v1",
            "Selbst gehostet, IP eintragen", keyOptional = true, editableBaseUrl = true),
        ProviderPreset("LiteLLM (Gateway)", ProviderKind.GENERIC, "http://localhost:4000/v1",
            "Eigenes Gateway mit Failover über viele Provider",
            keyOptional = true, editableBaseUrl = true)
    )
}
