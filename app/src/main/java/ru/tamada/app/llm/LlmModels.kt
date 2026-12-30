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
    OPENAI_CHATGPT(
        titleRu = "ChatGPT (OpenAI)",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        requiresApiKey = true,
        supportsVision = true
    ),
    DEEPSEEK(
        titleRu = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        requiresApiKey = true,
        supportsVision = false
    ),
    GEMINI(
        titleRu = "Gemini (OpenAI API)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-2.5-flash",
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

data class LlmConfig(
    val provider: LlmProviderType = LlmProviderType.OPENAI_CHATGPT,
    val baseUrl: String = LlmProviderType.OPENAI_CHATGPT.defaultBaseUrl,
    val model: String = LlmProviderType.OPENAI_CHATGPT.defaultModel,
    val apiKey: String = ""
)

sealed interface LlmResult {
    data class Success(val text: String, val providerLabel: String) : LlmResult
    data class Error(val message: String) : LlmResult
}
