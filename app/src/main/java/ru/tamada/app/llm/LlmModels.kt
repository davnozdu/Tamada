package ru.tamada.app.llm

enum class LlmProviderType(
    val titleRu: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val requiresApiKey: Boolean,
    val supportsVision: Boolean
) {
    RAYA_LOCAL(
        titleRu = "Рая (Локально IPC)",
        defaultBaseUrl = "",
        defaultModel = "local-raya",
        requiresApiKey = false,
        supportsVision = false
    ),
    CHATGPT_SUBSCRIPTION(
        titleRu = "ChatGPT (Подписка)",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "",
        requiresApiKey = false,
        supportsVision = true
    ),
    OPENAI_CHATGPT(
        titleRu = "OpenAI (API-ключ)",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-6-luna",
        requiresApiKey = true,
        supportsVision = true
    ),
    DEEPSEEK(
        titleRu = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-flash",
        requiresApiKey = true,
        supportsVision = true
    ),
    GEMINI(
        titleRu = "Gemini (OpenAI API)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-3.5-flash-lite",
        requiresApiKey = true,
        supportsVision = true
    ),
    CUSTOM_OPENAI(
        titleRu = "Свой OpenAI-совм.",
        defaultBaseUrl = "http://192.168.1.100:11434/v1",
        defaultModel = "qwen2.5:7b",
        requiresApiKey = false,
        supportsVision = true
    )
}

enum class ReasoningEffort(val apiValue: String?, val titleRu: String) {
    NONE(null, "Авто / Выкл"),
    LOW("low", "Низкий"),
    MEDIUM("medium", "Средний"),
    HIGH("high", "Высокий")
}

data class LlmConfig(
    val provider: LlmProviderType = LlmProviderType.CHATGPT_SUBSCRIPTION,
    val baseUrl: String = LlmProviderType.CHATGPT_SUBSCRIPTION.defaultBaseUrl,
    val model: String = LlmProviderType.CHATGPT_SUBSCRIPTION.defaultModel,
    val apiKey: String = "",
    val reasoningEffort: ReasoningEffort = ReasoningEffort.NONE,
    val enableCloudVision: Boolean = true,
    val visionIntervalSeconds: Int = 15
)

sealed interface LlmResult {
    data class Success(val text: String, val providerLabel: String) : LlmResult
    data class Error(val message: String) : LlmResult
}

sealed interface ModelsFetchResult {
    data class Success(val models: List<String>) : ModelsFetchResult
    data class Error(val message: String) : ModelsFetchResult
}
