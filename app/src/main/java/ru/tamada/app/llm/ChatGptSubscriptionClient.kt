package ru.tamada.app.llm

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.UUID

/**
 * Official OpenAI «Sign in with ChatGPT» for open-source / personal apps:
 * https://developers.openai.com/siwc/token-sharing-open-source
 *
 * Registers under agent_name_hint = "Tamada" so the user sees and controls Tamada's usage
 * directly in https://chatgpt.com/settings/usage.
 * Uses PKCE S256 + local 127.0.0.1 callback + RS256 ID-token verification + Responses API (streamed, store=false).
 */
class ChatGptSubscriptionClient(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("tamada_chatgpt_sub", Context.MODE_PRIVATE)

    private var saved: JSONObject
        get() = runCatching { JSONObject(prefs.getString("session_json", "{}") ?: "{}") }.getOrDefault(JSONObject())
        set(v) {
            prefs.edit().putString("session_json", v.toString()).apply()
        }

    fun isSignedIn(): Boolean = saved.optString("access").isNotBlank()

    fun accountEmail(): String? = saved.optString("email", "").ifBlank { null }

    suspend fun signIn(
        isCancelled: () -> Boolean,
        openBrowser: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val before = saved
            val host = before.optString("host").ifEmpty { "urn:uuid:${UUID.randomUUID()}" }
            saved = before.put("host", host)
            val knownClient = before.optString("client")
            val state = randomSecret()
            val nonce = randomSecret()
            val verifier = randomSecret()
            val local = InetAddress.getByName("127.0.0.1")

            (try {
                ServerSocket(CALLBACK_PORT, 1, local)
            } catch (_: IOException) {
                ServerSocket(0, 1, local)
            }).use { server ->
                val redirectUri = "http://127.0.0.1:${server.localPort}$CALLBACK_PATH"
                val challenge = url64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
                val params = mutableListOf(
                    "client_id" to knownClient.ifEmpty { "dynamic_agent_client" },
                    "ext_agent_host_id" to host,
                    "response_type" to "code",
                    "redirect_uri" to redirectUri,
                    "scope" to "openid profile email offline_access resource.invoke $SCOPE_USE",
                    "resource" to API_BASE,
                    "state" to state,
                    "nonce" to nonce,
                    "code_challenge" to challenge,
                    "code_challenge_method" to "S256"
                )
                if (knownClient.isEmpty()) {
                    params += "agent_name_hint" to "Tamada"
                } else {
                    before.optString("id").ifEmpty { null }?.let { params += "id_token_hint" to it }
                }

                withContext(Dispatchers.Main) {
                    openBrowser("$AUTH_BASE/authorize?" + encodeForm(params))
                }

                val answer = waitForCallback(server, state, isCancelled)
                when (val err = answer["error"]) {
                    null -> Unit
                    "access_denied" -> error("Вы отменили доступ в ChatGPT")
                    else -> error("ChatGPT отказал: ${answer["error_description"] ?: err}")
                }

                val issued = answer["client_id"].orEmpty()
                check(knownClient.isEmpty() || issued.isEmpty() || issued == knownClient) {
                    "Ответ пришёл для другого приложения"
                }
                val clientId = knownClient.ifEmpty { issued }
                check(clientId.isNotEmpty() && clientId != "dynamic_agent_client") {
                    "ChatGPT не завершил регистрацию приложения"
                }

                val tokens = exchangeToken(
                    "grant_type" to "authorization_code",
                    "client_id" to clientId,
                    "code" to answer["code"].orEmpty(),
                    "code_verifier" to verifier,
                    "redirect_uri" to redirectUri,
                    "resource" to API_BASE
                )

                val claims = verifyIdToken(tokens.optString("id_token"))
                val audList = claims.optJSONArray("aud")?.let { arr ->
                    (0 until arr.length()).map { arr.getString(it) }
                } ?: listOf(claims.optString("aud"))
                check(
                    claims.optString("nonce") == nonce &&
                        clientId in audList &&
                        claims.optString("iss").trimEnd('/') == "https://auth.openai.com" &&
                        claims.optLong("exp") * 1000L > System.currentTimeMillis()
                ) { "Подпись входа не прошла проверку" }

                val prevSub = before.optString("sub")
                check(knownClient.isEmpty() || prevSub.isEmpty() || prevSub == claims.optString("sub")) {
                    "Вы вошли в другой аккаунт ChatGPT"
                }
                check(SCOPE_USE in tokens.optString("scope").split(' ')) {
                    "ChatGPT не разрешил использовать подписку"
                }

                val email = claims.optString("email", "Аккаунт ChatGPT")
                saved = saved
                    .put("client", clientId)
                    .put("sub", claims.optString("sub"))
                    .put("email", email)
                storeTokens(tokens)
                email
            }
        }
    }

    suspend fun signOut(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val now = saved
            val refresh = now.optString("refresh")
            val client = now.optString("client")
            saved = now.apply { listOf("access", "refresh", "id", "until").forEach { remove(it) } }
            if (refresh.isNotEmpty() && client.isNotEmpty()) {
                val revocation = JSONObject(httpGet(DISCOVERY_URL)).optString("revocation_endpoint")
                if (revocation.isNotBlank()) {
                    httpPostForm(
                        revocation,
                        listOf("token" to refresh, "token_type_hint" to "refresh_token", "client_id" to client)
                    )
                }
            }
        }
    }

    suspend fun fetchModels(): ModelsFetchResult = withContext(Dispatchers.IO) {
        try {
            val token = getValidAccessToken()
            val (code, raw) = httpGetWithBearer("$API_BASE/models", token)
            val finalRaw = if (code == 401) {
                val refreshed = getValidAccessToken(refusedToken = token)
                val (c2, r2) = httpGetWithBearer("$API_BASE/models", refreshed)
                if (c2 !in 200..299) return@withContext ModelsFetchResult.Error(explainError(c2, r2))
                r2
            } else if (code !in 200..299) {
                return@withContext ModelsFetchResult.Error(explainError(code, raw))
            } else {
                raw
            }

            val json = JSONObject(finalRaw)
            val modelsArr = json.optJSONArray("models")
            val list = if (modelsArr != null) {
                buildList {
                    for (i in 0 until modelsArr.length()) {
                        val m = modelsArr.optJSONObject(i) ?: continue
                        if (m.optString("visibility") == "list") {
                            val slug = m.optString("slug")
                            if (slug.isNotBlank()) add(slug)
                        }
                    }
                }
            } else {
                val dataArr = json.optJSONArray("data") ?: JSONArray()
                buildList {
                    for (i in 0 until dataArr.length()) {
                        val id = dataArr.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isNotBlank()) add(id)
                    }
                }
            }

            if (list.isEmpty()) ModelsFetchResult.Error("План не вернул список моделей")
            else ModelsFetchResult.Success(list)
        } catch (e: Exception) {
            ModelsFetchResult.Error(e.message ?: "Ошибка загрузки моделей подписки")
        }
    }

    suspend fun generate(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        reasoningEffort: ReasoningEffort,
        imageBase64Jpeg: String? = null
    ): LlmResult = withContext(Dispatchers.IO) {
        try {
            var resolvedModel = model.trim()
            if (resolvedModel.isEmpty()) {
                val fetched = fetchModels()
                if (fetched is ModelsFetchResult.Success) {
                    resolvedModel = pickDefaultModel(fetched.models)
                }
            }
            if (resolvedModel.isEmpty()) {
                return@withContext LlmResult.Error("Выберите модель подписки ChatGPT в настройках")
            }

            val effortStr = reasoningEffort.apiValue
            val body = buildResponsesBody(resolvedModel, systemPrompt, userPrompt, effortStr, imageBase64Jpeg)

            var token = getValidAccessToken()
            var result = streamResponses(token, body)
            if (result is LlmResult.Error && result.message.startsWith("API HTTP 401")) {
                token = getValidAccessToken(refusedToken = token)
                result = streamResponses(token, body)
            }
            // If model rejected reasoning_effort (HTTP 400), retry once without reasoning object
            if (result is LlmResult.Error && effortStr != null && result.message.startsWith("API HTTP 400")) {
                val fallbackBody = buildResponsesBody(resolvedModel, systemPrompt, userPrompt, null, imageBase64Jpeg)
                result = streamResponses(token, fallbackBody)
            }
            result
        } catch (e: Exception) {
            LlmResult.Error(e.message ?: "Ошибка запроса к подписке ChatGPT")
        }
    }

    private fun buildResponsesBody(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        effort: String?,
        imageBase64Jpeg: String?
    ): JSONObject {
        val inputContent: Any = if (!imageBase64Jpeg.isNullOrBlank()) {
            JSONArray().apply {
                put(JSONObject().put("type", "input_text").put("text", userPrompt))
                put(
                    JSONObject()
                        .put("type", "input_image")
                        .put("image_url", "data:image/jpeg;base64,$imageBase64Jpeg")
                        .put("detail", "low")
                )
            }
        } else {
            userPrompt
        }

        return JSONObject()
            .put("model", model)
            .put("instructions", systemPrompt)
            .put("store", false)
            .put("stream", true)
            .put(
                "input",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("content", inputContent)
                )
            )
            .apply {
                if (effort != null) {
                    put("reasoning", JSONObject().put("effort", effort))
                }
            }
    }

    private fun streamResponses(token: String, body: JSONObject): LlmResult {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$API_BASE/responses").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 45_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "text/event-stream, application/json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "Tamada-Android")
                setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                return LlmResult.Error(explainError(code, errBody))
            }

            val out = StringBuilder()
            var completed = false
            conn.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (!line.startsWith("data:")) continue
                    val payload = line.substring(5).trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue
                    val event = try { JSONObject(payload) } catch (_: JSONException) { continue }
                    when (event.optString("type")) {
                        "response.output_text.delta" -> out.append(event.optString("delta"))
                        "response.completed" -> completed = true
                        "response.failed", "error" -> {
                            return LlmResult.Error(explainError(500, event.toString()))
                        }
                    }
                }
            }

            val text = out.toString().trim()
            return if (text.isNotEmpty() && (completed || text.length > 2)) {
                LlmResult.Success(text = text, providerLabel = "ChatGPT Подписка")
            } else {
                LlmResult.Error("Пустой ответ от ChatGPT")
            }
        } catch (e: Exception) {
            return LlmResult.Error(e.message ?: "Ошибка соединения с ChatGPT")
        } finally {
            conn?.disconnect()
        }
    }

    @Synchronized
    private fun getValidAccessToken(refusedToken: String? = null): String {
        val now = saved
        val access = now.optString("access")
        check(access.isNotEmpty()) { "API HTTP 401: войдите в ChatGPT в настройках программы" }
        if (access != refusedToken && System.currentTimeMillis() < now.optLong("until") - 120_000L) {
            return access
        }
        val refreshed = exchangeToken(
            "grant_type" to "refresh_token",
            "client_id" to now.optString("client"),
            "refresh_token" to now.optString("refresh"),
            "resource" to API_BASE
        )
        storeTokens(refreshed)
        return saved.getString("access")
    }

    private fun storeTokens(tokens: JSONObject) {
        val now = saved
            .put("access", tokens.getString("access_token"))
            .put("until", System.currentTimeMillis() + tokens.optLong("expires_in", 3600L) * 1000L)
        tokens.optString("refresh_token").ifEmpty { null }?.let { now.put("refresh", it) }
        tokens.optString("id_token").ifEmpty { null }?.let { now.put("id", it) }
        saved = now
    }

    private fun exchangeToken(vararg fields: Pair<String, String>): JSONObject {
        val (code, text) = httpPostForm("$AUTH_BASE/oauth/token", fields.toList())
        val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
        if (code in 200..299) return json
        val err = json.optString("error").takeIf { !it.startsWith("{") }.orEmpty()
            .ifEmpty { json.optJSONObject("error")?.optString("code").orEmpty() }
        if (fields.first().second == "refresh_token" && err in EXPIRED_ERRORS) {
            saved = saved.apply { listOf("access", "refresh", "until").forEach { remove(it) } }
            error("API HTTP 401: сессия ChatGPT устарела, войдите снова")
        }
        error("API HTTP $code: ChatGPT не подтвердил вход")
    }

    private fun waitForCallback(
        server: ServerSocket,
        expectedState: String,
        isCancelled: () -> Boolean
    ): Map<String, String> {
        server.soTimeout = 1000
        val deadline = System.currentTimeMillis() + 5 * 60_000L
        while (System.currentTimeMillis() < deadline) {
            if (isCancelled()) error("Вход отменён")
            val socket = try { server.accept() } catch (_: SocketTimeoutException) { continue }
            val path = socket.use { s ->
                s.soTimeout = 5000
                val line = try { s.getInputStream().bufferedReader().readLine().orEmpty() } catch (_: IOException) { "" }
                val html = "<meta charset=utf-8><meta name=viewport content='width=device-width'>" +
                    "<body style='font:20px sans-serif;padding:2em;background:#121418;color:#fff'>" +
                    "🎉 Готово! Подписка ChatGPT подключена. Вернитесь в приложение <b>Тамада</b>."
                runCatching {
                    s.getOutputStream().write(
                        "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nConnection: close\r\n\r\n$html"
                            .toByteArray(Charsets.UTF_8)
                    )
                }
                line.split(' ').getOrElse(1) { "" }
            }
            if (path.substringBefore('?') == CALLBACK_PATH) {
                val q = parseQuery(path.substringAfter('?', ""))
                if (q["state"] == expectedState) return q
            }
        }
        error("Время ожидания входа истекло (5 минут)")
    }

    private fun verifyIdToken(jwt: String): JSONObject {
        val parts = jwt.split('.')
        check(parts.size == 3) { "ChatGPT не прислал ID-токен" }
        val decoder = Base64.getUrlDecoder()
        val header = JSONObject(String(decoder.decode(parts[0]), Charsets.UTF_8))
        check(header.optString("alg") == "RS256") { "Неподдерживаемый алгоритм подписи" }
        val jwksUri = JSONObject(httpGet(DISCOVERY_URL)).getString("jwks_uri")
        val keys = JSONObject(httpGet(jwksUri)).getJSONArray("keys")
        val key = (0 until keys.length()).map { keys.getJSONObject(it) }
            .firstOrNull { it.optString("kid") == header.optString("kid") }
            ?: error("Ключ подписи OpenAI не найден")
        val pub = KeyFactory.getInstance("RSA").generatePublic(
            RSAPublicKeySpec(
                BigInteger(1, decoder.decode(key.getString("n"))),
                BigInteger(1, decoder.decode(key.getString("e")))
            )
        )
        val ok = Signature.getInstance("SHA256withRSA").run {
            initVerify(pub)
            update("${parts[0]}.${parts[1]}".toByteArray(Charsets.UTF_8))
            verify(decoder.decode(parts[2]))
        }
        check(ok) { "Подпись ID-токена недействительна" }
        return JSONObject(String(decoder.decode(parts[1]), Charsets.UTF_8))
    }

    private fun pickDefaultModel(models: List<String>): String {
        return listOf("mini", "luna", "terra", "gpt-5", "gpt-4o").firstNotNullOfOrNull { hint ->
            models.firstOrNull { hint in it.lowercase() }
        } ?: models.firstOrNull().orEmpty()
    }

    private fun explainError(code: Int, body: String): String {
        val json = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
        return when ((json.optJSONObject("error") ?: json).optString("code")) {
            "subscription_sharing_usage_limit_exceeded" -> "API HTTP 402: лимит подписки для Тамады исчерпан (см. chatgpt.com/settings/usage)"
            "subscription_sharing_user_not_eligible" -> "API HTTP 403: подписка не разрешает доступ — проверьте chatgpt.com/settings/usage"
            "rate_limit_exceeded" -> "API HTTP 429: слишком много запросов, повторите чуть позже"
            else -> if (code == 401) "API HTTP 401: войдите в ChatGPT заново" else "API HTTP $code: ChatGPT не выполнил запрос"
        }
    }

    private fun httpGet(url: String): String = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 10_000; readTimeout = 20_000
        try { inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } } finally { disconnect() }
    }

    private fun httpGetWithBearer(url: String, token: String): Pair<Int, String> =
        (URL(url).openConnection() as HttpURLConnection).run {
            connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("User-Agent", "Tamada-Android")
            try {
                val c = responseCode
                val s = if (c < 400) inputStream else errorStream
                c to (s?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
            } finally { disconnect() }
        }

    private fun httpPostForm(url: String, fields: List<Pair<String, String>>): Pair<Int, String> =
        (URL(url).openConnection() as HttpURLConnection).run {
            connectTimeout = 10_000; readTimeout = 20_000
            requestMethod = "POST"; doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            try {
                outputStream.use { it.write(encodeForm(fields).toByteArray(Charsets.UTF_8)) }
                val c = responseCode
                val s = if (c < 400) inputStream else errorStream
                c to (s?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
            } finally { disconnect() }
        }

    private fun url64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun randomSecret(): String = url64(ByteArray(48).also(SecureRandom()::nextBytes))
    private fun encodeForm(fields: List<Pair<String, String>>): String =
        fields.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8").replace("+", "%20")}" }

    private fun parseQuery(text: String): Map<String, String> =
        text.split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    companion object {
        const val API_BASE = "https://api.openai.com/v1"
        const val USAGE_URL = "https://chatgpt.com/settings/usage"
        private const val AUTH_BASE = "https://auth.openai.com/api/accounts"
        private const val DISCOVERY_URL = "https://auth.openai.com/.well-known/openid-configuration"
        private const val CALLBACK_PATH = "/auth/callback"
        private const val CALLBACK_PORT = 1455
        private const val SCOPE_USE = "chatgpt.tokens.use.direct"
        private val EXPIRED_ERRORS = setOf(
            "invalid_grant", "invalid_refresh_token", "token_expired",
            "refresh_token_expired", "refresh_token_invalidated", "refresh_token_reused"
        )
    }
}
