package ru.tamada.app.llm

import android.content.Context

/**
 * Persists LLM provider selection, endpoint URL, model name, and API key locally on device.
 */
class LlmConfigStore(context: Context) {

    private val prefs = context.getSharedPreferences("tamada_llm_config", Context.MODE_PRIVATE)

    fun load(): LlmConfig {
        val providerName = prefs.getString(KEY_PROVIDER, LlmProviderType.OPENAI_CHATGPT.name)
        val provider = runCatching { LlmProviderType.valueOf(providerName ?: "") }
            .getOrDefault(LlmProviderType.OPENAI_CHATGPT)

        return LlmConfig(
            provider = provider,
            baseUrl = prefs.getString(KEY_BASE_URL, provider.defaultBaseUrl) ?: provider.defaultBaseUrl,
            model = prefs.getString(KEY_MODEL, provider.defaultModel) ?: provider.defaultModel,
            apiKey = prefs.getString(KEY_API_KEY, "") ?: ""
        )
    }

    fun save(config: LlmConfig) {
        prefs.edit()
            .putString(KEY_PROVIDER, config.provider.name)
            .putString(KEY_BASE_URL, config.baseUrl)
            .putString(KEY_MODEL, config.model)
            .putString(KEY_API_KEY, config.apiKey)
            .apply()
    }

    companion object {
        private const val KEY_PROVIDER = "provider"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_MODEL = "model"
        private const val KEY_API_KEY = "api_key"
    }
}
