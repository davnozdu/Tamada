package ru.tamada.app.llm

import android.content.Context

/**
 * Persists LLM provider selection, endpoint URL, model name, reasoning effort,
 * Vision snapshot interval, and API key locally on device.
 */
class LlmConfigStore(context: Context) {

    private val prefs = context.getSharedPreferences("tamada_llm_config", Context.MODE_PRIVATE)

    init {
        moveSharedFieldsToTheirProvider()
    }

    fun load(): LlmConfig {
        val provider = prefs.getString(KEY_PROVIDER, null)
            ?.let { name -> runCatching { LlmProviderType.valueOf(name) }.getOrNull() }
            ?: LlmProviderType.OPENAI_CHATGPT
        return load(provider)
    }

    /** What was saved for [provider]: each one has its own address, model and key. */
    fun load(provider: LlmProviderType): LlmConfig {
        val effort = prefs.getString(KEY_REASONING_EFFORT, null)
            ?.let { name -> runCatching { ReasoningEffort.valueOf(name) }.getOrNull() }
            ?: ReasoningEffort.NONE
        return LlmConfig(
            provider = provider,
            baseUrl = prefs.getString(provider.key(KEY_BASE_URL), null) ?: provider.defaultBaseUrl,
            model = prefs.getString(provider.key(KEY_MODEL), null)?.takeIf { it !in RETIRED_DEFAULTS } ?: provider.defaultModel,
            apiKey = prefs.getString(provider.key(KEY_API_KEY), null).orEmpty(),
            reasoningEffort = effort,
            enableCloudVision = prefs.getBoolean(KEY_ENABLE_VISION, true),
            visionIntervalSeconds = prefs.getInt(KEY_VISION_INTERVAL, 15).coerceIn(10, 60)
        )
    }

    fun save(config: LlmConfig) {
        prefs.edit()
            .putString(KEY_PROVIDER, config.provider.name)
            .putString(config.provider.key(KEY_BASE_URL), config.baseUrl)
            .putString(config.provider.key(KEY_MODEL), config.model)
            .putString(config.provider.key(KEY_API_KEY), config.apiKey)
            .putString(KEY_REASONING_EFFORT, config.reasoningEffort.name)
            .putBoolean(KEY_ENABLE_VISION, config.enableCloudVision)
            .putInt(KEY_VISION_INTERVAL, config.visionIntervalSeconds)
            .apply()
    }

    private fun LlmProviderType.key(field: String) = "${field}_$name"

    /** Up to 0.30.2 one key was shared by all providers, so OpenAI's key was sent to DeepSeek and the others. */
    private fun moveSharedFieldsToTheirProvider() {
        val owner = prefs.getString(KEY_PROVIDER, null)
            ?.let { name -> runCatching { LlmProviderType.valueOf(name) }.getOrNull() }
            ?: LlmProviderType.OPENAI_CHATGPT
        val shared = listOf(KEY_BASE_URL, KEY_MODEL, KEY_API_KEY).filter { prefs.contains(it) }
        if (shared.isEmpty()) return
        prefs.edit().apply {
            shared.forEach { field ->
                putString(owner.key(field), prefs.getString(field, null))
                remove(field)
            }
        }.apply()
    }

    companion object {
        /** Defaults of earlier versions that their providers have switched off or are about to (checked 2027-01-01). */
        private val RETIRED_DEFAULTS = setOf("gpt-4o-mini", "deepseek-chat", "gemini-2.5-flash")

        private const val KEY_PROVIDER = "provider"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_MODEL = "model"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_REASONING_EFFORT = "reasoning_effort"
        private const val KEY_ENABLE_VISION = "enable_vision"
        private const val KEY_VISION_INTERVAL = "vision_interval_sec"
    }
}
