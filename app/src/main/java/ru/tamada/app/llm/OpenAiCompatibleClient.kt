package ru.tamada.app.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight, dependency-free OpenAI-compatible Chat Completions + Models client.
 * Supports:
 * - ChatGPT / OpenAI (https://api.openai.com/v1)
 * - DeepSeek (https://api.deepseek.com/v1)
 * - Google Gemini OpenAI-compatible endpoint (https://generativelanguage.googleapis.com/v1beta/openai)
 * - Custom local/remote OpenAI-compatible endpoints (Ollama, LM Studio, vLLM, OpenRouter, etc.)
 * - Optional reasoning_effort ("low" / "medium" / "high")
 * - Models that refuse an optional field (max_tokens, temperature, images): retried without it
 * - Token-efficient low-detail Vision snapshots (~85 tokens per 512px frame on OpenAI)
 */
class OpenAiCompatibleClient {

    suspend fun fetchModels(config: LlmConfig): ModelsFetchResult = withContext(Dispatchers.IO) {
        val baseUrl = config.baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions")
        if (baseUrl.isEmpty()) {
            return@withContext ModelsFetchResult.Error("Не указан Base URL")
        }
        val endpoint = "$baseUrl/models"

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 12_000
                if (config.apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { br -> br.readText() }
            }.orEmpty()

            if (code !in 200..299) {
                return@withContext ModelsFetchResult.Error("HTTP $code")
            }

            val data = JSONObject(raw).optJSONArray("data") ?: JSONArray()
            val models = buildList {
                for (i in 0 until data.length()) {
                    val id = data.optJSONObject(i)?.optString("id").orEmpty()
                    if (id.isNotBlank()) add(id)
                }
            }.sorted()

            if (models.isEmpty()) {
                ModelsFetchResult.Error("Список моделей пуст")
            } else {
                ModelsFetchResult.Success(models)
            }
        } catch (e: Exception) {
            ModelsFetchResult.Error(e.message ?: "Ошибка загрузки моделей")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun generate(
        config: LlmConfig,
        systemPrompt: String,
        userPrompt: String,
        imageBase64Jpeg: String? = null,
        imageDetail: String = "low",
        maxTokens: Int = 220,
        temperature: Double = 0.85,
        /** The question is about the picture, so an answer given without it would be made up. */
        imageRequired: Boolean = false
    ): LlmResult = withContext(Dispatchers.IO) {
        val baseUrl = config.baseUrl.trim().trimEnd('/')
        if (baseUrl.isEmpty()) {
            return@withContext LlmResult.Error("Не указан URL эндпоинта")
        }
        if (config.provider.requiresApiKey && config.apiKey.isBlank()) {
            return@withContext LlmResult.Error("Не указан API-ключ для ${config.provider.titleRu}")
        }

        val endpoint = if (baseUrl.endsWith("/chat/completions")) {
            baseUrl
        } else {
            "$baseUrl/chat/completions"
        }

        val image = imageBase64Jpeg?.takeIf { it.isNotBlank() && config.provider.supportsVision }
        var options = firstOptions(config, image, maxTokens).copy(imageRequired = imageRequired)

        // Servers and models disagree on optional fields, so an explicit refusal drops just the refused one.
        var result: LlmResult = LlmResult.Error("Нет ответа от модели")
        for (attempt in 1..MAX_ATTEMPTS) {
            val body = buildBody(config, systemPrompt, userPrompt, imageDetail, temperature, options)
            val reply = post(endpoint, config.apiKey, body, options.tokenLimit)
            result = reply.toResult(config.provider.titleRu)
            if (result is LlmResult.Success) break
            options = options.adjustedTo(reply) ?: break
        }
        result
    }

    /**
     * Today's models think before they answer unless told otherwise, and the table waits all that time.
     * Each provider has its own way to ask for a quick answer.
     */
    private fun firstOptions(config: LlmConfig, image: String?, maxTokens: Int): RequestOptions {
        val chosen = config.reasoningEffort.apiValue
        val model = config.model.trim().lowercase()
        val effort = chosen ?: when (config.provider) {
            LlmProviderType.GEMINI -> when {
                "2.5" in model -> "none"
                "flash-lite" in model -> "minimal"
                else -> "low" // the lowest that every Gemini 3 and 4 accepts
            }
            LlmProviderType.OPENAI_CHATGPT -> "none".takeUnless { NON_REASONING_GPT.containsMatchIn(model) }
            else -> null
        }
        val thinks = effort != null && effort != "none"
        return RequestOptions(
            image = image,
            tokenLimit = if (thinks) maxTokens + REASONING_RESERVE else maxTokens,
            modernTokenField = when (config.provider) {
                LlmProviderType.OPENAI_CHATGPT -> effort != null
                LlmProviderType.DEEPSEEK -> false
                else -> chosen != null
            },
            sendTemperature = !thinks,
            effort = effort,
            thinkingOff = config.provider == LlmProviderType.DEEPSEEK && chosen == null
        )
    }

    internal data class RequestOptions(
        val image: String?,
        val tokenLimit: Int,
        val modernTokenField: Boolean,
        val sendTemperature: Boolean,
        val effort: String?,
        val thinkingOff: Boolean = false,
        val imageRequired: Boolean = false
    ) {
        /** What to change after a refusal; null when retrying would not help. */
        fun adjustedTo(reply: HttpReply): RequestOptions? {
            if (reply.ranOutOfTokens && tokenLimit < ROOMY_LIMIT) return copy(tokenLimit = ROOMY_LIMIT)
            if (reply.code != 400 && reply.code != 422 && !(image != null && reply.code in listOf(404, 415, 500))) return null
            val why = reply.errorMessage.lowercase()
            return when {
                "max_completion_tokens" in why && !modernTokenField -> copy(modernTokenField = true, tokenLimit = tokenLimit + REASONING_RESERVE)
                "max_completion_tokens" in why -> copy(modernTokenField = false)
                "temperature" in why && sendTemperature -> copy(sendTemperature = false)
                ("reasoning" in why || "thinking" in why) && thinkingOff -> copy(thinkingOff = false)
                ("reasoning" in why || "thinking" in why) && (effort == "none" || effort == "minimal") ->
                    copy(effort = "low", sendTemperature = false, tokenLimit = tokenLimit + REASONING_RESERVE)
                ("reasoning" in why || "thinking" in why) && effort != null -> copy(effort = null)
                image != null && !imageRequired -> copy(image = null) // a text-only model behind an OpenAI-compatible address
                effort != null -> copy(effort = null)
                else -> null
            }
        }
    }

    internal class HttpReply(val code: Int, val raw: String, private val networkError: String? = null) {
        private val json = runCatching { JSONObject(raw) }.getOrNull()
        private val choice = json?.optJSONArray("choices")?.optJSONObject(0)

        val errorMessage: String = networkError ?: when (val err = json?.opt("error")) {
            is JSONObject -> err.optString("message")
            is String -> err
            else -> ""
        }.ifBlank { "HTTP $code" }

        private val text: String = when (val content = choice?.optJSONObject("message")?.opt("content")) {
            is String -> content
            is JSONArray -> (0 until content.length()).joinToString("") { content.optJSONObject(it)?.optString("text").orEmpty() }
            else -> "" // JSON null: the model only thought, or called a tool
        }.replace(THOUGHTS, "").trim()

        val ranOutOfTokens: Boolean = code in 200..299 && text.isEmpty() && choice?.optString("finish_reason") == "length"

        fun toResult(label: String): LlmResult = when {
            code !in 200..299 -> LlmResult.Error(errorMessage)
            text.isEmpty() -> LlmResult.Error("Пустой ответ от модели")
            else -> LlmResult.Success(text = text, providerLabel = label)
        }
    }

    private fun buildBody(
        config: LlmConfig,
        systemPrompt: String,
        userPrompt: String,
        imageDetail: String,
        temperature: Double,
        options: RequestOptions
    ): JSONObject {
        val userContent: Any = if (options.image != null) {
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", userPrompt))
                .put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,${options.image}").put("detail", imageDetail)
                    )
                )
        } else {
            userPrompt
        }
        return JSONObject().apply {
            put("model", config.model.trim().ifEmpty { config.provider.defaultModel })
            if (options.effort != null) put("reasoning_effort", options.effort)
            if (options.thinkingOff) put("thinking", JSONObject().put("type", "disabled"))
            if (options.sendTemperature) put("temperature", temperature)
            put(if (options.modernTokenField) "max_completion_tokens" else "max_tokens", options.tokenLimit)
            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userContent))
            )
        }
    }

    private fun post(endpoint: String, apiKey: String, body: JSONObject, tokenLimit: Int): HttpReply {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                // The answer arrives in one piece, so long texts need proportionally longer.
                readTimeout = 25_000 + (tokenLimit - 400).coerceIn(0, 4_000) * 20
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            HttpReply(code, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
        } catch (e: Exception) {
            HttpReply(0, "", e.message ?: "Ошибка сети")
        } finally {
            conn?.disconnect()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 5
        const val REASONING_RESERVE = 1_500
        const val ROOMY_LIMIT = 3_000
        val NON_REASONING_GPT = Regex("^(gpt-3|gpt-4|chatgpt-)")
        /** Local reasoning models (DeepSeek R1, Qwen) put their thoughts right into the answer. */
        val THOUGHTS = Regex("<think>.*?(?:</think>|$)", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    }
}
