package ru.tamada.app.ui

import android.app.Application
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.tamada.app.audio.LocalAudioAnalyzer
import ru.tamada.app.audio.LocalAudioMetrics
import ru.tamada.app.domain.DrinkInventoryItem
import ru.tamada.app.domain.GameCard
import ru.tamada.app.domain.GameCategory
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.GuestMood
import ru.tamada.app.domain.GuestTemperament
import ru.tamada.app.domain.HostFeedItem
import ru.tamada.app.domain.PacingMode
import ru.tamada.app.domain.PartyDirector
import ru.tamada.app.domain.PartyGamesCatalog
import ru.tamada.app.domain.PartyMode
import ru.tamada.app.domain.PartyPhase
import ru.tamada.app.domain.PartyPlan
import ru.tamada.app.domain.ScenarioSettings
import ru.tamada.app.domain.TableObservation
import ru.tamada.app.ipc.IpcConnectionState
import ru.tamada.app.ipc.RayaIpcClient
import ru.tamada.app.ipc.SkazIpcClient
import ru.tamada.app.llm.LlmConfig
import ru.tamada.app.llm.LlmConfigStore
import ru.tamada.app.llm.LlmProviderType
import ru.tamada.app.llm.LlmResult
import ru.tamada.app.llm.ModelsFetchResult
import ru.tamada.app.llm.OpenAiCompatibleClient
import ru.tamada.app.llm.ReasoningEffort
import ru.tamada.app.update.AppUpdater
import ru.tamada.app.update.ReleaseInfo
import ru.tamada.app.update.UpdateCheckResult
import ru.tamada.app.vision.LocalNeuralVisionEngine
import ru.tamada.app.vision.LocalVisionMetrics
import java.io.File

sealed interface FloorState {
    data object Idle : FloorState
    data object AskingOpenFloor : FloorState
    data class ConfirmingGuest(val candidateName: String) : FloorState
    data class GuestSpeaking(val guestName: String, val startedAtMs: Long = System.currentTimeMillis()) : FloorState
}

data class TamadaUiState(
    val plan: PartyPlan = PartyPlan(),
    val guests: List<Guest> = emptyList(),
    val isLive: Boolean = false,
    val partyStartedAtMs: Long = 0L,
    val elapsedMinutes: Int = 0,
    val currentPhase: PartyPhase = PartyPhase.WARMUP,
    val observation: TableObservation = TableObservation(),
    val feed: List<HostFeedItem> = emptyList(),
    val skazState: IpcConnectionState = IpcConnectionState.FALLBACK,
    val rayaState: IpcConnectionState = IpcConnectionState.FALLBACK,
    val isSpeaking: Boolean = false,
    val isRecordingSample: Boolean = false,
    val recordingSecondsLeft: Int = 0,
    val dimScreenForTripod: Boolean = false,
    val llmConfig: LlmConfig = LlmConfig(),
    val availableModels: List<String> = emptyList(),
    val isFetchingModels: Boolean = false,
    val llmTestStatus: String? = null,
    val isTestingLlm: Boolean = false,
    val visionAiSummary: String? = null,
    val availableUpdate: ReleaseInfo? = null,
    val updateStatus: String? = null,
    val isCheckingUpdate: Boolean = false,
    val updateDownloadProgress: Int? = null,
    val localVision: LocalVisionMetrics = LocalVisionMetrics(),
    val localAudio: LocalAudioMetrics = LocalAudioMetrics(),
    val benchmarkReport: String? = null,
    val isRunningBenchmark: Boolean = false,
    val isGeneratingScenario: Boolean = false,
    val floorState: FloorState = FloorState.Idle,
    val isMusicPlaying: Boolean = false,
    val selectedGameCategory: GameCategory? = null,
    val activeGameCard: GameCard? = PartyGamesCatalog.allCards.firstOrNull(),
    val showGameAnswer: Boolean = false,
    val isGeneratingGameRound: Boolean = false
)

class TamadaViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val skazClient = SkazIpcClient(appContext)
    private val rayaClient = RayaIpcClient(appContext)
    private val llmConfigStore = LlmConfigStore(appContext)
    private val openAiClient = OpenAiCompatibleClient()
    private val appUpdater = AppUpdater(appContext)
    private val localAudioAnalyzer = LocalAudioAnalyzer()
    private val director = PartyDirector()

    private val _uiState = MutableStateFlow(TamadaUiState(llmConfig = llmConfigStore.load()))
    val uiState: StateFlow<TamadaUiState> = _uiState.asStateFlow()

    private var partyTickerJob: Job? = null
    private var lastHostSpeechAtMs: Long = 0L
    private var lastToastAtMs: Long = 0L
    private var mediaRecorder: MediaRecorder? = null
    private var latestSnapshotBase64: String? = null
    private var isAnalyzingVision: Boolean = false
    private val playedGameCardIds = mutableSetOf<String>()

    init {
        skazClient.connect()
        rayaClient.connect()

        viewModelScope.launch {
            skazClient.connectionState.collect { st ->
                _uiState.update { it.copy(skazState = st) }
            }
        }
        viewModelScope.launch {
            skazClient.isSpeaking.collect { speaking ->
                _uiState.update { it.copy(isSpeaking = speaking) }
                // Echo avoidance + automatic music ducking while Tamada speaks
                localAudioAnalyzer.setPausedForSpeech(speaking)
                if (_uiState.value.isMusicPlaying) {
                    skazClient.setBackgroundMusicVolume(if (speaking) 0.14f else 0.55f)
                }
                if (_uiState.value.isLive) {
                    if (speaking) rayaClient.stopListening() else rayaClient.startListening()
                }
            }
        }
        viewModelScope.launch {
            rayaClient.connectionState.collect { st ->
                _uiState.update { it.copy(rayaState = st) }
            }
        }
        viewModelScope.launch {
            rayaClient.ambientStats.collect { stats ->
                _uiState.update { state ->
                    state.copy(
                        observation = state.observation.copy(
                            silenceSeconds = stats.silenceSeconds,
                            roomEnergyDb = stats.roomEnergyDb
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            rayaClient.transcripts.collect { event ->
                val speakerId = event.speakerGuestId
                if (speakerId != null) {
                    _uiState.update { state ->
                        state.copy(
                            guests = state.guests.map { g ->
                                if (g.id == speakerId) {
                                    g.copy(lastSpokeAtMs = event.timestampMs, mood = GuestMood.ACTIVE)
                                } else {
                                    g
                                }
                            }
                        )
                    }
                }
                if (event.isWakeWordTriggered && _uiState.value.isLive) {
                    triggerAction(PartyDirector.ActionType.SILENCE_BREAKER)
                } else if (_uiState.value.isLive) {
                    handleInteractiveTranscript(event.text, event.speakerName)
                }
            }
        }
    }

    private fun handleInteractiveTranscript(rawText: String, detectedSpeaker: String?) {
        val text = rawText.lowercase()
        when (val fl = _uiState.value.floorState) {
            is FloorState.AskingOpenFloor -> {
                if (text.contains("я ") || text.contains("хочу") || text.contains("тост") || text.contains("подар")) {
                    val candidate = detectedSpeaker ?: _uiState.value.guests.firstOrNull { !it.isChild }?.name ?: "гость"
                    askGuestConfirmation(candidate)
                }
            }
            is FloorState.ConfirmingGuest -> {
                if (text.contains("да") || text.contains("верно") || text.contains("правильно") || text.contains("я")) {
                    confirmGuestFloor(fl.candidateName)
                } else if (text.contains("нет")) {
                    _uiState.update { it.copy(floorState = FloorState.AskingOpenFloor) }
                    speakAndLog(
                        text = "Ой, прошу прощения! Представьтесь, пожалуйста, кто хочет взять слово?",
                        voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                        preSfxId = null,
                        postSfxId = null,
                        source = "Интерактив"
                    )
                }
            }
            is FloorState.GuestSpeaking -> {
                // Predict end of toast from natural Russian closing phrases -> instant glasses clink + applause!
                val closingCue = listOf("ура", "выпьем", "за вас", "за всех", "до дна", "с новым годом", "будем", "за нас", "поднимем")
                if (closingCue.any { text.contains(it) }) {
                    finishGuestFloorAndThank()
                }
            }
            else -> Unit
        }
    }

    fun interruptHostNow() {
        skazClient.stop()
    }

    fun askOpenFloor() {
        _uiState.update { it.copy(floorState = FloorState.AskingOpenFloor) }
        triggerAction(PartyDirector.ActionType.OPEN_FLOOR)
    }

    fun askGuestConfirmation(candidateName: String) {
        _uiState.update { it.copy(floorState = FloorState.ConfirmingGuest(candidateName)) }
        speakAndLog(
            text = "А это вы, $candidateName? Хотите взять слово? Я вас правильно понял?",
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = null,
            postSfxId = null,
            source = "Подтверждение гостя"
        )
    }

    fun confirmGuestFloor(guestName: String) {
        skazClient.stop()
        if (_uiState.value.isMusicPlaying) {
            skazClient.setBackgroundMusicVolume(0.10f)
        }
        _uiState.update { it.copy(floorState = FloorState.GuestSpeaking(guestName)) }
        speakAndLog(
            text = "Отлично, $guestName, слово ваше! Я замолкаю и не перебиваю.",
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = null,
            postSfxId = null,
            source = "Слово гостю"
        )
    }

    fun finishGuestFloorAndThank() {
        val speaking = _uiState.value.floorState as? FloorState.GuestSpeaking ?: return
        val name = speaking.guestName
        // Instant festive accompaniment via Skaz free sound library: clinking glasses + applause/laughter!
        skazClient.playSfx(ru.tamada.ipc.IpcConstants.Sfx.GLASS_CLINK, 0.95f)
        skazClient.playSfxByQuery("clinking wine glasses cheers applause laughter", 0.9f)
        if (_uiState.value.isMusicPlaying) {
            skazClient.setBackgroundMusicVolume(0.55f)
        }
        _uiState.update { state ->
            state.copy(
                floorState = FloorState.Idle,
                guests = state.guests.map { g ->
                    if (g.name.equals(name, ignoreCase = true)) g.copy(toastsCount = g.toastsCount + 1) else g
                }
            )
        }
        speakAndLog(
            text = "Спасибо огромное, $name! Замечательные слова — чокаемся и аплодируем!",
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
            postSfxId = ru.tamada.ipc.IpcConstants.Sfx.LAUGHTER,
            source = "Благодарность + SFX"
        )
    }

    fun triggerSoundEffect(sfxId: String, libraryQuery: String, displayLabel: String) {
        skazClient.playSfx(sfxId, 0.95f)
        skazClient.playSfxByQuery(libraryQuery, 0.9f)
        val item = HostFeedItem(
            voiceId = "sfx",
            preSfxId = sfxId,
            text = "🎵 Звуковой эффект: $displayLabel",
            source = "Skaz SFX"
        )
        _uiState.update { it.copy(feed = listOf(item) + it.feed.take(29)) }
    }

    fun toggleBackgroundMusic() {
        val playing = _uiState.value.isMusicPlaying
        if (playing) {
            skazClient.stopBackgroundMusic()
            _uiState.update { it.copy(isMusicPlaying = false) }
        } else {
            val sc = _uiState.value.plan.scenario
            val moodQuery = when {
                sc.occasion == ru.tamada.app.domain.PartyOccasion.KIDS_PARTY ->
                    ru.tamada.ipc.IpcConstants.MusicMoods.KIDS_FUN
                sc.atmosphere == ru.tamada.app.domain.PartyAtmosphere.CALM ->
                    ru.tamada.ipc.IpcConstants.MusicMoods.COZY_FESTIVE
                sc.atmosphere == ru.tamada.app.domain.PartyAtmosphere.ENERGETIC && sc.allowMusicAndDance ->
                    ru.tamada.ipc.IpcConstants.MusicMoods.DANCE_ENERGY
                else ->
                    ru.tamada.ipc.IpcConstants.MusicMoods.JOYFUL_PARTY
            }
            skazClient.playBackgroundMusic(moodQuery, 0.55f)
            _uiState.update { it.copy(isMusicPlaying = true) }
        }
    }

    fun selectGameCategory(category: GameCategory?) {
        val allow18 = _uiState.value.plan.scenario.isAdult18Plus
        val cards = PartyGamesCatalog.filtered(category, allow18)
        val next = cards.firstOrNull { it.id !in playedGameCardIds } ?: cards.firstOrNull()
        _uiState.update {
            it.copy(
                selectedGameCategory = category,
                activeGameCard = next,
                showGameAnswer = false
            )
        }
    }

    fun nextGameCard() {
        val state = _uiState.value
        state.activeGameCard?.let { playedGameCardIds.add(it.id) }
        val allow18 = state.plan.scenario.isAdult18Plus
        val pool = PartyGamesCatalog.filtered(state.selectedGameCategory, allow18)
        var unplayed = pool.filter { it.id !in playedGameCardIds }
        if (unplayed.isEmpty()) {
            playedGameCardIds.clear()
            unplayed = pool
        }
        val next = unplayed.randomOrNull()
        _uiState.update { it.copy(activeGameCard = next, showGameAnswer = false) }
    }

    fun speakActiveGameCard() {
        val card = _uiState.value.activeGameCard ?: return
        val voice = if (card.category == GameCategory.KIDS_RIDDLES) {
            ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ
        } else {
            ru.tamada.ipc.IpcConstants.Voices.TAMADA
        }
        speakAndLog(
            text = card.prompt,
            voiceId = voice,
            preSfxId = card.preSfxId,
            postSfxId = null,
            source = "Игра: ${card.category.titleRu}"
        )
    }

    fun revealAndSpeakGameAnswer() {
        val card = _uiState.value.activeGameCard ?: return
        val answer = card.answerOrHint ?: return
        _uiState.update { it.copy(showGameAnswer = true) }
        speakAndLog(
            text = answer,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
            postSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
            source = "Ответ: ${card.category.titleRu}"
        )
    }

    fun generateAiGameRound() {
        if (_uiState.value.isGeneratingGameRound) return
        val state = _uiState.value
        val category = state.selectedGameCategory ?: GameCategory.TRUTH_OR_FAKE
        val cfg = state.llmConfig
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingGameRound = true) }
            val sc = state.plan.scenario
            val sys = "Ты доброжелательный ведущий простых застольных игр без беготни и реквизита. " +
                "Формат 18+: ${if (sc.isAdult18Plus) "ДА" else "НЕТ"}. " +
                "Верни строго 2 строки: первая — само задание/вопрос (1–2 предложения), вторая начинается с «Ответ: » (если нужен ответ)."
            val usr = "Придумай один свежий короткий раунд для игры «${category.titleRu}». " +
                "Повод: ${sc.occasion.titleRu}, атмосфера: ${sc.atmosphere.titleRu}."

            val reply: String? = when (cfg.provider) {
                LlmProviderType.RAYA_LOCAL -> rayaClient.generateReply(sys, usr)
                else -> when (val res = openAiClient.generate(cfg, sys, usr, maxTokens = 160)) {
                    is LlmResult.Success -> res.text
                    is LlmResult.Error -> null
                }
            }

            if (reply != null) {
                val parts = reply.split("\n").map { it.trim() }.filter { it.isNotBlank() }
                val promptLine = parts.firstOrNull() ?: reply
                val answerLine = parts.drop(1).joinToString(" ").removePrefix("Ответ:").trim().ifBlank { null }
                val aiCard = GameCard(
                    id = "ai_${System.currentTimeMillis()}",
                    category = category,
                    prompt = promptLine,
                    answerOrHint = answerLine,
                    isAdult18Plus = sc.isAdult18Plus
                )
                _uiState.update {
                    it.copy(
                        isGeneratingGameRound = false,
                        activeGameCard = aiCard,
                        showGameAnswer = false
                    )
                }
            } else {
                _uiState.update { it.copy(isGeneratingGameRound = false) }
                nextGameCard()
            }
        }
    }

    fun startDanceBreak() {
        val dancers = _uiState.value.guests.filter { it.likesDancing }.map { it.name }
        val invite = if (dancers.isNotEmpty()) {
            "Друзья, объявляю танцевальную паузу! ${dancers.joinToString(", ")} — ваш выход, а кто хочет передохнуть за столом, просто наслаждается музыкой!"
        } else {
            "Друзья, пора немного размяться! Включаю танцевальную музыку — танцуем по желанию, без принуждения!"
        }
        skazClient.playBackgroundMusic(ru.tamada.ipc.IpcConstants.MusicMoods.DANCE_ENERGY, 0.7f)
        _uiState.update { it.copy(isMusicPlaying = true) }
        speakAndLog(
            text = invite,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.FANFARE,
            postSfxId = null,
            source = "Танцевальная пауза"
        )
    }

    fun updateTableMenuText(text: String) {
        _uiState.update { it.copy(plan = it.plan.copy(tableMenuText = text)) }
    }

    fun reconnectIpc() {
        skazClient.connect()
        rayaClient.connect()
    }

    fun checkForAppUpdate() {
        if (_uiState.value.isCheckingUpdate) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdate = true, updateStatus = "Проверяем обновления на GitHub...") }
            when (val res = appUpdater.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = res.release,
                            updateStatus = "🆕 Доступна версия ${res.release.tagName}"
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = null,
                            updateStatus = "✅ Установлена актуальная версия (${res.currentVersion})"
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            updateStatus = "⚠️ Не удалось проверить: ${res.message}"
                        )
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val apkUrl = _uiState.value.availableUpdate?.apkDownloadUrl ?: return
        if (_uiState.value.updateDownloadProgress != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(updateDownloadProgress = 0, updateStatus = "Скачиваем обновление...") }
            val result = appUpdater.downloadAndInstall(apkUrl) { pct ->
                _uiState.update { it.copy(updateDownloadProgress = pct) }
            }
            _uiState.update {
                it.copy(
                    updateDownloadProgress = null,
                    updateStatus = if (result.isSuccess) {
                        "📦 Установщик запущен"
                    } else {
                        "❌ Ошибка загрузки: ${result.exceptionOrNull()?.message}"
                    }
                )
            }
        }
    }

    fun selectLlmProvider(provider: LlmProviderType) {
        val current = _uiState.value.llmConfig
        val updated = current.copy(
            provider = provider,
            baseUrl = provider.defaultBaseUrl,
            model = provider.defaultModel
        )
        llmConfigStore.save(updated)
        _uiState.update { it.copy(llmConfig = updated, availableModels = emptyList(), llmTestStatus = null) }
    }

    fun updateReasoningEffort(effort: ReasoningEffort) {
        val updated = _uiState.value.llmConfig.copy(reasoningEffort = effort)
        llmConfigStore.save(updated)
        _uiState.update { it.copy(llmConfig = updated) }
    }

    fun updateCloudVisionEnabled(enabled: Boolean) {
        val updated = _uiState.value.llmConfig.copy(enableCloudVision = enabled)
        llmConfigStore.save(updated)
        _uiState.update { it.copy(llmConfig = updated) }
    }

    fun updateVisionIntervalSeconds(seconds: Int) {
        val updated = _uiState.value.llmConfig.copy(visionIntervalSeconds = seconds.coerceIn(10, 60))
        llmConfigStore.save(updated)
        _uiState.update { it.copy(llmConfig = updated) }
    }

    fun fetchAvailableModels() {
        if (_uiState.value.isFetchingModels) return
        val cfg = _uiState.value.llmConfig
        if (cfg.provider == LlmProviderType.RAYA_LOCAL) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, llmTestStatus = "Загрузка списка моделей...") }
            when (val res = openAiClient.fetchModels(cfg)) {
                is ModelsFetchResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isFetchingModels = false,
                            availableModels = res.models,
                            llmTestStatus = "✅ Загружено моделей: ${res.models.size}"
                        )
                    }
                }
                is ModelsFetchResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isFetchingModels = false,
                            llmTestStatus = "❌ Не удалось загрузить модели: ${res.message}"
                        )
                    }
                }
            }
        }
    }

    fun updateLlmBaseUrl(url: String) {
        val updated = _uiState.value.llmConfig.copy(baseUrl = url)
        llmConfigStore.save(updated)
        _uiState.update { it.copy(llmConfig = updated) }
    }

    fun updateLlmModel(model: String) {
        val updated = _uiState.value.llmConfig.copy(model = model)
        llmConfigStore.save(updated)
        _uiState.update { it.copy(llmConfig = updated) }
    }

    fun updateLlmApiKey(apiKey: String) {
        val updated = _uiState.value.llmConfig.copy(apiKey = apiKey)
        llmConfigStore.save(updated)
        _uiState.update { it.copy(llmConfig = updated) }
    }

    fun testLlmConnection() {
        if (_uiState.value.isTestingLlm) return
        val cfg = _uiState.value.llmConfig
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingLlm = true, llmTestStatus = "Проверка связи...") }
            val status = if (cfg.provider == LlmProviderType.RAYA_LOCAL) {
                val reply = rayaClient.generateReply(
                    systemPrompt = "Ты домашний Тамада.",
                    userPrompt = "Ответь одной короткой фразой: проверка связи."
                )
                if (reply != null) "✅ Рая ответила: $reply" else "⚠️ Сервис Раи не подключён (будет локальный фоллбэк)"
            } else {
                when (val res = openAiClient.generate(
                    config = cfg,
                    systemPrompt = "Ты домашний Тамада. Ответь одним весёлым предложением.",
                    userPrompt = "Проверка связи перед праздником!"
                )) {
                    is LlmResult.Success -> "✅ ${res.providerLabel}: ${res.text}"
                    is LlmResult.Error -> "❌ Ошибка: ${res.message}"
                }
            }
            _uiState.update { it.copy(isTestingLlm = false, llmTestStatus = status) }
        }
    }

    fun updatePartyMode(mode: PartyMode) {
        _uiState.update { it.copy(plan = it.plan.copy(mode = mode)) }
    }

    fun updateScenario(scenario: ScenarioSettings) {
        _uiState.update { it.copy(plan = it.plan.copy(scenario = scenario)) }
    }

    fun generateScenarioScript() {
        if (_uiState.value.isGeneratingScenario) return
        val state = _uiState.value
        val cfg = state.llmConfig
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingScenario = true) }
            val (sys, usr) = director.buildScenarioGenerationPrompt(state.plan, state.guests)
            val generated: String? = when (cfg.provider) {
                LlmProviderType.RAYA_LOCAL -> rayaClient.generateReply(sys, usr)
                else -> {
                    when (val res = openAiClient.generate(
                        config = cfg,
                        systemPrompt = sys,
                        userPrompt = usr,
                        maxTokens = 450,
                        temperature = 0.8
                    )) {
                        is LlmResult.Success -> res.text
                        is LlmResult.Error -> null
                    }
                }
            }
            val script = generated ?: director.buildFallbackScenarioScript(state.plan, state.guests)
            _uiState.update { st ->
                st.copy(
                    isGeneratingScenario = false,
                    plan = st.plan.copy(scenario = st.plan.scenario.copy(scenarioScript = script))
                )
            }
        }
    }

    fun updateDurationHours(hours: Int) {
        val minutes = (hours.coerceIn(1, 8)) * 60
        _uiState.update { it.copy(plan = it.plan.copy(durationMinutes = minutes)) }
    }

    fun updateDrinkBottles(drinkId: String, delta: Int) {
        _uiState.update { state ->
            val updated = state.plan.drinks.map { d ->
                if (d.id == drinkId) d.copy(totalBottles = (d.totalBottles + delta).coerceIn(0, 30)) else d
            }
            state.copy(plan = state.plan.copy(drinks = updated))
        }
    }

    fun addDrinkItem(name: String, bottles: Int, servingsPerBottle: Int = 5) {
        if (name.isBlank()) return
        _uiState.update { state ->
            val list = state.plan.drinks + DrinkInventoryItem(
                name = name.trim(),
                totalBottles = bottles.coerceIn(1, 30),
                servingsPerBottle = servingsPerBottle
            )
            state.copy(plan = state.plan.copy(drinks = list))
        }
    }

    fun setPacingMode(mode: PacingMode) {
        _uiState.update { it.copy(plan = it.plan.copy(pacingMode = mode)) }
    }

    fun toggleTripodDimScreen() {
        _uiState.update { it.copy(dimScreenForTripod = !it.dimScreenForTripod) }
    }

    /**
     * Enrolls a guest on arrival: records a 10-second voice sample and hands its URI to Raya
     * for local speaker embedding extraction.
     */
    fun recordAndAddGuest(
        name: String,
        isChild: Boolean,
        preferredDrink: String,
        temperament: GuestTemperament,
        likesToasts: Boolean,
        likesDancing: Boolean,
        likesSpotlight: Boolean,
        characterNote: String
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || _uiState.value.isRecordingSample) return

        viewModelScope.launch {
            val guest = Guest(
                name = trimmed,
                isChild = isChild,
                preferredDrink = if (isChild) "Сок / лимонад" else preferredDrink,
                temperament = temperament,
                likesToasts = if (isChild) false else likesToasts,
                likesDancing = likesDancing,
                likesSpotlight = likesSpotlight,
                characterNote = characterNote.trim()
            )

            val samplesDir = File(appContext.filesDir, "guest_samples").apply { mkdirs() }
            val audioFile = File(samplesDir, "${guest.id}.m4a")
            var recorded = false

            try {
                val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(appContext)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioSamplingRate(16000)
                recorder.setAudioEncodingBitRate(64000)
                recorder.setOutputFile(audioFile.absolutePath)
                recorder.prepare()
                recorder.start()
                mediaRecorder = recorder

                _uiState.update { it.copy(isRecordingSample = true, recordingSecondsLeft = 10) }
                for (sec in 10 downTo 1) {
                    _uiState.update { it.copy(recordingSecondsLeft = sec) }
                    delay(1000L)
                }
                recorder.stop()
                recorder.release()
                mediaRecorder = null
                recorded = true
            } catch (_: Exception) {
                runCatching { mediaRecorder?.release() }
                mediaRecorder = null
            } finally {
                _uiState.update { it.copy(isRecordingSample = false, recordingSecondsLeft = 0) }
            }

            var enrolledInRaya = false
            if (recorded && audioFile.exists()) {
                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    audioFile
                )
                enrolledInRaya = rayaClient.enrollSpeaker(guest.id, guest.name, uri.toString())
            }

            val finalGuest = guest.copy(
                voiceEnrolled = enrolledInRaya || recorded,
                faceCaptured = true,
                voiceSamplePath = if (recorded) audioFile.absolutePath else null
            )
            _uiState.update { it.copy(guests = it.guests + finalGuest) }
        }
    }

    fun addGuestQuick(
        name: String,
        isChild: Boolean,
        preferredDrink: String,
        temperament: GuestTemperament,
        likesToasts: Boolean,
        likesDancing: Boolean,
        likesSpotlight: Boolean,
        characterNote: String
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val guest = Guest(
            name = trimmed,
            isChild = isChild,
            preferredDrink = if (isChild) "Сок / лимонад" else preferredDrink,
            temperament = temperament,
            likesToasts = if (isChild) false else likesToasts,
            likesDancing = likesDancing,
            likesSpotlight = likesSpotlight,
            characterNote = characterNote.trim()
        )
        _uiState.update { it.copy(guests = it.guests + guest) }
    }

    fun removeGuest(guestId: String) {
        _uiState.update { it.copy(guests = it.guests.filterNot { g -> g.id == guestId }) }
    }

    fun cycleGuestMood(guestId: String) {
        val moods = GuestMood.entries
        _uiState.update { state ->
            state.copy(
                guests = state.guests.map { g ->
                    if (g.id == guestId) {
                        val next = moods[(moods.indexOf(g.mood) + 1) % moods.size]
                        g.copy(mood = next)
                    } else {
                        g
                    }
                }
            )
        }
    }

    fun runNeuralBenchmark() {
        if (_uiState.value.isRunningBenchmark) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningBenchmark = true, benchmarkReport = "Запускаем замер MediaPipe (CPU vs GPU)...") }
            val report = LocalNeuralVisionEngine.runBenchmark(appContext)
            _uiState.update { it.copy(isRunningBenchmark = false, benchmarkReport = report) }
        }
    }

    fun updateVisionMetrics(
        luminance: Float,
        motionScore: Float,
        localVision: LocalVisionMetrics,
        summary: String
    ) {
        _uiState.update { state ->
            val displaySummary = state.visionAiSummary?.let { "$it | $summary" } ?: summary
            state.copy(
                localVision = localVision,
                observation = state.observation.copy(
                    timestampMs = System.currentTimeMillis(),
                    averageLuminance = luminance,
                    motionScore = motionScore,
                    summaryText = displaySummary
                )
            )
        }
    }

    fun onVisionSnapshot(base64Jpeg: String) {
        latestSnapshotBase64 = base64Jpeg
        val state = _uiState.value
        val cfg = state.llmConfig
        if (!state.isLive || !cfg.enableCloudVision || !cfg.provider.supportsVision || isAnalyzingVision) {
            return
        }
        if (cfg.provider == LlmProviderType.RAYA_LOCAL) return
        if (cfg.provider.requiresApiKey && cfg.apiKey.isBlank()) return

        isAnalyzingVision = true
        viewModelScope.launch {
            try {
                val res = openAiClient.generate(
                    config = cfg.copy(reasoningEffort = ReasoningEffort.NONE),
                    systemPrompt = "Ты глаза домашнего Тамады. Опиши кадр со стола за 1 короткое предложение на русском (макс 18 слов): сколько людей видно, их настроение (бодрые/устали/смотрят в телефон), не пустеет ли стол.",
                    userPrompt = "Что сейчас происходит за столом?",
                    imageBase64Jpeg = base64Jpeg,
                    imageDetail = "low",
                    maxTokens = 70,
                    temperature = 0.3
                )
                if (res is LlmResult.Success) {
                    _uiState.update { st ->
                        st.copy(
                            visionAiSummary = res.text,
                            observation = st.observation.copy(summaryText = res.text)
                        )
                    }
                }
            } finally {
                isAnalyzingVision = false
            }
        }
    }

    fun startParty() {
        if (_uiState.value.isLive) return
        val now = System.currentTimeMillis()
        lastHostSpeechAtMs = 0L
        lastToastAtMs = now
        _uiState.update {
            it.copy(
                isLive = true,
                partyStartedAtMs = now,
                elapsedMinutes = 0,
                currentPhase = PartyPhase.WARMUP
            )
        }
        rayaClient.startListening()
        localAudioAnalyzer.start(
            scope = viewModelScope,
            onMetrics = { audio ->
                _uiState.update { st ->
                    val useLocalAudio = st.rayaState != IpcConnectionState.CONNECTED
                    st.copy(
                        localAudio = audio,
                        observation = if (useLocalAudio) {
                            st.observation.copy(
                                silenceSeconds = audio.silenceSeconds,
                                roomEnergyDb = audio.roomEnergyDb,
                                audioVibeLabel = audio.atmosphereLabel
                            )
                        } else {
                            st.observation
                        }
                    )
                }
                // Auto-thank guest if they finished speaking (>6s of silence after >=8s on floor)
                val fl = _uiState.value.floorState
                if (fl is FloorState.GuestSpeaking &&
                    System.currentTimeMillis() - fl.startedAtMs > 8_000L &&
                    audio.silenceSeconds >= 6
                ) {
                    finishGuestFloorAndThank()
                }
            },
            onBargeIn = {
                // Guest started talking over Tamada -> stop speaking immediately without resisting
                skazClient.stop()
            }
        )

        // Welcome line
        val guestNames = _uiState.value.guests.joinToString(", ") { it.name }
        val welcome = if (guestNames.isNotBlank()) {
            "Всем привет! Я ваш Тамада на ближайшие ${_uiState.value.plan.durationMinutes / 60} часа. Рад видеть за столом: $guestNames! Объявляю вечер открытым!"
        } else {
            "Всем привет! Я ваш домашний Тамада. Ставьте меня на штатив, наполняйте бокалы — скучать сегодня не дадим!"
        }
        speakAndLog(
            text = welcome,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.FANFARE,
            postSfxId = null,
            source = "Старт вечера"
        )

        partyTickerJob?.cancel()
        partyTickerJob = viewModelScope.launch {
            while (_uiState.value.isLive) {
                delay(5000L)
                val state = _uiState.value
                // Never interrupt automatically while a guest holds the floor!
                if (state.floorState is FloorState.GuestSpeaking || state.floorState is FloorState.ConfirmingGuest) {
                    continue
                }
                val elapsedMin = ((System.currentTimeMillis() - state.partyStartedAtMs) / 60_000L).toInt()
                val phase = director.computePhase(elapsedMin, state.plan.durationMinutes)
                _uiState.update { it.copy(elapsedMinutes = elapsedMin, currentPhase = phase) }

                val nowMs = System.currentTimeMillis()
                val decision = director.evaluateAutomaticTrigger(
                    plan = state.plan,
                    guests = state.guests,
                    observation = state.observation,
                    elapsedMinutes = elapsedMin,
                    secondsSinceLastHostSpeech = (nowMs - lastHostSpeechAtMs) / 1000L,
                    secondsSinceLastToast = (nowMs - lastToastAtMs) / 1000L
                )
                if (decision != null) {
                    executeDecision(decision)
                }
            }
        }
    }

    fun stopParty() {
        partyTickerJob?.cancel()
        partyTickerJob = null
        localAudioAnalyzer.stop()
        rayaClient.stopListening()
        skazClient.stopBackgroundMusic()
        skazClient.stop()
        _uiState.update { it.copy(isLive = false, dimScreenForTripod = false, isMusicPlaying = false) }
    }

    fun triggerAction(actionType: PartyDirector.ActionType) {
        val state = _uiState.value
        val target = when (actionType) {
            PartyDirector.ActionType.GAME_KIDS ->
                state.guests.filter { it.isChild }.randomOrNull()
                    ?: state.guests.filter { it.likesSpotlight }.randomOrNull()
            PartyDirector.ActionType.TOAST ->
                state.guests.filter { !it.isChild && it.likesToasts }.minByOrNull { it.toastsCount }
            PartyDirector.ActionType.GAME_ADULT,
            PartyDirector.ActionType.CHECK_IN_QUIET_GUEST ->
                state.guests.filter { it.likesSpotlight }.randomOrNull()
            else -> state.guests.filter { it.likesSpotlight }.randomOrNull()
        }
        val decision = director.buildDecision(
            actionType = actionType,
            plan = state.plan,
            guests = state.guests,
            phase = state.currentPhase,
            targetGuest = target,
            observation = state.observation
        )
        viewModelScope.launch {
            executeDecision(decision)
        }
    }

    private suspend fun executeDecision(decision: PartyDirector.DirectorDecision) {
        val cfg = _uiState.value.llmConfig
        var line: String? = null
        var source = "Локальный сценарий"

        if (cfg.provider != LlmProviderType.RAYA_LOCAL) {
            val attachedImage = if (cfg.enableCloudVision && cfg.provider.supportsVision) {
                latestSnapshotBase64
            } else {
                null
            }
            when (val res = openAiClient.generate(
                config = cfg,
                systemPrompt = decision.llmSystemPrompt,
                userPrompt = decision.llmUserPrompt,
                imageBase64Jpeg = attachedImage,
                imageDetail = "low"
            )) {
                is LlmResult.Success -> {
                    line = res.text
                    source = "${res.providerLabel} (${cfg.model.ifBlank { cfg.provider.defaultModel }})"
                }
                is LlmResult.Error -> {
                    // Graceful fallback to Raya local LLM if cloud fails / offline
                    val rayaFallback = rayaClient.generateReply(
                        systemPrompt = decision.llmSystemPrompt,
                        userPrompt = decision.llmUserPrompt
                    )
                    if (rayaFallback != null) {
                        line = rayaFallback
                        source = "Raya LLM (фоллбэк)"
                    }
                }
            }
        } else {
            val rayaReply = rayaClient.generateReply(
                systemPrompt = decision.llmSystemPrompt,
                userPrompt = decision.llmUserPrompt
            )
            if (rayaReply != null) {
                line = rayaReply
                source = "Raya LLM"
            }
        }

        val finalLine = line ?: decision.fallbackLine

        if (decision.actionType == PartyDirector.ActionType.TOAST) {
            lastToastAtMs = System.currentTimeMillis()
            val adultCount = _uiState.value.guests.count { !it.isChild }.coerceAtLeast(1)
            _uiState.update { state ->
                val updatedGuests = state.guests.map { g ->
                    if (!g.isChild && g.mood != GuestMood.AWAY) g.copy(toastsCount = g.toastsCount + 1) else g
                }
                val updatedDrinks = state.plan.drinks.mapIndexed { idx, d ->
                    if (idx == 0) d.copy(consumedServings = d.consumedServings + adultCount) else d
                }
                state.copy(
                    guests = updatedGuests,
                    plan = state.plan.copy(drinks = updatedDrinks)
                )
            }
        } else if (decision.actionType == PartyDirector.ActionType.PACE_SLOWDOWN_WATER) {
            setPacingMode(PacingMode.SLOWED)
        }

        speakAndLog(
            text = finalLine,
            voiceId = decision.voiceId,
            preSfxId = decision.preSfxId,
            postSfxId = decision.postSfxId,
            source = source
        )
    }

    private fun speakAndLog(
        text: String,
        voiceId: String,
        preSfxId: String?,
        postSfxId: String?,
        source: String
    ) {
        lastHostSpeechAtMs = System.currentTimeMillis()
        skazClient.speak(
            text = text,
            voiceId = voiceId,
            preSfxId = preSfxId,
            postSfxId = postSfxId
        )
        val item = HostFeedItem(
            voiceId = voiceId,
            preSfxId = preSfxId,
            text = text,
            source = source
        )
        _uiState.update { it.copy(feed = listOf(item) + it.feed.take(29)) }
    }

    override fun onCleared() {
        super.onCleared()
        partyTickerJob?.cancel()
        localAudioAnalyzer.stop()
        runCatching { mediaRecorder?.release() }
        rayaClient.disconnect()
        skazClient.disconnect()
    }
}
