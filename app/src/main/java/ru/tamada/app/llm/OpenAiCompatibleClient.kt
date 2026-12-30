package ru.tamada.app.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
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
        temperature: Double = 0.85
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

        val userMessage = JSONObject().apply {
            put("role", "user")
            if (!imageBase64Jpeg.isNullOrBlank() && config.provider.supportsVision) {
                val contentArray = JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "text")
                        put("text", userPrompt)
                    })
                    put(JSONObject().apply {
                        put("type", "image_url")
                        put("image_url", JSONObject().apply {
                            put("url", "data:image/jpeg;base64,$imageBase64Jpeg")
                            put("detail", imageDetail)
                        })
                    })
                }
                put("content", contentArray)
            } else {
                put("content", userPrompt)
            }
        }

        val body = JSONObject().apply {
            put("model", config.model.trim().ifEmpty { config.provider.defaultModel })
            val effort = config.reasoningEffort.apiValue
            if (effort != null) {
                put("reasoning_effort", effort)
                put("max_completion_tokens", maxTokens.coerceAtLeast(320))
            } else {
                put("temperature", temperature)
                put("max_tokens", maxTokens)
            }
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(userMessage)
            })
        }

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 25_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (config.apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
                }
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawResponse = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { br -> br.readText() }
            }.orEmpty()

            if (code !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(rawResponse).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { "HTTP $code" }
                return@withContext LlmResult.Error(errMsg)
            }

            val json = JSONObject(rawResponse)
            val content = json
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()

            if (content.isEmpty()) {
                LlmResult.Error("Пустой ответ от модели")
            } else {
                LlmResult.Success(text = content, providerLabel = config.provider.titleRu)
            }
        } catch (e: Exception) {
            LlmResult.Error(e.message ?: "Ошибка сети")
        } finally {
            conn?.disconnect()
        }
    }
}
