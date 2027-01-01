package ru.tamada.app.domain

import java.util.UUID

enum class PartyMode(val titleRu: String) {
    FAMILY("Семейный (взрослые + дети)"),
    ADULT("Взрослая компания"),
    KIDS("Детский праздник"),
    SOLO_COMPANION("Один дома / в поездке (собеседник)")
}

enum class PartyOccasion(val titleRu: String) {
    FAMILY_COZY("Спокойный семейный вечер"),
    OLD_FRIENDS("Встреча старых друзей"),
    NEW_GUESTS("Новые / малознакомые гости"),
    BACHELOR_WILD("Холостяцкая / шумная вечеринка"),
    KIDS_PARTY("Детский праздник"),
    SOLO_EVENING("Уютный вечер наедине (день рождения / поездка)")
}

enum class PartyAtmosphere(val titleRu: String) {
    CALM("Спокойная и душевная"),
    JOYFUL("Радостная и весёлая"),
    ENERGETIC("Драйв, игры и танцы")
}

enum class ToastFrequency(val titleRu: String, val intervalMinutes: Int) {
    NONE("Без тостов", 0),
    RARE("Редко (раз в 30 мин)", 30),
    MODERATE("Умеренно (раз в 18 мин)", 18),
    FREQUENT("Часто (раз в 10 мин)", 10)
}

enum class CompanionInitiative(
    val titleRu: String,
    val defaultMinutes: Int,
    val silenceTriggerSec: Int
) {
    GENTLE("Спокойный (раз в 10–15 мин)", 12, 45),
    BALANCED("Комфортный (раз в 5–7 мин)", 5, 30),
    PROACTIVE("Живой (раз в 2–3 мин)", 2, 20)
}

enum class PartyLanguage(val code: String, val bcp47: String, val label: String, val promptName: String) {
    RU("ru", "ru-RU", "🇷🇺 Русский", "Russian"),
    EN("en", "en-US", "🇬🇧 English", "English"),
    CS("cs", "cs-CZ", "🇨🇿 Čeština", "Czech"),
    DE("de", "de-DE", "🇩🇪 Deutsch", "German"),
    NL("nl", "nl-NL", "🇳🇱 Nederlands", "Dutch")
}

data class SoloProfile(
    val name: String = "",
    val age: String = "",
    val birthday: String = "",
    val eveningStyle: String = "",
    val characterAndTopics: String = ""
)

data class ScenarioSettings(
    val occasion: PartyOccasion = PartyOccasion.OLD_FRIENDS,
    val atmosphere: PartyAtmosphere = PartyAtmosphere.JOYFUL,
    val enableToasts: Boolean = false,
    val toastIntervalMinutes: Int = 20,
    val randomToastInterval: Boolean = true,
    val toastFrequency: ToastFrequency = ToastFrequency.NONE,
    val soloInitiativeEnabled: Boolean = true,
    val soloInitiativeMinutes: Int = 5,
    val companionInitiative: CompanionInitiative = CompanionInitiative.BALANCED,
    val soloAskEmotionsAndNews: Boolean = true,
    val soloKeepConversation: Boolean = true,
    val soloSuggestGames: Boolean = true,
    val languages: List<PartyLanguage> = listOf(PartyLanguage.RU),
    val isAdult18Plus: Boolean = false,
    val allowSpicyJokes: Boolean = false,
    val allowProfanity: Boolean = false,
    val allowMusicAndDance: Boolean = true,
    val hasGifts: Boolean = true,
    val customDescription: String = "",
    val scenarioScript: String = ""
) {
    fun toastSummaryRu(): String = when {
        !enableToasts -> "Без тостов"
        randomToastInterval -> "Случайно (от $toastIntervalMinutes мин)"
        else -> "Раз в $toastIntervalMinutes мин"
    }

    /** The 18+ switches step back while a child is at the table, whatever the host chose for the evening. */
    fun safeFor(guests: List<Guest>): ScenarioSettings =
        if (guests.any { it.isChild && it.isPresent }) {
            copy(isAdult18Plus = false, allowSpicyJokes = false, allowProfanity = false)
        } else {
            this
        }
}

enum class PartyPhase(val titleRu: String) {
    WARMUP("Разогрев и знакомство"),
    MAIN_FEAST("Основное застолье"),
    ACTIVE_GAMES("Игры и конкурсы"),
    COOL_DOWN("Спокойный темп и чай"),
    FINALE("Финал вечера")
}

enum class PacingMode(val titleRu: String) {
    NORMAL("Обычный темп"),
    SLOWED("Замедленный (бережный)"),
    PAUSED("Пауза на тосты")
}

enum class GuestMood(val labelRu: String) {
    ACTIVE("Бодрый"),
    QUIET("Притих"),
    TIRED("Устал / нужна пауза"),
    AWAY("Отошёл от стола")
}

enum class GuestTemperament(
    val titleRu: String,
    val defaultLikesToasts: Boolean,
    val defaultLikesDancing: Boolean,
    val defaultLikesSpotlight: Boolean
) {
    CENTER_OF_ATTENTION("Душа компании", true, true, true),
    BALANCED("По настроению", true, true, true),
    SHY_OBSERVER("Спокойный (не дёргать)", false, false, false)
}

data class DrinkInventoryItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val totalBottles: Int,
    val servingsPerBottle: Int,
    val consumedServings: Int = 0
) {
    val totalServings: Int get() = totalBottles * servingsPerBottle
    val remainingServings: Int get() = (totalServings - consumedServings).coerceAtLeast(0)
}

data class PartyPlan(
    val title: String = "Новогодний вечер",
    val mode: PartyMode = PartyMode.FAMILY,
    val durationMinutes: Int = 180,
    val drinks: List<DrinkInventoryItem> = listOf(
        DrinkInventoryItem(name = "Вино", totalBottles = 5, servingsPerBottle = 5),
        DrinkInventoryItem(name = "Пиво", totalBottles = 3, servingsPerBottle = 2),
        DrinkInventoryItem(name = "Водка", totalBottles = 3, servingsPerBottle = 10)
    ),
    val tableMenuText: String = "",
    val pacingMode: PacingMode = PacingMode.NORMAL,
    val scenario: ScenarioSettings = ScenarioSettings()
)

data class Guest(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val isChild: Boolean = false,
    val isPresent: Boolean = true,
    val isModerator: Boolean = false,
    val isDj: Boolean = false,
    val drinksAlcohol: Boolean = true,
    val preferredDrink: String = "Вино",
    val temperament: GuestTemperament = GuestTemperament.BALANCED,
    val likesToasts: Boolean = true,
    val likesDancing: Boolean = true,
    val likesSpotlight: Boolean = true,
    val characterNote: String = "",
    val toastsCount: Int = 0,
    val mood: GuestMood = GuestMood.ACTIVE,
    val voiceEnrolled: Boolean = false,
    val faceCaptured: Boolean = false,
    val voiceSamplePath: String? = null,
    val facePhotoPath: String? = null,
    val telegramChatId: String? = null,
    val lastSpokeAtMs: Long = System.currentTimeMillis()
)

data class EventCard(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Новогодний вечер",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val plan: PartyPlan = PartyPlan(),
    val guests: List<Guest> = emptyList()
)

data class TableObservation(
    val timestampMs: Long = System.currentTimeMillis(),
    val averageLuminance: Float = 0f,
    val motionScore: Float = 0f,
    val silenceSeconds: Int = 0,
    val roomEnergyDb: Float = -50f,
    val audioVibeLabel: String = "Микрофон готов",
    val summaryText: String = "Ожидание анализа стола..."
)

data class HostFeedItem(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val voiceId: String,
    val preSfxId: String?,
    val text: String,
    val source: String
)
