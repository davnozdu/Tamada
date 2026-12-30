package ru.tamada.app.telegram

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class TelegramDiscoveredChat(
    val chatId: String,
    val displayName: String,
    val username: String?,
    val isGroup: Boolean
)

data class TelegramIncomingUpdate(
    val updateId: Long,
    val chatId: String,
    val displayName: String,
    val username: String?,
    val isGroup: Boolean,
    val text: String?,
    val photoFileId: String?,
    val voiceFileId: String?,
    val diceValue: Int? = null
)

data class TelegramConfig(
    val botToken: String = "",
    val botUsername: String? = null,
    val groupChatId: String? = null
)

class TelegramConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("tamada_telegram_config", Context.MODE_PRIVATE)

    fun load(): TelegramConfig = TelegramConfig(
        botToken = prefs.getString("bot_token", "") ?: "",
        botUsername = prefs.getString("bot_username", null),
        groupChatId = prefs.getString("group_chat_id", null)
    )

    fun save(config: TelegramConfig) {
        prefs.edit()
            .putString("bot_token", config.botToken)
            .putString("bot_username", config.botUsername)
            .putString("group_chat_id", config.groupChatId)
            .apply()
    }
}

/**
 * Lightweight, dependency-free Telegram Bot API client.
 * Guests simply tap /start in the party bot (or add the bot to a party group),
 * then Tamada discovers their chat_id via getUpdates and can privately DM secret game cards
 * or ping missing guests back to the table.
 */
class TelegramBotClient {

    suspend fun getMe(botToken: String): Result<String> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (token.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Введите токен бота"))
        runCatching {
            val raw = getRequest("https://api.telegram.org/bot$token/getMe")
            val json = JSONObject(raw)
            if (!json.optBoolean("ok", false)) {
                error(json.optString("description", "Ошибка Telegram API"))
            }
            val result = json.getJSONObject("result")
            val username = result.optString("username", "")
            if (username.isNotBlank()) "@$username" else result.optString("first_name", "Бот подключён")
        }
    }

    suspend fun discoverChats(botToken: String): Result<List<TelegramDiscoveredChat>> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (token.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Введите токен бота"))
        runCatching {
            val raw = getRequest("https://api.telegram.org/bot$token/getUpdates?limit=50")
            val json = JSONObject(raw)
            if (!json.optBoolean("ok", false)) {
                error(json.optString("description", "Ошибка getUpdates"))
            }
            val updates = json.optJSONArray("result")
            val found = linkedMapOf<String, TelegramDiscoveredChat>()
            if (updates != null) {
                for (i in 0 until updates.length()) {
                    val upd = updates.optJSONObject(i) ?: continue
                    val msg = upd.optJSONObject("message")
                        ?: upd.optJSONObject("my_chat_member")
                        ?: continue
                    val chat = msg.optJSONObject("chat") ?: continue
                    val id = chat.optLong("id", 0L)
                    if (id == 0L) continue
                    val type = chat.optString("type", "private")
                    val isGroup = type == "group" || type == "supergroup"
                    val title = if (isGroup) {
                        chat.optString("title", "Группа вечера")
                    } else {
                        listOf(
                            chat.optString("first_name", ""),
                            chat.optString("last_name", "")
                        ).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Гость $id" }
                    }
                    val username = chat.optString("username", "").ifBlank { null }
                    found[id.toString()] = TelegramDiscoveredChat(
                        chatId = id.toString(),
                        displayName = title,
                        username = username,
                        isGroup = isGroup
                    )
                }
            }
            found.values.toList()
        }
    }

    suspend fun pollUpdates(botToken: String, offset: Long): Result<List<TelegramIncomingUpdate>> =
        withContext(Dispatchers.IO) {
            val token = botToken.trim()
            if (token.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Введите токен бота"))
            runCatching {
                val url = "https://api.telegram.org/bot$token/getUpdates?offset=$offset&limit=30"
                val raw = getRequest(url)
                val json = JSONObject(raw)
                if (!json.optBoolean("ok", false)) {
                    error(json.optString("description", "Ошибка getUpdates"))
                }
                val arr = json.optJSONArray("result")
                buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val upd = arr.optJSONObject(i) ?: continue
                            val updateId = upd.optLong("update_id", 0L)
                            val msg = upd.optJSONObject("message") ?: continue
                            val chat = msg.optJSONObject("chat") ?: continue
                            val chatId = chat.optLong("id", 0L)
                            if (chatId == 0L) continue
                            val type = chat.optString("type", "private")
                            val isGroup = type == "group" || type == "supergroup"
                            val from = msg.optJSONObject("from") ?: chat
                            val displayName = listOf(
                                from.optString("first_name", ""),
                                from.optString("last_name", "")
                            ).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Гость $chatId" }
                            val username = from.optString("username", "").ifBlank { null }
                            val text = msg.optString("text", "").ifBlank { null }

                            val photos = msg.optJSONArray("photo")
                            val photoFileId = if (photos != null && photos.length() > 0) {
                                photos.optJSONObject(photos.length() - 1)?.optString("file_id", "")?.ifBlank { null }
                            } else null

                            val voiceFileId = msg.optJSONObject("voice")?.optString("file_id", "")?.ifBlank { null }
                            val diceObj = msg.optJSONObject("dice")
                            val diceVal = if (diceObj != null) diceObj.optInt("value", 0).takeIf { it > 0 } else null

                            add(
                                TelegramIncomingUpdate(
                                    updateId = updateId,
                                    chatId = chatId.toString(),
                                    displayName = displayName,
                                    username = username,
                                    isGroup = isGroup,
                                    text = text,
                                    photoFileId = photoFileId,
                                    voiceFileId = voiceFileId,
                                    diceValue = diceVal
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun downloadFile(botToken: String, fileId: String, destFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            val token = botToken.trim()
            runCatching {
                val metaRaw = getRequest("https://api.telegram.org/bot$token/getFile?file_id=$fileId")
                val metaJson = JSONObject(metaRaw)
                if (!metaJson.optBoolean("ok", false)) {
                    error(metaJson.optString("description", "Ошибка getFile"))
                }
                val filePath = metaJson.getJSONObject("result").getString("file_path")
                val fileUrl = "https://api.telegram.org/file/bot$token/$filePath"
                destFile.parentFile?.mkdirs()

                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(fileUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 10_000
                        readTimeout = 20_000
                    }
                    conn.inputStream.use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                } finally {
                    conn?.disconnect()
                }
                destFile
            }
        }

    suspend fun sendMessage(
        botToken: String,
        chatId: String,
        text: String,
        withPartyKeyboard: Boolean = false,
        customKeyboardRows: List<List<String>>? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (token.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Не задан токен бота"))
        if (chatId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Не указан chat_id гостя"))
        runCatching {
            val body = JSONObject().apply {
                put("chat_id", chatId.trim())
                put("text", text)
                if (customKeyboardRows != null) {
                    put("reply_markup", buildCustomKeyboard(customKeyboardRows))
                } else if (withPartyKeyboard) {
                    put("reply_markup", buildPartyReplyKeyboard())
                }
            }
            val raw = postJson("https://api.telegram.org/bot$token/sendMessage", body.toString())
            val json = JSONObject(raw)
            if (!json.optBoolean("ok", false)) {
                error(json.optString("description", "Не удалось отправить сообщение"))
            }
        }
    }

    /**
     * Sends Telegram's native 3D animated dice (🎲 / 🎯 / 🎳 / 🎰) and returns the fair
     * server-generated roll value (1..6 for 🎲). Zero external server required!
     */
    suspend fun sendAnimatedDice(
        botToken: String,
        chatId: String,
        emoji: String = "🎲"
    ): Result<Int> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (token.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Не задан токен бота"))
        runCatching {
            val body = JSONObject().apply {
                put("chat_id", chatId.trim())
                put("emoji", emoji)
                put("reply_markup", buildPartyReplyKeyboard())
            }
            val raw = postJson("https://api.telegram.org/bot$token/sendDice", body.toString())
            val json = JSONObject(raw)
            if (!json.optBoolean("ok", false)) {
                error(json.optString("description", "Не удалось бросить анимированный кубик"))
            }
            json.getJSONObject("result").getJSONObject("dice").getInt("value")
        }
    }

    /**
     * Uploads a local JPEG photo (e.g., from Auto-Photographer) directly to Telegram chat/group.
     */
    suspend fun sendPhoto(
        botToken: String,
        chatId: String,
        photoFile: File,
        caption: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (token.isEmpty() || !photoFile.exists()) {
            return@withContext Result.failure(IllegalArgumentException("Нет токена или фото"))
        }
        runCatching {
            val boundary = "----TamadaPhoto${System.currentTimeMillis()}"
            val url = URL("https://api.telegram.org/bot$token/sendPhoto")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            conn.outputStream.use { out ->
                fun writeField(name: String, value: String) {
                    out.write("--$boundary\r\n".toByteArray())
                    out.write("Content-Disposition: form-data; name=\"$name\"\r\n\r\n".toByteArray())
                    out.write("$value\r\n".toByteArray(Charsets.UTF_8))
                }
                writeField("chat_id", chatId.trim())
                if (caption.isNotBlank()) writeField("caption", caption)
                out.write("--$boundary\r\n".toByteArray())
                out.write("Content-Disposition: form-data; name=\"photo\"; filename=\"${photoFile.name}\"\r\n".toByteArray())
                out.write("Content-Type: image/jpeg\r\n\r\n".toByteArray())
                out.write(photoFile.readBytes())
                out.write("\r\n--$boundary--\r\n".toByteArray())
                out.flush()
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code !in 200..299) error("Telegram sendPhoto HTTP $code")
            Unit
        }
    }

    /**
     * Registers clean Russian bot menu commands directly from the phone.
     */
    suspend fun setRussianBotMenu(botToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (token.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Не задан токен бота"))
        runCatching {
            val cmds = JSONArray().apply {
                put(JSONObject().put("command", "start").put("description", "🎉 Подключиться к празднику и открыть кнопки"))
                put(JSONObject().put("command", "dice").put("description", "🎲 Бросить анимированный кубик"))
                put(JSONObject().put("command", "coin").put("description", "🪙 Подбросить монетку (Орёл / Решка)"))
                put(JSONObject().put("command", "toast").put("description", "🥂 Взять слово и сказать тост"))
            }
            val body = JSONObject().put("commands", cmds).toString()
            postJson("https://api.telegram.org/bot$token/setMyCommands", body)
            Unit
        }
    }

    private fun buildPartyReplyKeyboard(): JSONObject = JSONObject().apply {
        put("resize_keyboard", true)
        put("is_persistent", true)
        put("keyboard", JSONArray().apply {
            put(JSONArray().apply {
                put(JSONObject().put("text", BTN_DICE))
                put(JSONObject().put("text", BTN_COIN))
            })
            put(JSONArray().apply {
                put(JSONObject().put("text", BTN_TOAST))
                put(JSONObject().put("text", BTN_GAME))
            })
            put(JSONArray().apply {
                put(JSONObject().put("text", BTN_PRIVATE_MOD))
                put(JSONObject().put("text", BTN_PRIVATE_GUEST))
            })
            put(JSONArray().apply {
                put(JSONObject().put("text", BTN_MUSIC))
            })
        })
    }

    private fun buildCustomKeyboard(rows: List<List<String>>): JSONObject = JSONObject().apply {
        put("resize_keyboard", true)
        put("one_time_keyboard", true)
        put("keyboard", JSONArray().apply {
            rows.forEach { row ->
                put(JSONArray().apply {
                    row.forEach { label -> put(JSONObject().put("text", label)) }
                })
            }
        })
    }

    companion object {
        const val BTN_DICE = "🎲 Бросить кубик"
        const val BTN_COIN = "🪙 Монетка"
        const val BTN_TOAST = "🥂 Хочу сказать тост!"
        const val BTN_GAME = "🎭 Новая игра"
        const val BTN_PRIVATE_MOD = "🔒 Вопрос модератору"
        const val BTN_PRIVATE_GUEST = "💌 Написать гостю"
        const val BTN_MUSIC = "🎵 Заказать музыку"
        const val BTN_ALL_MODS = "👑 Всем модераторам (кто быстрее ответит)"
        const val BTN_CANCEL = "❌ Отмена"
    }

    private fun getRequest(urlStr: String): String {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 12_000
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            return stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { br -> br.readText() } }.orEmpty()
        } finally {
            conn?.disconnect()
        }
    }

    private fun postJson(urlStr: String, jsonBody: String): String {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 12_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(jsonBody)
                it.flush()
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            return stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { br -> br.readText() } }.orEmpty()
        } finally {
            conn?.disconnect()
        }
    }
}
