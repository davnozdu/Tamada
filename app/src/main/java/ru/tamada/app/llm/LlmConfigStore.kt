package ru.tamada.app.llm

import android.content.Context

/**
 * Persists LLM provider selection, endpoint URL, model name, reasoning effort,
 * Vision snapshot interval, and API key locally on device.
 */
class LlmConfigStore(context: Context) {

    private val prefs = context.getSharedPreferences("tamada_llm_config", Context.MODE_PRIVATE)

    fun load(): LlmConfig {
        val providerName = prefs.getString(KEY_PROVIDER, LlmProviderType.OPENAI_CHATGPT.name)
        val provider = runCatching { LlmProviderType.valueOf(providerName ?: "") }
            .getOrDefault(LlmProviderType.OPENAI_CHATGPT)

        val effortName = prefs.getString(KEY_REASONING_EFFORT, ReasoningEffort.NONE.name)
        val effort = runCatching { ReasoningEffort.valueOf(effortName ?: "") }
            .getOrDefault(ReasoningEffort.NONE)

        return LlmConfig(
            provider = provider,
            baseUrl = prefs.getString(KEY_BASE_URL, provider.defaultBaseUrl) ?: provider.defaultBaseUrl,
            model = prefs.getString(KEY_MODEL, provider.defaultModel) ?: provider.defaultModel,
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            reasoningEffort = effort,
            enableCloudVision = prefs.getBoolean(KEY_ENABLE_VISION, true),
            visionIntervalSeconds = prefs.getInt(KEY_VISION_INTERVAL, 15).coerceIn(10, 60)
        )
    }

    fun save(config: LlmConfig) {
        prefs.edit()
            .putString(KEY_PROVIDER, config.provider.name)
            .putString(KEY_BASE_URL, config.baseUrl)
            .putString(KEY_MODEL, config.model)
            .putString(KEY_API_KEY, config.apiKey)
            .putString(KEY_REASONING_EFFORT, config.reasoningEffort.name)
            .putBoolean(KEY_ENABLE_VISION, config.enableCloudVision)
            .putInt(KEY_VISION_INTERVAL, config.visionIntervalSeconds)
            .apply()
    }

    companion object {
        private const val KEY_PROVIDER = "provider"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_MODEL = "model"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_REASONING_EFFORT = "reasoning_effort"
        private const val KEY_ENABLE_VISION = "enable_vision"
        private const val KEY_VISION_INTERVAL = "vision_interval_sec"
    }
}
