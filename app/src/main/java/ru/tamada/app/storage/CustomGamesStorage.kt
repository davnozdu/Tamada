package ru.tamada.app.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import ru.tamada.app.domain.GameCard
import ru.tamada.app.domain.GameCategory
import ru.tamada.ipc.IpcConstants
import java.io.File
import java.util.UUID

/**
 * Stores AI-generated offline round packs in filesDir/custom_games.json
 * so users can pre-generate endless rounds before a cruise or trip with no internet!
 */
class CustomGamesStorage(context: Context) {

    private val file = File(context.filesDir, "custom_games.json")

    fun loadAll(): List<GameCard> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val cat = runCatching { GameCategory.valueOf(obj.getString("category")) }
                        .getOrNull() ?: continue
                    add(
                        GameCard(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            category = cat,
                            prompt = obj.getString("prompt"),
                            answerOrHint = obj.optString("answerOrHint", "").ifBlank { null },
                            isAdult18Plus = obj.optBoolean("isAdult18Plus", false),
                            isKidsFriendly = obj.optBoolean("isKidsFriendly", true),
                            preSfxId = obj.optString("preSfxId", IpcConstants.Sfx.DRUMROLL)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun appendCards(newCards: List<GameCard>): List<GameCard> {
        val existing = loadAll()
        val seenPrompts = existing.map { it.prompt.trim().lowercase() }.toMutableSet()
        val uniqueNew = newCards.filter { seenPrompts.add(it.prompt.trim().lowercase()) }
        val merged = existing + uniqueNew
        val arr = JSONArray()
        merged.forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id)
                put("category", c.category.name)
                put("prompt", c.prompt)
                if (c.answerOrHint != null) put("answerOrHint", c.answerOrHint)
                put("isAdult18Plus", c.isAdult18Plus)
                put("isKidsFriendly", c.isKidsFriendly)
                put("preSfxId", c.preSfxId)
            })
        }
        runCatching { file.writeText(arr.toString(2), Charsets.UTF_8) }
        return merged
    }
}
