package ru.tamada.app.domain

import ru.tamada.ipc.IpcConstants

/**
 * Deterministic Party Director (State Machine + Scheduler + Rich Context Prompt Builder).
 * Feeds the full party scenario (occasion, atmosphere, toast frequency, 18+ boundaries,
 * spicy jokes/profanity rules, custom scenario script, live camera objects & mic vibe)
 * into the LLM so the host stays unobtrusive and context-aware.
 */
class PartyDirector {

    enum class ActionType {
        TOAST,
        GAME_ADULT,
        GAME_KIDS,
        GIFT_TIME,
        OPEN_FLOOR,
        CHECK_IN_QUIET_GUEST,
        PACE_SLOWDOWN_WATER,
        SILENCE_BREAKER
    }

    data class DirectorDecision(
        val actionType: ActionType,
        val targetGuest: Guest?,
        val voiceId: String,
        val preSfxId: String?,
        val postSfxId: String?,
        val llmSystemPrompt: String,
        val llmUserPrompt: String,
        val fallbackLine: String
    )

    fun computePhase(elapsedMinutes: Int, totalMinutes: Int): PartyPhase {
        val ratio = if (totalMinutes <= 0) 0f else elapsedMinutes.toFloat() / totalMinutes.toFloat()
        return when {
            ratio < 0.20f -> PartyPhase.WARMUP
            ratio < 0.55f -> PartyPhase.MAIN_FEAST
            ratio < 0.78f -> PartyPhase.ACTIVE_GAMES
            ratio < 0.92f -> PartyPhase.COOL_DOWN
            else -> PartyPhase.FINALE
        }
    }

    private var soloInitiativeStep: Int = 0
    private var toastInviteCounter: Int = 0
    private val lastToastInvite = mutableMapOf<String, Int>()

    /** Forgets whose turn it was: called when a new party starts. */
    fun startNewParty() {
        soloInitiativeStep = 0
        toastInviteCounter = 0
        lastToastInvite.clear()
    }

    /** Whoever was invited longest ago (or never); among them, whoever has toasted least. */
    fun pickToastGuest(guests: List<Guest>): Guest? {
        val guest = guests
            .filter { it.isPresent && !it.isChild && it.likesToasts && it.mood != GuestMood.AWAY }
            .minWithOrNull(compareBy({ lastToastInvite[it.id] ?: 0 }, { it.toastsCount }))
            ?: return null
        lastToastInvite[guest.id] = ++toastInviteCounter
        return guest
    }

    fun evaluateAutomaticTrigger(
        plan: PartyPlan,
        guests: List<Guest>,
        observation: TableObservation,
        elapsedMinutes: Int,
        secondsSinceLastHostSpeech: Long,
        secondsSinceLastToast: Long,
        soloProfile: SoloProfile = SoloProfile()
    ): DirectorDecision? {
        val sc = plan.scenario
        val isSolo = plan.mode == PartyMode.SOLO_COMPANION || sc.occasion == PartyOccasion.SOLO_EVENING
        val phase = computePhase(elapsedMinutes, plan.durationMinutes)

        // Dedicated Solo Companion Initiative Engine (comfortable 2..20 min interval!)
        if (isSolo) {
            val minCooldownSec = (sc.soloInitiativeMinutes.coerceIn(2, 20)) * 60L
            if (secondsSinceLastHostSpeech < minCooldownSec) return null

            // Optional scheduled toast in solo mode (if user turned toasts ON)
            if (sc.enableToasts && sc.toastIntervalMinutes > 0 && plan.pacingMode != PacingMode.PAUSED) {
                val minSec = sc.toastIntervalMinutes * 60L
                val jitter = if (sc.randomToastInterval) {
                    val bucket = (elapsedMinutes / sc.toastIntervalMinutes.coerceAtLeast(1))
                    1.0f + ((bucket * 37 + 13) % 55) / 100f
                } else 1.0f
                if (secondsSinceLastToast >= (minSec * jitter).toLong()) {
                    return buildDecision(ActionType.TOAST, plan, guests, phase, null, observation, soloProfile)
                }
            }

            if (!sc.soloInitiativeEnabled) return null

            // Gentle, configurable conversation initiative during silence
            if (observation.silenceSeconds >= sc.companionInitiative.silenceTriggerSec) {
                val step = soloInitiativeStep++
                val action = when {
                    sc.soloAskEmotionsAndNews && (step == 0 || step % 3 == 0) -> ActionType.CHECK_IN_QUIET_GUEST
                    sc.soloSuggestGames && step % 3 == 2 -> ActionType.GAME_ADULT
                    sc.soloKeepConversation -> ActionType.SILENCE_BREAKER
                    sc.soloAskEmotionsAndNews -> ActionType.CHECK_IN_QUIET_GUEST
                    else -> return null
                }
                return buildDecision(action, plan, guests, phase, null, observation, soloProfile)
            }
            return null
        }

        // Stay unobtrusive in group mode: never interrupt too frequently
        if (secondsSinceLastHostSpeech < 50) return null

        val activeGuests = guests.filter { it.isPresent }
        // Once the pace is already slowed there is nothing more to announce.
        val tiredGuest = activeGuests
            .firstOrNull { !it.isChild && it.mood == GuestMood.TIRED }
            ?.takeIf { plan.pacingMode == PacingMode.NORMAL }
        // Only check in on quiet guests who are present and welcome attention
        val quietGuest = activeGuests.firstOrNull { it.mood == GuestMood.QUIET && it.likesSpotlight }

        // 1. Safety / pacing check
        if (tiredGuest != null) {
            return buildDecision(ActionType.PACE_SLOWDOWN_WATER, plan, guests, phase, tiredGuest, observation)
        }

        // 2. Awkward silence > 20 seconds -> unobtrusively revive the room
        if (observation.silenceSeconds >= 20) {
            val hasKids = activeGuests.any { it.isChild } || plan.scenario.occasion == PartyOccasion.KIDS_PARTY
            val type = when {
                hasKids && phase == PartyPhase.ACTIVE_GAMES -> ActionType.GAME_KIDS
                quietGuest != null -> ActionType.CHECK_IN_QUIET_GUEST
                else -> ActionType.SILENCE_BREAKER
            }
            val target = if (type == ActionType.GAME_KIDS) activeGuests.filter { it.isChild }.randomOrNull() else quietGuest
            return buildDecision(type, plan, guests, phase, target, observation)
        }

        // 3. Toast schedule driven directly by ScenarioSettings (OFF by default; supports random range)
        if (sc.enableToasts &&
            sc.toastIntervalMinutes > 0 &&
            plan.mode != PartyMode.KIDS &&
            sc.occasion != PartyOccasion.KIDS_PARTY &&
            plan.pacingMode != PacingMode.PAUSED
        ) {
            val minSec = sc.toastIntervalMinutes * 60L
            val jitterFactor = if (sc.randomToastInterval) {
                // Deterministic pseudo-random jitter per toast window between 1.0x and 1.55x min interval
                val bucket = (elapsedMinutes / sc.toastIntervalMinutes.coerceAtLeast(1))
                1.0f + ((bucket * 37 + 13) % 55) / 100f
            } else {
                1.0f
            }
            val paceMultiplier = if (plan.pacingMode == PacingMode.SLOWED || phase == PartyPhase.COOL_DOWN) 1.5f else 1.0f
            val effectiveInterval = (minSec * jitterFactor * paceMultiplier).toLong()
            if (secondsSinceLastToast >= effectiveInterval) {
                // Respect guest boundaries & presence: only pick present adults who welcome toasts
                return buildDecision(ActionType.TOAST, plan, activeGuests, phase, pickToastGuest(activeGuests), observation)
            }
        }

        return null
    }

    fun buildScenarioGenerationPrompt(plan: PartyPlan, guests: List<Guest>): Pair<String, String> {
        val sc = plan.scenario.safeFor(guests)
        val guestNames = if (guests.isEmpty()) "гости ещё не введены" else guests.joinToString(", ") {
            if (it.isChild) "${it.name} (ребёнок)" else "${it.name} (${it.preferredDrink})"
        }
        val system = "Ты опытный и ненавязчивый организатор домашних праздников (Тамада). " +
            "Составь чёткий, живой и короткий поэтапный сценарий вечера на русском языке (5–6 пунктов с таймингом), " +
            "строго соблюдая указанную атмосферу и ограничения 18+."
        val user = buildString {
            appendLine("Длительность: ${plan.durationMinutes / 60} ч.")
            appendLine("Языки компании: ${sc.languages.joinToString(", ") { it.label }}")
            appendLine("Повод/компания: ${sc.occasion.titleRu}")
            appendLine("Атмосфера: ${sc.atmosphere.titleRu}")
            appendLine("Частота тостов: ${sc.toastSummaryRu()}")
            appendLine("Формат 18+: ${if (sc.isAdult18Plus) "ДА" else "НЕТ"}")
            appendLine("Пошлые/пикантные шутки: ${if (sc.allowSpicyJokes) "допускаются" else "строго НЕТ"}")
            appendLine("Крепкое словцо/мат: ${if (sc.allowProfanity) "слегка допускается" else "строго НЕТ"}")
            appendLine("Музыка и танцы: ${if (sc.allowMusicAndDance) "да" else "нет, спокойный формат"}")
            appendLine("Вручение подарков: ${if (sc.hasGifts) "ДА — обязательно выделить время на подарки" else "нет"}")
            if (plan.tableMenuText.isNotBlank()) {
                appendLine("Что на столе (еда и напитки): ${plan.tableMenuText}")
            }
            appendLine("Гости: $guestNames")
            if (sc.customDescription.isNotBlank()) {
                appendLine("Пожелания хозяина: ${sc.customDescription}")
            }
            append("Напиши готовый план вечера по времени (0:00 .. ${plan.durationMinutes / 60}:00) с конкретными идеями игр, тостов и пауз.")
        }
        return system to user
    }

    fun buildFallbackScenarioScript(plan: PartyPlan, guests: List<Guest>): String {
        val sc = plan.scenario.safeFor(guests)
        val hours = (plan.durationMinutes / 60).coerceAtLeast(1)
        if (plan.mode == PartyMode.SOLO_COMPANION || sc.occasion == PartyOccasion.SOLO_EVENING) {
            return buildString {
                appendLine("Уютный вечер вдвоём с собеседником ($hours ч.)")
                appendLine("Тон: тёплый, спокойный, дружеский — без шума и официоза.")
                appendLine()
                appendLine("• 0:00–0:20 Начало: спокойная фоновая музыка, первый тёплый тост за тебя и отличный вечер.")
                appendLine("• 0:20–1:10 Беседа по душам: интересные вопросы про поездки, планы, любимые фильмы и мечты.")
                appendLine("• 1:10–1:45 Лёгкая игра 1-на-1: «Верю — не верю», «Данетки» или «Угадай фильм».")
                append("• Финал: замедляем темп, чай/десерт, доброе напутствие на завтрашний день.")
            }
        }
        val names = if (guests.isEmpty()) "гости" else guests.joinToString(", ") { it.name }
        val toneLine = when {
            sc.isAdult18Plus && sc.allowSpicyJokes -> "Тон: взрослый 18+, с озорным юмором и пикантными вопросами."
            sc.atmosphere == PartyAtmosphere.CALM -> "Тон: тёплый, душевный, без суеты и громких конкурсов."
            sc.atmosphere == PartyAtmosphere.ENERGETIC -> "Тон: драйвовый, с подвижными играми и танцевальными паузами."
            else -> "Тон: радостный, лёгкий и ненавязчивый."
        }
        val icebreaker = if (sc.occasion == PartyOccasion.NEW_GUESTS) {
            "Игра на знакомство «2 правды и 1 вымысел» за 5 минут."
        } else {
            "Блиц «Главное событие года» — по одному короткому воспоминанию от каждого."
        }
        val mainActivity = when (sc.occasion) {
            PartyOccasion.KIDS_PARTY -> "Активная игра «Найди цвет в комнате» и «Замри» с голосом Деда Мороза."
            PartyOccasion.BACHELOR_WILD -> "Весёлые фанты и блиц-шарады + музыкальная пауза."
            PartyOccasion.FAMILY_COZY -> "Спокойная викторина о семье и дружеские шарады без беготни."
            else -> "Застольный «Крокодил» / шарады и музыкальный раунд."
        }
        val danceLine = if (sc.allowMusicAndDance) "Танцевальный блок на 15–20 минут и возврат за стол." else "Спокойный музыкальный фон и перерыв на десерт."

        return buildString {
            appendLine("План вечера ($hours ч.) — ${sc.occasion.titleRu}")
            appendLine("Участники: $names. Тосты: ${sc.toastSummaryRu()}.")
            appendLine(toneLine)
            appendLine()
            appendLine("• 0:00–0:30 Разогрев: приветствие, первый объединяющий тост, $icebreaker")
            appendLine("• 0:30–1:30 Основное застолье: ненавязчивые тосты по графику, отслеживание тишины и настроения.")
            appendLine("• 1:30–2:15 Развлечение: $mainActivity")
            if (sc.hasGifts) {
                appendLine("• 2:15–2:35 🎁 Время подарков: Тамада предлагает желающим вручить подарки и сказать тёплые слова.")
            }
            appendLine("• 2:35–2:50 Смена ритма: $danceLine")
            append("• Финал: замедляем темп, чай/десерт, тёплое пожелание каждому гостю по имени.")
        }
    }

    fun buildDecision(
        actionType: ActionType,
        plan: PartyPlan,
        guests: List<Guest>,
        phase: PartyPhase,
        targetGuest: Guest? = guests.filter { it.isPresent }.randomOrNull(),
        observation: TableObservation = TableObservation(),
        soloProfile: SoloProfile = SoloProfile()
    ): DirectorDecision {
        val sc = plan.scenario.safeFor(guests)
        val presentGuests = guests.filter { it.isPresent }
        val guestListText = if (presentGuests.isEmpty()) {
            "Гости ещё не зарегистрированы"
        } else {
            presentGuests.joinToString("; ") { g ->
                val role = if (g.isChild) "ребёнок" else "взрослый (${g.toastsCount} тостов)"
                val prefs = buildList {
                    add(g.temperament.titleRu)
                    if (!g.drinksAlcohol && !g.isChild) add("НЕ пьёт алкоголь")
                    if (!g.likesToasts && !g.isChild) add("НЕ предлагать тосты")
                    if (!g.likesSpotlight) add("НЕ дёргать в центр внимания")
                    if (g.likesDancing) add("любит танцевать")
                    if (g.characterNote.isNotBlank()) add(g.characterNote.take(60))
                }.joinToString(", ")
                "${g.name} [$role, ${g.mood.labelRu}: $prefs]"
            }
        }

        val isSolo = plan.mode == PartyMode.SOLO_COMPANION || sc.occasion == PartyOccasion.SOLO_EVENING
        val systemPrompt = buildString {
            if (isSolo) {
                append("Ты тёплый, душевный, остроумный друг-собеседник для человека, который сегодня отмечает вечер или праздник один (дома или в поездке). ")
                append("Обращайся мягко на «ты», НИКОГДА не говори «друзья», «гости» или «внимание за стол» — вы сидите уютно вдвоём. ")
                append("Будь искренним, лёгким, поддерживай беседу, без навязчивости и пафоса. ")
                if (soloProfile.name.isNotBlank()) append("Собеседника зовут ${soloProfile.name}. ")
                if (soloProfile.age.isNotBlank()) append("Возраст: ${soloProfile.age}. ")
                if (soloProfile.birthday.isNotBlank()) append("День рождения: ${soloProfile.birthday}. ")
                if (soloProfile.eveningStyle.isNotBlank()) append("Любит проводить вечера так: ${soloProfile.eveningStyle.take(180)}. ")
                if (soloProfile.characterAndTopics.isNotBlank()) append("О себе / характер и интересы: ${soloProfile.characterAndTopics.take(260)}. ")
            } else {
                append("Ты максимально доброжелательный, тактичный и ненавязчивый домашний конференсье (Тамада). ")
                append("Главное правило: комфорт гостей превыше всего — никогда не навязывайся, не заставляй и не смущай тех, кто помечен как «НЕ дёргать» или «НЕ предлагать тосты». ")
            }
            append("Повод: ${sc.occasion.titleRu}. Атмосфера: ${sc.atmosphere.titleRu}. Фаза: ${phase.titleRu}. ")
            append("Ограничения: ")
            append(if (sc.isAdult18Plus) "вечеринка 18+; " else "строго семейный/культурный формат без 18+; ")
            append(if (sc.allowSpicyJokes) "пикантные шутки уместны; " else "никаких пошлых шуток; ")
            append(if (sc.allowProfanity) "лёгкое крепкое словцо допустимо к месту; " else "строго без мата; ")
            append("Гости: $guestListText. ")
            if (plan.tableMenuText.isNotBlank()) {
                append("На столе: ${plan.tableMenuText.take(220)}. ")
            }
            if (sc.hasGifts) {
                append("На празднике запланировано вручение подарков. ")
            }
            if (sc.customDescription.isNotBlank()) {
                append("Контекст от хозяина: ${sc.customDescription.take(240)}. ")
            }
            if (sc.scenarioScript.isNotBlank()) {
                append("Сценарий вечера: ${sc.scenarioScript.take(400)}. ")
            }
            val langs = sc.languages.ifEmpty { listOf(PartyLanguage.RU) }
            if (langs.size > 1) {
                append("ВАЖНО — мультиязычная компания (${langs.joinToString(", ") { it.promptName }})! ")
                append("Озвучивай каждый вопрос, игру или тост коротко по очереди на ВСЕХ этих языках (по 1–2 предложения на каждый язык), чтобы каждый гость всё понял. ")
            } else if (langs.first() != PartyLanguage.RU) {
                append("Отвечай на языке: ${langs.first().promptName}. ")
            }
            append("Говори коротко (2–3 живых предложения), обращайся по именам, не занудствуй.")
        }

        val targetName = targetGuest?.name ?: if (isSolo) "друг" else "друзья"
        val envContext = "Камера: ${observation.summaryText}. Микрофон: ${observation.audioVibeLabel} (тишина ${observation.silenceSeconds}с)."

        return when (actionType) {
            ActionType.TOAST -> DirectorDecision(
                actionType = actionType,
                targetGuest = targetGuest,
                voiceId = IpcConstants.Voices.TAMADA,
                preSfxId = IpcConstants.Sfx.GLASS_CLINK,
                postSfxId = if (isSolo) null else IpcConstants.Sfx.APPLAUSE,
                llmSystemPrompt = systemPrompt,
                llmUserPrompt = if (isSolo) {
                    "Скажи короткий, тёплый и душевный тост для человека, который сегодня отдыхает один (без официоза, как близкий друг, чокаясь вдвоём). $envContext"
                } else {
                    "Придумай короткий тост в стиле вечера и передай слово гостю $targetName. $envContext"
                },
                fallbackLine = if (isSolo) {
                    "Давай чокнемся! За тебя, за спокойную голову и за то, чтобы даже вдали от суеты и шума этот вечер остался в памяти тёплым и по-настоящему твоим."
                } else {
                    "Внимание за стол! $targetName, твоя очередь — поднимаем бокалы за тёплую компанию и отличный вечер. Твой тост!"
                }
            )

            ActionType.GAME_ADULT -> DirectorDecision(
                actionType = actionType,
                targetGuest = targetGuest,
                voiceId = IpcConstants.Voices.TAMADA,
                preSfxId = if (isSolo) null else IpcConstants.Sfx.DRUMROLL,
                postSfxId = null,
                llmSystemPrompt = systemPrompt,
                llmUserPrompt = if (isSolo) {
                    "Мягко предложи сыграть 1-на-1 в один короткий раунд «Верю — не верю» или загадай короткую «Данетку» / загадку про фильм. $envContext"
                } else {
                    "Предложи простую, незатейливую игру или шараду на 2 минуты, чтобы собрать и оживить гостей. Ведущий раунда: $targetName. $envContext"
                },
                fallbackLine = if (isSolo) {
                    "Хочешь, развлечёмся на минутку? Верю или не верю: Эйфелева башня летом становится на 15 сантиметров выше, чем зимой — как думаешь?"
                } else {
                    "Объявляю быструю шараду! $targetName, за 30 секунд без слов покажи «утро первого января», а остальные угадывают. Время пошло!"
                }
            )

            ActionType.GAME_KIDS -> DirectorDecision(
                actionType = actionType,
                targetGuest = targetGuest,
                voiceId = IpcConstants.Voices.DED_MOROZ,
                preSfxId = IpcConstants.Sfx.MAGIC_CHIME,
                postSfxId = IpcConstants.Sfx.APPLAUSE,
                llmSystemPrompt = systemPrompt,
                llmUserPrompt = "В образе доброго Деда Мороза объяви весёлую игру для детей на 2 минуты. Упомяни $targetName. $envContext",
                fallbackLine = "Хо-хо-хо, ребята! $targetName и все-все-все, волшебное задание: за десять секунд найдите в комнате что-нибудь красное и покажите мне в камеру!"
            )

            ActionType.GIFT_TIME -> DirectorDecision(
                actionType = actionType,
                targetGuest = targetGuest,
                voiceId = IpcConstants.Voices.TAMADA,
                preSfxId = IpcConstants.Sfx.MAGIC_CHIME,
                postSfxId = IpcConstants.Sfx.APPLAUSE,
                llmSystemPrompt = systemPrompt,
                llmUserPrompt = "Объяви время для вручения подарков! Спроси гостей, кто хочет первым вручить подарок или сказать тёплое слово. $envContext",
                fallbackLine = "Друзья, наступает самый приятный момент вечера — время подарков! Кто хочет первым вручить свой подарок и сказать пару тёплых слов?"
            )

            ActionType.OPEN_FLOOR -> DirectorDecision(
                actionType = actionType,
                targetGuest = targetGuest,
                voiceId = IpcConstants.Voices.TAMADA,
                preSfxId = IpcConstants.Sfx.BELL,
                postSfxId = null,
                llmSystemPrompt = systemPrompt,
                llmUserPrompt = "Вежливо и ненавязчиво спроси за столом: хочет ли кто-нибудь сейчас сказать свой тост или подарить подарок? $envContext",
                fallbackLine = "Друзья, передаю свободный микрофон! Кто-нибудь хочет сейчас сказать свой тост или подарить подарок? Просто отзовитесь!"
            )

            ActionType.CHECK_IN_QUIET_GUEST -> DirectorDecision(
                actionType = actionType,
                targetGuest = targetGuest,
                voiceId = IpcConstants.Voices.TAMADA,
                preSfxId = if (isSolo) null else IpcConstants.Sfx.BELL,
                postSfxId = null,
                llmSystemPrompt = systemPrompt,
                llmUserPrompt = if (isSolo) {
                    "По-дружески и искренне поинтересуйся, как у собеседника настроение, какие эмоции сегодня, как дела, что нового или интересного произошло в последнее время (если это праздник/ДР — тепло поздравь). $envContext"
                } else {
                    "Гость $targetName давно молчит. Ненавязчиво и тепло вовлеки его в разговор лёгким вопросом. $envContext"
                },
                fallbackLine = if (isSolo) {
                    "Как ты вообще сегодня себя чувствуешь? Расскажи, как настроение и что самого интересного или неожиданного случилось у тебя за последнее время?"
                } else {
                    "$targetName, ты так загадочно молчишь — расскажи за столом, какое событие этого года тебя больше всего удивило?"
                }
            )

            ActionType.PACE_SLOWDOWN_WATER -> DirectorDecision(
                actionType = actionType,
                targetGuest = targetGuest,
                voiceId = IpcConstants.Voices.TAMADA,
                preSfxId = IpcConstants.Sfx.BELL,
                postSfxId = null,
                llmSystemPrompt = systemPrompt,
                llmUserPrompt = "Гости слегка подустали — мягко переключи темп на паузу, закуски, воду или спокойное общение, упомянув $targetName. $envContext",
                fallbackLine = "Включаю режим заботы! На следующие двадцать минут официальная пауза на закуски и стакан воды. $targetName, ты сегодня главный по проверке салатов!"
            )

            ActionType.SILENCE_BREAKER -> DirectorDecision(
                actionType = actionType,
                targetGuest = targetGuest,
                voiceId = IpcConstants.Voices.TAMADA,
                preSfxId = if (isSolo) null else IpcConstants.Sfx.FANFARE,
                postSfxId = null,
                llmSystemPrompt = systemPrompt,
                llmUserPrompt = if (isSolo) {
                    "Вы сидите вдвоём в спокойной паузе. Мягко и по-дружески подкинь интересную тему для разговора или лёгкий вопрос про путешествия, фильмы или мечты. $envContext"
                } else {
                    "За столом повисла пауза или гости начали разбредаться. Ненавязчиво оживи стол коротким вопросом или предложением собраться. $envContext"
                },
                fallbackLine = if (isSolo) {
                    "Хорошо сидим! Слушай, если бы завтра можно было проснуться в любой точке мира — куда бы ты махнул первым делом?"
                } else {
                    "Ого, какая подозрительная тишина! Быстрый вопрос ко всем за столом: какой самый неожиданный подарок вы получали в жизни?"
                }
            )
        }
    }
}
