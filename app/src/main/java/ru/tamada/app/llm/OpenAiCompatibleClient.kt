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
 * Lightweight, dependency-free OpenAI-compatible Chat Completions client.
 * Works uniformly with:
 * - ChatGPT / OpenAI (https://api.openai.com/v1)
 * - DeepSeek (https://api.deepseek.com/v1)
 * - Google Gemini OpenAI-compatible endpoint (https://generativelanguage.googleapis.com/v1beta/openai)
 * - Custom local/remote OpenAI-compatible endpoints (Ollama, LM Studio, vLLM, OpenRouter, etc.)
 */
class OpenAiCompatibleClient {

    suspend fun generate(
        config: LlmConfig,
        systemPrompt: String,
        userPrompt: String,
        imageBase64Jpeg: String? = null,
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
            put("temperature", temperature)
            put("max_tokens", maxTokens)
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
                readTimeout = 20_000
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
