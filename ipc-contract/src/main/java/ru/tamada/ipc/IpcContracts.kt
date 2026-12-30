package ru.tamada.ipc

import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight, dependency-free JSON DTOs (using built-in android.org.json)
 * so :ipc-contract can be dropped into Skaz and Raya with zero serialization conflicts.
 */

data class SkazSpeakRequest(
    val requestId: String,
    val text: String,
    val voiceId: String = IpcConstants.Voices.TAMADA,
    val preSfxId: String? = null,
    val postSfxId: String? = null,
    val speed: Float = 1.0f,
    val interruptCurrent: Boolean = false
) {
    fun toJson(): String = JSONObject().apply {
        put("requestId", requestId)
        put("text", text)
        put("voiceId", voiceId)
        if (preSfxId != null) put("preSfxId", preSfxId)
        if (postSfxId != null) put("postSfxId", postSfxId)
        put("speed", speed.toDouble())
        put("interruptCurrent", interruptCurrent)
    }.toString()

    companion object {
        fun fromJson(json: String): SkazSpeakRequest {
            val obj = JSONObject(json)
            return SkazSpeakRequest(
                requestId = obj.getString("requestId"),
                text = obj.getString("text"),
                voiceId = obj.optString("voiceId", IpcConstants.Voices.TAMADA),
                preSfxId = obj.optString("preSfxId", "").ifEmpty { null },
                postSfxId = obj.optString("postSfxId", "").ifEmpty { null },
                speed = obj.optDouble("speed", 1.0).toFloat(),
                interruptCurrent = obj.optBoolean("interruptCurrent", false)
            )
        }
    }
}

data class RayaListenConfig(
    val language: String = "ru",
    val enableSpeakerId: Boolean = true,
    val ambientReportIntervalMs: Long = 3000L,
    val wakeWords: List<String> = listOf("тамада", "ведущий")
) {
    fun toJson(): String = JSONObject().apply {
        put("language", language)
        put("enableSpeakerId", enableSpeakerId)
        put("ambientReportIntervalMs", ambientReportIntervalMs)
        put("wakeWords", JSONArray(wakeWords))
    }.toString()

    companion object {
        fun fromJson(json: String): RayaListenConfig {
            val obj = JSONObject(json)
            val arr = obj.optJSONArray("wakeWords")
            val words = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) add(arr.getString(i))
                }
            }
            return RayaListenConfig(
                language = obj.optString("language", "ru"),
                enableSpeakerId = obj.optBoolean("enableSpeakerId", true),
                ambientReportIntervalMs = obj.optLong("ambientReportIntervalMs", 3000L),
                wakeWords = words.ifEmpty { listOf("тамада", "ведущий") }
            )
        }
    }
}

data class RayaTranscriptEvent(
    val text: String,
    val speakerGuestId: String?,
    val speakerName: String?,
    val speakerConfidence: Float,
    val isWakeWordTriggered: Boolean,
    val timestampMs: Long
) {
    fun toJson(): String = JSONObject().apply {
        put("text", text)
        if (speakerGuestId != null) put("speakerGuestId", speakerGuestId)
        if (speakerName != null) put("speakerName", speakerName)
        put("speakerConfidence", speakerConfidence.toDouble())
        put("isWakeWordTriggered", isWakeWordTriggered)
        put("timestampMs", timestampMs)
    }.toString()

    companion object {
        fun fromJson(json: String): RayaTranscriptEvent {
            val obj = JSONObject(json)
            return RayaTranscriptEvent(
                text = obj.getString("text"),
                speakerGuestId = obj.optString("speakerGuestId", "").ifEmpty { null },
                speakerName = obj.optString("speakerName", "").ifEmpty { null },
                speakerConfidence = obj.optDouble("speakerConfidence", 0.0).toFloat(),
                isWakeWordTriggered = obj.optBoolean("isWakeWordTriggered", false),
                timestampMs = obj.optLong("timestampMs", System.currentTimeMillis())
            )
        }
    }
}

data class RayaAmbientStats(
    val silenceSeconds: Int,
    val roomEnergyDb: Float,
    val speechRateDelta: Float,
    val timestampMs: Long
) {
    fun toJson(): String = JSONObject().apply {
        put("silenceSeconds", silenceSeconds)
        put("roomEnergyDb", roomEnergyDb.toDouble())
        put("speechRateDelta", speechRateDelta.toDouble())
        put("timestampMs", timestampMs)
    }.toString()

    companion object {
        fun fromJson(json: String): RayaAmbientStats {
            val obj = JSONObject(json)
            return RayaAmbientStats(
                silenceSeconds = obj.optInt("silenceSeconds", 0),
                roomEnergyDb = obj.optDouble("roomEnergyDb", -40.0).toFloat(),
                speechRateDelta = obj.optDouble("speechRateDelta", 0.0).toFloat(),
                timestampMs = obj.optLong("timestampMs", System.currentTimeMillis())
            )
        }
    }
}

data class RayaLlmRequest(
    val requestId: String,
    val systemPrompt: String,
    val userPrompt: String,
    val maxTokens: Int = 180,
    val temperature: Float = 0.8f
) {
    fun toJson(): String = JSONObject().apply {
        put("requestId", requestId)
        put("systemPrompt", systemPrompt)
        put("userPrompt", userPrompt)
        put("maxTokens", maxTokens)
        put("temperature", temperature.toDouble())
    }.toString()

    companion object {
        fun fromJson(json: String): RayaLlmRequest {
            val obj = JSONObject(json)
            return RayaLlmRequest(
                requestId = obj.getString("requestId"),
                systemPrompt = obj.getString("systemPrompt"),
                userPrompt = obj.getString("userPrompt"),
                maxTokens = obj.optInt("maxTokens", 180),
                temperature = obj.optDouble("temperature", 0.8).toFloat()
            )
        }
    }
}
