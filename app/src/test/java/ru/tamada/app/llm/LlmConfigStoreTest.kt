package ru.tamada.app.llm

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.tamada.app.FakeContext

class LlmConfigStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun aKeyNeverTravelsToAnotherProvider() {
        val store = LlmConfigStore(FakeContext(tmp.root))
        store.save(LlmConfig(LlmProviderType.OPENAI_CHATGPT, "https://api.openai.com/v1", "gpt-4o-mini", "openai-key"))
        assertEquals("", store.load(LlmProviderType.DEEPSEEK).apiKey)
        store.save(store.load(LlmProviderType.DEEPSEEK).copy(apiKey = "deepseek-key"))
        assertEquals(LlmProviderType.DEEPSEEK, store.load().provider)
        assertEquals("openai-key", store.load(LlmProviderType.OPENAI_CHATGPT).apiKey)
    }

    @Test
    fun settingsOfTheOldVersionAreKept() {
        val context = FakeContext(tmp.root)
        context.getSharedPreferences("tamada_llm_config", Context.MODE_PRIVATE).edit()
            .putString("provider", "GEMINI").putString("model", "gemini-2.5-pro")
            .putString("api_key", "old-key").putString("base_url", "https://g/v1").apply()
        val store = LlmConfigStore(context)
        assertEquals(LlmConfig(LlmProviderType.GEMINI, "https://g/v1", "gemini-2.5-pro", "old-key"), store.load())
        assertEquals("", store.load(LlmProviderType.OPENAI_CHATGPT).apiKey)
    }

    @Test
    fun switchedOffDefaultModelIsReplacedAndOwnChoiceIsNot() {
        val store = LlmConfigStore(FakeContext(tmp.root))
        LlmProviderType.entries.filter { it.requiresApiKey }.zip(listOf("gpt-4o-mini", "deepseek-chat", "gemini-2.5-flash"))
            .forEach { (provider, retired) ->
                store.save(LlmConfig(provider, provider.defaultBaseUrl, retired, "key"))
                assertEquals(provider.defaultModel, store.load(provider).model)
                store.save(LlmConfig(provider, provider.defaultBaseUrl, "my-model", "key"))
                assertEquals("my-model", store.load(provider).model)
            }
    }
}
