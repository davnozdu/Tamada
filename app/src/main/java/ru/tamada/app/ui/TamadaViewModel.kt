package ru.tamada.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import java.util.Calendar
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
import ru.tamada.app.audio.CloudMusicDispatcher
import ru.tamada.app.audio.CloudMusicService
import ru.tamada.app.audio.CloudTrackInfo
import ru.tamada.app.audio.LocalAudioAnalyzer
import ru.tamada.app.audio.PlexConfig
import ru.tamada.app.audio.PlexConfigStore
import ru.tamada.app.audio.LocalAudioMetrics
import ru.tamada.app.domain.AnswerVerdict
import ru.tamada.app.domain.BattleshipState
import ru.tamada.app.domain.DrinkInventoryItem
import ru.tamada.app.domain.EventCard
import ru.tamada.app.domain.GameCard
import ru.tamada.app.domain.GameCategory
import ru.tamada.app.domain.GameCompetitionMode
import ru.tamada.app.domain.GameScoreboardState
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.GuestMood
import ru.tamada.app.domain.GuestTemperament
import ru.tamada.app.domain.HostFeedItem
import ru.tamada.app.domain.MusicApprovalTimeoutPolicy
import ru.tamada.app.domain.MusicRequestStyle
import ru.tamada.app.domain.PacingMode
import ru.tamada.app.domain.PartyDirector
import ru.tamada.app.domain.PartyGamesCatalog
import ru.tamada.app.domain.PartyMode
import ru.tamada.app.domain.PartyOscarsGenerator
import ru.tamada.app.domain.PartyPhase
import ru.tamada.app.domain.PartyPlan
import ru.tamada.app.domain.PartyReminder
import ru.tamada.app.domain.PendingMusicRequest
import ru.tamada.app.domain.ReminderTarget
import ru.tamada.app.domain.ScenarioSettings
import ru.tamada.app.domain.SecretMissionsCatalog
import ru.tamada.app.domain.SoloProfile
import ru.tamada.app.domain.TableObservation
import ru.tamada.app.domain.VoiceBattleshipEngine
import ru.tamada.app.vision.AutoPhotographer
import ru.tamada.app.ipc.IpcConnectionState
import ru.tamada.app.ipc.RayaIpcClient
import ru.tamada.app.ipc.SkazIpcClient
import ru.tamada.app.llm.ChatGptSubscriptionClient
import ru.tamada.app.llm.LlmConfig
import ru.tamada.app.llm.LlmConfigStore
import ru.tamada.app.llm.LlmProviderType
import ru.tamada.app.llm.LlmResult
import ru.tamada.app.llm.ModelsFetchResult
import ru.tamada.app.llm.OpenAiCompatibleClient
import ru.tamada.app.llm.ReasoningEffort
import ru.tamada.app.telegram.TelegramBotClient
import ru.tamada.app.telegram.TelegramConfig
import ru.tamada.app.telegram.TelegramConfigStore
import ru.tamada.app.telegram.TelegramDiscoveredChat
import org.json.JSONArray
import org.json.JSONObject
import ru.tamada.app.remote.TamadaBluetoothServer
import ru.tamada.app.remote.TamadaRemoteServer
import ru.tamada.app.storage.CustomGamesStorage
import ru.tamada.app.storage.EventStorage
import ru.tamada.app.storage.KnowledgeSourceManager
import ru.tamada.app.storage.VerifiedFact
import ru.tamada.app.update.AppUpdater
import ru.tamada.app.update.ReleaseInfo
import ru.tamada.app.update.UpdateCheckResult
import ru.tamada.app.vision.LocalNeuralVisionEngine
import ru.tamada.app.vision.LocalVisionMetrics
import java.io.File
import java.security.SecureRandom

sealed interface FloorState {
    data object Idle : FloorState
    data object AskingOpenFloor : FloorState
    data class ConfirmingGuest(val candidateName: String) : FloorState
    data class GuestSpeaking(val guestName: String, val startedAtMs: Long = System.currentTimeMillis()) : FloorState
}

data class TamadaUiState(
    val activeEventId: String = "",
    val eventTitle: String = "Новогодний вечер",
    val savedEvents: List<EventCard> = emptyList(),
    val guestDirectory: List<Guest> = emptyList(),
    val soloProfile: SoloProfile = SoloProfile(),
    val eventStatusMessage: String? = null,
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
    val chatGptSubSignedIn: Boolean = false,
    val chatGptSubEmail: String? = null,
    val isSigningInChatGpt: Boolean = false,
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
    val isGeneratingGameRound: Boolean = false,
    val customOfflineGamesCount: Int = 0,
    val offlinePackStatus: String? = null,
    val useWikipediaFacts: Boolean = true,
    val importedBooks: List<String> = emptyList(),
    val scoreboard: GameScoreboardState = GameScoreboardState(),
    val battleship: BattleshipState = BattleshipState(),
    val telegramConfig: TelegramConfig = TelegramConfig(),
    val telegramStatus: String? = null,
    val discoveredTelegramChats: List<TelegramDiscoveredChat> = emptyList(),
    val isBusyTelegram: Boolean = false,
    val isTelegramOnboardingActive: Boolean = false,
    val telegramLotteryActive: Boolean = false,
    val telegramDiceRolls: Map<String, Int> = emptyMap(),
    val hostRemoteAddress: String? = null,
    val hostBluetoothActive: Boolean = false,
    val cameraZoomRatio: Float = 1f,
    val useFrontCamera: Boolean = false,
    val autoPhotographerEnabled: Boolean = true,
    val capturedPhotosCount: Int = 0,
    val autoRecordToastVideo: Boolean = true,
    val isRecordingToastVideo: Boolean = false,
    val recordedToastVideosCount: Int = 0,
    val autoVolumeEnabled: Boolean = true,
    val secretMissions: Map<String, String> = emptyMap(),
    val reminders: List<PartyReminder> = emptyList(),
    val pendingMusicRequests: List<PendingMusicRequest> = emptyList(),
    val cloudMusicService: CloudMusicService = CloudMusicService.YOUTUBE_MUSIC,
    val musicTimeoutPolicy: MusicApprovalTimeoutPolicy = MusicApprovalTimeoutPolicy.AI_CENSOR_APPROVE_60S,
    val danceLimitMinutes: Int = 15,
    val plexServerUrl: String = "",
    val plexToken: String = "",
    val plexStatus: String? = null,
    val extrasStatus: String? = null
)

class TamadaViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val skazClient = SkazIpcClient(appContext)
    private val rayaClient = RayaIpcClient(appContext)
    private val llmConfigStore = LlmConfigStore(appContext)
    private val openAiClient = OpenAiCompatibleClient()
    private val chatGptSubClient = ChatGptSubscriptionClient(appContext)
    private val telegramConfigStore = TelegramConfigStore(appContext)
    private val telegramClient = TelegramBotClient()
    private val eventStorage = EventStorage(appContext)
    private val customGamesStorage = CustomGamesStorage(appContext)
    private val knowledgeSources = KnowledgeSourceManager(appContext)
    private val autoPhotographer = AutoPhotographer(appContext)
    private val cloudMusic = CloudMusicDispatcher(appContext)
    private val plexConfigStore = PlexConfigStore(appContext)
    private var lastAutoVolumeAdjustMs: Long = 0L
    private val autoProcessingMusicIds = mutableSetOf<Int>()
    private val lastMusicRequestByChatMs = mutableMapOf<String, Long>()
    private val pendingCustomMusicPromptChats = mutableSetOf<String>()
    private var nextMusicRequestId = 1
    private var danceStartedAtMs: Long = 0L
    private val remoteServer = TamadaRemoteServer(appContext)
    private val bluetoothServer = TamadaBluetoothServer(appContext)
    private val appUpdater = AppUpdater(appContext)
    private val localAudioAnalyzer = LocalAudioAnalyzer()
    private val director = PartyDirector()
    private val fairRandom = SecureRandom()

    private val _uiState = MutableStateFlow(loadInitialUiState())

    private fun loadInitialUiState(): TamadaUiState {
        val events = eventStorage.loadAllEvents()
        val activeId = eventStorage.getActiveEventId()
        val activeEvent = events.firstOrNull { it.id == activeId }
            ?: events.firstOrNull()
            ?: EventCard().also { eventStorage.saveEvent(it) }
        val updatedEvents = eventStorage.loadAllEvents()
        return TamadaUiState(
            activeEventId = activeEvent.id,
            eventTitle = activeEvent.title,
            savedEvents = updatedEvents,
            guestDirectory = eventStorage.loadGuestDirectory(),
            soloProfile = eventStorage.loadSoloProfile(),
            customOfflineGamesCount = customGamesStorage.loadAll().size,
            importedBooks = knowledgeSources.listImportedBooks(),
            capturedPhotosCount = autoPhotographer.listPhotos(activeEvent.id).size,
            plan = activeEvent.plan,
            guests = activeEvent.guests,
            llmConfig = llmConfigStore.load(),
            chatGptSubSignedIn = chatGptSubClient.isSignedIn(),
            chatGptSubEmail = chatGptSubClient.accountEmail(),
            telegramConfig = telegramConfigStore.load(),
            plexServerUrl = plexConfigStore.load().serverUrl,
            plexToken = plexConfigStore.load().token
        )
    }

    private fun persistActiveEvent() {
        val st = _uiState.value
        val card = EventCard(
            id = st.activeEventId.ifBlank { java.util.UUID.randomUUID().toString() },
            title = st.eventTitle.ifBlank { "Мероприятие" },
            plan = st.plan,
            guests = st.guests
        )
        eventStorage.saveEvent(card)
        _uiState.update {
            it.copy(
                activeEventId = card.id,
                savedEvents = eventStorage.loadAllEvents(),
                guestDirectory = eventStorage.loadGuestDirectory()
            )
        }
    }
    val uiState: StateFlow<TamadaUiState> = _uiState.asStateFlow()

    private var partyTickerJob: Job? = null
    private var telegramOnboardingJob: Job? = null
    private var chatGptSignInJob: Job? = null
    private var lastTelegramUpdateId: Long = 0L
    private var lastHostSpeechAtMs: Long = 0L
    private var lastToastAtMs: Long = 0L
    private var mediaRecorder: MediaRecorder? = null
    private var latestSnapshotBase64: String? = null
    private var isAnalyzingVision: Boolean = false
    private val playedGameCardIds = mutableSetOf<String>()
    // Maps guest chatId -> target moderator chatId ("ALL" means all moderators) while awaiting private question text
    private val pendingPrivateQuestionTarget = mutableMapOf<String, String>()
    // Maps sender chatId -> "CHOOSE_GUEST" or recipient chatId for guest-to-guest private messages
    private val pendingGuestDmTarget = mutableMapOf<String, String>()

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
        // Voice randomizer commands work anytime in live or games mode!
        if (handleVoiceGameCommand(text, detectedSpeaker)) return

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

    fun startChildPoemRecording() {
        val kids = _uiState.value.guests.filter { it.isChild && it.isPresent }
        if (kids.size == 1) {
            confirmGuestFloor(kids.first().name, isChildPoem = true)
        } else {
            // Multiple kids or no child named yet -> let adult moderator pick who recites!
            _uiState.update {
                it.copy(
                    floorState = FloorState.AskingOpenFloor,
                    extrasStatus = "🎅 Взрослый модератор: выберите ребёнка, кто сейчас читает стих Деду Морозу"
                )
            }
            speakAndLog(
                text = "Ого-го! Кто из ребят хочет прочитать стишок Дедушке Морозу? Выходите смелее!",
                voiceId = ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ,
                preSfxId = ru.tamada.ipc.IpcConstants.Sfx.MAGIC_CHIME,
                postSfxId = null,
                source = "Стих Деду Морозу"
            )
        }
    }

    fun confirmGuestFloor(guestName: String, isChildPoem: Boolean = false) {
        skazClient.stop()
        if (_uiState.value.isMusicPlaying) {
            skazClient.setBackgroundMusicVolume(0.10f)
            cloudMusic.setPlexBackgroundVolume(0.10f)
        }
        val state = _uiState.value
        val matchedGuest = state.guests.firstOrNull { it.name.equals(guestName, ignoreCase = true) }
        val isChild = isChildPoem || matchedGuest?.isChild == true || state.plan.mode == PartyMode.KIDS
        val autoRec = state.autoRecordToastVideo
        _uiState.update {
            it.copy(
                floorState = FloorState.GuestSpeaking(guestName),
                cameraZoomRatio = 2f, // Auto-focus / optical zoom 2x on the speaker!
                isRecordingToastVideo = autoRec,
                extrasStatus = if (autoRec) {
                    if (isChild) "🎅 Запись стишка ($guestName) под присмотром взрослого + зум 2x"
                    else "🎥 Авто-запись видео тоста ($guestName) + зум 2x"
                } else it.extrasStatus
            )
        }
        speakAndLog(
            text = if (isChild) {
                "Ой, молодец, $guestName! Дедушка Мороз внимательно слушает твой стишок — начинай!"
            } else {
                "Отлично, $guestName, слово ваше! Я замолкаю и не перебиваю."
            },
            voiceId = if (isChild) ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ else ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = if (isChild) ru.tamada.ipc.IpcConstants.Sfx.MAGIC_CHIME else null,
            postSfxId = null,
            source = if (isChild) "Стих Деду Морозу" else "Слово гостю"
        )
    }

    fun finishGuestFloorAndThank() {
        val speaking = _uiState.value.floorState as? FloorState.GuestSpeaking ?: return
        val name = speaking.guestName
        val stateNow = _uiState.value
        val matchedGuest = stateNow.guests.firstOrNull { it.name.equals(name, ignoreCase = true) }
        val isChild = matchedGuest?.isChild == true || stateNow.plan.mode == PartyMode.KIDS

        if (isChild) {
            skazClient.playSfx(ru.tamada.ipc.IpcConstants.Sfx.MAGIC_CHIME, 0.95f)
            skazClient.playSfxByQuery("happy kids applause magic chime celebration", 0.9f)
        } else {
            // Instant festive accompaniment via Skaz free sound library: clinking glasses + applause/laughter!
            skazClient.playSfx(ru.tamada.ipc.IpcConstants.Sfx.GLASS_CLINK, 0.95f)
            skazClient.playSfxByQuery("clinking wine glasses cheers applause laughter", 0.9f)
        }
        if (stateNow.isMusicPlaying) {
            skazClient.setBackgroundMusicVolume(0.55f)
            cloudMusic.setPlexBackgroundVolume(0.65f)
        }
        _uiState.update { state ->
            state.copy(
                floorState = FloorState.Idle,
                isRecordingToastVideo = false, // Stop & save video automatically!
                cameraZoomRatio = 1f,          // Return smoothly to wide table view!
                guests = state.guests.map { g ->
                    if (g.name.equals(name, ignoreCase = true)) g.copy(toastsCount = g.toastsCount + 1) else g
                }
            )
        }
        speakAndLog(
            text = if (isChild) {
                "Браво, $name! Какой чудесный стишок! Дедушка Мороз в восторге — держи заслуженные аплодисменты!"
            } else {
                "Спасибо огромное, $name! Замечательные слова — чокаемся и аплодируем!"
            },
            voiceId = if (isChild) ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ else ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
            postSfxId = if (isChild) ru.tamada.ipc.IpcConstants.Sfx.MAGIC_CHIME else ru.tamada.ipc.IpcConstants.Sfx.LAUGHTER,
            source = if (isChild) "Браво от Деда Мороза" else "Благодарность + SFX"
        )
    }

    fun setAutoRecordToastVideo(enabled: Boolean) {
        _uiState.update { it.copy(autoRecordToastVideo = enabled) }
    }

    fun onToastVideoSaved(guestName: String) {
        _uiState.update { st ->
            val next = st.recordedToastVideosCount + 1
            st.copy(
                recordedToastVideosCount = next,
                extrasStatus = "🎥 Видео тоста ($guestName) сохранено в Галерею (Movies/Tamada)! Всего видео: $next"
            )
        }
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
            cloudMusic.stopPlexBackground()
            cloudMusic.pauseExternalCloudPlayer()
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
        val state = _uiState.value
        val allow18 = state.plan.scenario.isAdult18Plus
        val isSolo = state.plan.mode == PartyMode.SOLO_COMPANION ||
            state.plan.scenario.occasion == ru.tamada.app.domain.PartyOccasion.SOLO_EVENING
        val cards = PartyGamesCatalog.filtered(category, allow18, soloOnly = isSolo, extraCards = customGamesStorage.loadAll())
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
        val isSolo = state.plan.mode == PartyMode.SOLO_COMPANION ||
            state.plan.scenario.occasion == ru.tamada.app.domain.PartyOccasion.SOLO_EVENING
        val pool = PartyGamesCatalog.filtered(state.selectedGameCategory, allow18, soloOnly = isSolo, extraCards = customGamesStorage.loadAll())
        var unplayed = pool.filter { it.id !in playedGameCardIds }
        if (unplayed.isEmpty()) {
            playedGameCardIds.clear()
            unplayed = pool
        }
        val next = unplayed.randomOrNull()
        _uiState.update { it.copy(activeGameCard = next, showGameAnswer = false) }
    }

    fun setUseWikipediaFacts(enabled: Boolean) {
        _uiState.update { it.copy(useWikipediaFacts = enabled) }
    }

    fun importKnowledgeBook(uri: Uri) {
        viewModelScope.launch {
            val res = knowledgeSources.importBookFromUri(uri)
            val books = knowledgeSources.listImportedBooks()
            _uiState.update {
                it.copy(
                    importedBooks = books,
                    offlinePackStatus = if (res != null) {
                        "📖 Загружена книга «${res.fileName}» (${res.chunksCount} фрагментов фактов)"
                    } else {
                        "⚠️ Не удалось прочитать файл (поддерживаются .txt и .md в UTF-8)"
                    }
                )
            }
        }
    }

    fun clearKnowledgeBooks() {
        knowledgeSources.clearImportedBooks()
        _uiState.update {
            it.copy(
                importedBooks = emptyList(),
                offlinePackStatus = "🗑 Загруженные книги удалены"
            )
        }
    }

    private fun isFactualCategory(cat: GameCategory): Boolean = cat in setOf(
        GameCategory.TRUTH_OR_FAKE,
        GameCategory.SOLO_TRIVIA,
        GameCategory.THREE_CLUES,
        GameCategory.TWENTY_QUESTIONS,
        GameCategory.TEAM_VS_TEAM,
        GameCategory.DANETKI,
        GameCategory.GUESS_MOVIE
    )

    private suspend fun gatherVerifiedFactsForPrompt(
        category: GameCategory,
        langCode: String,
        useWiki: Boolean
    ): List<VerifiedFact> {
        val out = mutableListOf<VerifiedFact>()
        val bookPassages = knowledgeSources.sampleBookPassages(count = 5)
        out.addAll(bookPassages)
        if (useWiki && isFactualCategory(category)) {
            val wikiFacts = knowledgeSources.fetchWikipediaFacts(langCode = langCode, count = 7)
            out.addAll(wikiFacts)
        }
        return out
    }

    private var offlinePackJob: Job? = null

    fun stopOfflinePackGeneration() {
        offlinePackJob?.cancel()
        offlinePackJob = null
        val saved = customGamesStorage.loadAll().size
        _uiState.update {
            it.copy(
                isGeneratingGameRound = false,
                customOfflineGamesCount = saved,
                offlinePackStatus = "⏹ Остановлено. В офлайн-запасе сохранено: $saved раундов"
            )
        }
    }

    /**
     * Generates a large batch (25 / 50 / 100 rounds) in safe chunks of 20 via the connected LLM
     * and saves after every chunk into custom_games.json for 1-2h flights/cruises with no internet!
     */
    fun generateOfflineRoundsPack(count: Int = 50) {
        if (_uiState.value.isGeneratingGameRound) return
        val category = _uiState.value.selectedGameCategory ?: GameCategory.TRUTH_OR_FAKE
        launchChunkedOfflineGeneration(listOf(category to count))
    }

    /**
     * Generates a full "Flight / Cruise Mega-Pack" (~150+ rounds across all active game categories)
     * in one tap so a small group or solo traveler has hours of offline voice games.
     */
    fun generateFlightCruiseMegaPack() {
        if (_uiState.value.isGeneratingGameRound) return
        val state = _uiState.value
        val isSolo = state.plan.mode == ru.tamada.app.domain.PartyMode.SOLO_COMPANION ||
            state.plan.scenario.occasion == ru.tamada.app.domain.PartyOccasion.SOLO_EVENING
        val allow18 = state.plan.scenario.isAdult18Plus
        val categories = GameCategory.entries.filter { cat ->
            (!isSolo || cat.soloFriendly) &&
                (allow18 || cat != GameCategory.DRINKING_GAMES)
        }
        val plan = categories.map { it to 15 }
        launchChunkedOfflineGeneration(plan)
    }

    private fun launchChunkedOfflineGeneration(plan: List<Pair<GameCategory, Int>>) {
        val totalTarget = plan.sumOf { it.second }.coerceAtLeast(1)
        val state = _uiState.value
        val cfg = state.llmConfig
        val sc = state.plan.scenario
        val langs = sc.languages.ifEmpty { listOf(ru.tamada.app.domain.PartyLanguage.RU) }
        val langNote = if (langs.size > 1) {
            val tags = langs.joinToString(" / ") { "[${it.code.uppercase()}] ..." }
            "МУЛЬТИЯЗЫЧНАЯ КОМПАНИЯ (${langs.joinToString(" + ") { it.promptName }}): " +
                "ОБЯЗАТЕЛЬНО пиши КАЖДЫЙ вопрос И КАЖДЫЙ ответ на ВСЕХ этих языках в формате «$tags | $tags», чтобы все гости понимали и могли отвечать на своём языке! "
        } else {
            "Язык: ${langs.first().promptName}. "
        }

        offlinePackJob?.cancel()
        offlinePackJob = viewModelScope.launch {
            var generatedSoFar = 0
            var firstCard: GameCard? = null
            var anySuccess = false

            _uiState.update {
                it.copy(
                    isGeneratingGameRound = true,
                    offlinePackStatus = "✈️ Готовим офлайн-запас: 0 / $totalTarget..."
                )
            }

            for ((category, targetForCat) in plan) {
                var remaining = targetForCat
                val recentPrompts = mutableListOf<String>()

                while (remaining > 0) {
                    val chunkSize = remaining.coerceAtMost(20)
                    val primaryLangCode = langs.first().code
                    val useWiki = _uiState.value.useWikipediaFacts
                    val needsFacts = isFactualCategory(category) && (useWiki || _uiState.value.importedBooks.isNotEmpty())
                    val verifiedFacts = if (needsFacts) {
                        _uiState.update {
                            it.copy(
                                offlinePackStatus = "📚 Подгружаем проверенные факты (Википедия/книги) для «${category.titleRu}»..."
                            )
                        }
                        gatherVerifiedFactsForPrompt(category, primaryLangCode, useWiki)
                    } else {
                        emptyList()
                    }

                    _uiState.update {
                        it.copy(
                            offlinePackStatus = "✈️ Офлайн-запас: $generatedSoFar / $totalTarget («${category.titleRu}» +$chunkSize)..."
                        )
                    }

                    val avoidHint = if (recentPrompts.isNotEmpty()) {
                        " Не повторяй темы: ${recentPrompts.takeLast(12).joinToString("; ") { it.take(35) }}."
                    } else ""

                    val factsBlock = if (verifiedFacts.isNotEmpty()) {
                        buildString {
                            append("\n\nПРОВЕРЕННЫЕ ИСТОЧНИКИ (используй ТОЛЬКО реальные факты отсюда, НЕ выдумывай несуществующего; для «Правда или фейк» бери реальный факт как ПРАВДУ или аккуратно искажай 1 проверяемую деталь для ФЕЙКА и в ответе указывай источник):\n")
                            verifiedFacts.forEachIndexed { idx, f ->
                                append("${idx + 1}. [${f.source}] ${f.text}\n")
                            }
                        }
                    } else {
                        "\nСтрогое правило: используй только общеизвестные 100% проверенные факты из науки, истории, географии и кино; не выдумывай несуществующих фактов."
                    }

                    val movieHint = if (category == GameCategory.GUESS_MOVIE && langs.size > 1) {
                        " Для «Угадай фильм» в ответе обязательно указывай название фильма на всех языках компании + оригинальное название (например: Крепкий орешек / Die Hard)."
                    } else ""

                    val sys = "Ты генератор карточек для голосовых застольных игр. $langNote" +
                        "Формат 18+: ${if (sc.isAdult18Plus) "ДА" else "НЕТ"}.$movieHint " +
                        "Верни строго $chunkSize разных строк. Каждая строка формата: ВОПРОС | ОТВЕТ (если ответ не нужен, просто ВОПРОС; для фактовых игр укажи источник в скобках). Без нумерации."
                    val usr = "Придумай $chunkSize свежих, простых и увлекательных раундов для игры «${category.titleRu}» " +
                        "(повод: ${sc.occasion.titleRu}).$avoidHint$factsBlock"

                    val reply: String? = when (cfg.provider) {
                        LlmProviderType.RAYA_LOCAL -> rayaClient.generateReply(sys, usr)
                        LlmProviderType.CHATGPT_SUBSCRIPTION -> when (val res = chatGptSubClient.generate(cfg.model, sys, usr, ReasoningEffort.NONE)) {
                            is LlmResult.Success -> res.text
                            is LlmResult.Error -> null
                        }
                        else -> when (val res = openAiClient.generate(cfg, sys, usr, maxTokens = 1600)) {
                            is LlmResult.Success -> res.text
                            is LlmResult.Error -> null
                        }
                    }

                    if (reply == null) {
                        // Network or LLM error — keep everything already saved!
                        val saved = customGamesStorage.loadAll().size
                        _uiState.update {
                            it.copy(
                                isGeneratingGameRound = false,
                                customOfflineGamesCount = saved,
                                offlinePackStatus = if (anySuccess) {
                                    "⚠️ Прервано на $generatedSoFar/$totalTarget, но +$generatedSoFar уже сохранено офлайн (всего: $saved)"
                                } else {
                                    "⚠️ Нет ответа от ИИ — проверьте подключение в ⚙️ Настройках"
                                }
                            )
                        }
                        return@launch
                    }

                    val parsed = reply.lines()
                        .map { it.trim().trimStart('-', '*', '•', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '.', ')').trim() }
                        .filter { it.length > 10 }
                        .map { line ->
                            val parts = line.split("|")
                            GameCard(
                                id = "pack_${System.currentTimeMillis()}_${fairRandom.nextInt(100000)}",
                                category = category,
                                prompt = parts[0].trim(),
                                answerOrHint = parts.getOrNull(1)?.trim()?.ifBlank { null },
                                isAdult18Plus = sc.isAdult18Plus
                            )
                        }

                    if (parsed.isNotEmpty()) {
                        anySuccess = true
                        if (firstCard == null) firstCard = parsed.first()
                        recentPrompts.addAll(parsed.map { it.prompt })
                        val allCustom = customGamesStorage.appendCards(parsed)
                        generatedSoFar += parsed.size
                        _uiState.update {
                            it.copy(
                                customOfflineGamesCount = allCustom.size,
                                offlinePackStatus = "✈️ Офлайн-запас: $generatedSoFar / $totalTarget (сохранено всего: ${allCustom.size})"
                            )
                        }
                    }
                    remaining -= chunkSize
                }
            }

            val finalTotal = customGamesStorage.loadAll().size
            _uiState.update {
                it.copy(
                    isGeneratingGameRound = false,
                    customOfflineGamesCount = finalTotal,
                    activeGameCard = firstCard ?: it.activeGameCard,
                    showGameAnswer = false,
                    offlinePackStatus = "✅ Готово в дорогу! Добавлено +$generatedSoFar раундов (всего в офлайн-запасе: $finalTotal)"
                )
            }
        }
    }

    fun toggleGameLanguage(lang: ru.tamada.app.domain.PartyLanguage) {
        _uiState.update { st ->
            val current = st.plan.scenario.languages.ifEmpty { listOf(ru.tamada.app.domain.PartyLanguage.RU) }
            val updated = if (current.contains(lang)) {
                if (current.size > 1) current - lang else current
            } else {
                current + lang
            }
            st.copy(
                plan = st.plan.copy(
                    scenario = st.plan.scenario.copy(languages = updated)
                )
            )
        }
        persistActiveEvent()
    }

    // === Game Scoreboard (Team vs Phone & Individual Turns) ===

    fun setGameCompetitionMode(mode: GameCompetitionMode) {
        val presentNames = _uiState.value.guests.filter { it.isPresent }.map { it.name }
        _uiState.update { st ->
            val count = st.scoreboard.playerCount.coerceAtLeast(1)
            val players = buildPlayerList(count, presentNames)
            st.copy(
                scoreboard = st.scoreboard.copy(
                    mode = mode,
                    players = players,
                    currentPlayerIndex = 0
                )
            )
        }
    }

    fun setGamePlayerCount(count: Int) {
        val clamped = count.coerceIn(1, 12)
        val presentNames = _uiState.value.guests.filter { it.isPresent }.map { it.name }
        val players = buildPlayerList(clamped, presentNames)
        _uiState.update { st ->
            st.copy(
                scoreboard = st.scoreboard.copy(
                    playerCount = clamped,
                    players = players,
                    currentPlayerIndex = st.scoreboard.currentPlayerIndex.coerceIn(0, (players.size - 1).coerceAtLeast(0))
                )
            )
        }
    }

    fun resetGameScoreboard() {
        val presentNames = _uiState.value.guests.filter { it.isPresent }.map { it.name }
        _uiState.update { st ->
            val players = buildPlayerList(st.scoreboard.playerCount, presentNames)
            st.copy(
                scoreboard = st.scoreboard.copy(
                    players = players,
                    currentPlayerIndex = 0,
                    playerScores = emptyMap(),
                    teamScore = 0,
                    phoneScore = 0,
                    roundsPlayed = 0
                )
            )
        }
    }

    fun announceGameFinalResults() {
        val summary = _uiState.value.scoreboard.buildWinnerAnnouncement()
        speakAndLog(
            text = summary,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.FANFARE,
            postSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
            source = "Итоги игры"
        )
    }

    private fun buildPlayerList(count: Int, guestNames: List<String>): List<String> {
        return List(count.coerceAtLeast(1)) { idx ->
            guestNames.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: "Игрок ${idx + 1}"
        }
    }

    private fun recordGameVerdict(verdict: AnswerVerdict): Boolean {
        var reachedEnd = false
        _uiState.update { st ->
            val sb = st.scoreboard
            val nextRounds = sb.roundsPlayed + 1
            reachedEnd = nextRounds >= sb.targetRounds
            val updatedSb = when (sb.mode) {
                GameCompetitionMode.TEAM_VS_PHONE -> sb.copy(
                    teamScore = if (verdict == AnswerVerdict.CORRECT) sb.teamScore + 1 else sb.teamScore,
                    phoneScore = if (verdict == AnswerVerdict.WRONG) sb.phoneScore + 1 else sb.phoneScore,
                    roundsPlayed = nextRounds
                )
                GameCompetitionMode.INDIVIDUAL_TURNS -> {
                    val active = sb.activePlayerName
                    val updatedScores = sb.playerScores.toMutableMap()
                    if (verdict == AnswerVerdict.CORRECT) {
                        updatedScores[active] = (updatedScores[active] ?: 0) + 1
                    }
                    val nextIdx = if (sb.players.isNotEmpty()) (sb.currentPlayerIndex + 1) % sb.players.size else 0
                    sb.copy(
                        playerScores = updatedScores,
                        currentPlayerIndex = nextIdx,
                        roundsPlayed = nextRounds
                    )
                }
            }
            st.copy(scoreboard = updatedSb)
        }
        return reachedEnd
    }

    // === Voice Battleship 5x5 ===

    fun startNewBattleship() {
        val fresh = VoiceBattleshipEngine.newGame()
        _uiState.update { it.copy(battleship = fresh) }
        speakAndLog(
            text = fresh.lastCommentary,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.BELL,
            postSfxId = null,
            source = "Морской бой"
        )
    }

    fun fireBattleshipAt(row: Int, col: Int) {
        val next = VoiceBattleshipEngine.fireAtAi(_uiState.value.battleship, row, col)
        _uiState.update { it.copy(battleship = next) }
        val sfx = if (next.lastCommentary.contains("ПОПАЛ")) {
            ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE
        } else {
            null
        }
        speakAndLog(
            text = next.lastCommentary,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = sfx,
            postSfxId = null,
            source = "Морской бой"
        )
    }

    fun speakActiveGameCard() {
        val card = _uiState.value.activeGameCard ?: return
        val langs = _uiState.value.plan.scenario.languages.ifEmpty { listOf(ru.tamada.app.domain.PartyLanguage.RU) }
        val sb = _uiState.value.scoreboard
        val turnPrefix = if (sb.mode == GameCompetitionMode.INDIVIDUAL_TURNS) {
            "Отвечает ${sb.activePlayerName}! "
        } else {
            ""
        }
        val voice = if (card.category == GameCategory.KIDS_RIDDLES) {
            ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ
        } else {
            ru.tamada.ipc.IpcConstants.Voices.TAMADA
        }

        // If multilingual party and this built-in card isn't translated yet, translate on-the-fly!
        val needsTranslation = langs.size > 1 && langs.any { l ->
            l != ru.tamada.app.domain.PartyLanguage.RU && !card.prompt.contains("[${l.code.uppercase()}]")
        }
        if (needsTranslation) {
            viewModelScope.launch {
                val translatedPrompt = translateTextToPartyLanguages(card.prompt, langs) ?: card.prompt
                val translatedAnswer = card.answerOrHint?.let { ans ->
                    translateTextToPartyLanguages(ans, langs) ?: ans
                }
                val updated = card.copy(prompt = translatedPrompt, answerOrHint = translatedAnswer)
                _uiState.update { it.copy(activeGameCard = updated) }
                speakAndLog(
                    text = turnPrefix + updated.prompt,
                    voiceId = voice,
                    preSfxId = updated.preSfxId,
                    postSfxId = null,
                    source = "Игра (${langs.joinToString("+") { it.code.uppercase() }})"
                )
            }
            return
        }

        speakAndLog(
            text = turnPrefix + card.prompt,
            voiceId = voice,
            preSfxId = card.preSfxId,
            postSfxId = null,
            source = "Игра: ${card.category.titleRu}"
        )
    }

    fun revealAndSpeakGameAnswer() {
        val card = _uiState.value.activeGameCard ?: return
        val answer = card.answerOrHint ?: return
        val langs = _uiState.value.plan.scenario.languages.ifEmpty { listOf(ru.tamada.app.domain.PartyLanguage.RU) }
        _uiState.update { it.copy(showGameAnswer = true) }

        val needsTranslation = langs.size > 1 && langs.any { l ->
            l != ru.tamada.app.domain.PartyLanguage.RU && !answer.contains("[${l.code.uppercase()}]")
        }
        if (needsTranslation) {
            viewModelScope.launch {
                val translated = translateTextToPartyLanguages(answer, langs) ?: answer
                _uiState.update { st ->
                    st.copy(activeGameCard = st.activeGameCard?.copy(answerOrHint = translated))
                }
                speakAndLog(
                    text = translated,
                    voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                    preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
                    postSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
                    source = "Ответ (${langs.joinToString("+") { it.code.uppercase() }})"
                )
            }
            return
        }

        speakAndLog(
            text = answer,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
            postSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
            source = "Ответ: ${card.category.titleRu}"
        )
    }

    private suspend fun translateTextToPartyLanguages(
        text: String,
        langs: List<ru.tamada.app.domain.PartyLanguage>
    ): String? {
        val cfg = _uiState.value.llmConfig
        val fmt = langs.joinToString(" / ") { "[${it.code.uppercase()}] перевод на ${it.promptName}" }
        val sys = "Ты синхронный переводчик ведущего вечеринки. Верни переданный текст на всех языках компании в одну строку строго в формате: $fmt. Без лишних пояснений."
        return when (cfg.provider) {
            LlmProviderType.RAYA_LOCAL -> rayaClient.generateReply(sys, text)
            LlmProviderType.CHATGPT_SUBSCRIPTION -> when (val res = chatGptSubClient.generate(cfg.model, sys, text, ReasoningEffort.NONE)) {
                is LlmResult.Success -> res.text
                is LlmResult.Error -> null
            }
            else -> when (val res = openAiClient.generate(cfg, sys, text, maxTokens = 260)) {
                is LlmResult.Success -> res.text
                is LlmResult.Error -> null
            }
        }
    }

    fun generateAiGameRound() {
        if (_uiState.value.isGeneratingGameRound) return
        val state = _uiState.value
        val category = state.selectedGameCategory ?: GameCategory.TRUTH_OR_FAKE
        val cfg = state.llmConfig
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingGameRound = true) }
            val sc = state.plan.scenario
            val langs = sc.languages.ifEmpty { listOf(ru.tamada.app.domain.PartyLanguage.RU) }
            val langInstruction = if (langs.size > 1) {
                "Мультиязычная компания (${langs.joinToString(", ") { it.promptName }}): напиши задание коротко на всех этих языках! "
            } else if (langs.first() != ru.tamada.app.domain.PartyLanguage.RU) {
                "Пиши на языке ${langs.first().promptName}. "
            } else {
                ""
            }
            val sys = "Ты доброжелательный ведущий простых застольных игр без беготни и реквизита. " +
                langInstruction +
                "Формат 18+: ${if (sc.isAdult18Plus) "ДА" else "НЕТ"}. " +
                "Верни строго 2 строки: первая — само задание/вопрос (1–2 предложения), вторая начинается с «Ответ: » (если нужен ответ)."
            val usr = "Придумай один свежий короткий раунд для игры «${category.titleRu}». " +
                "Повод: ${sc.occasion.titleRu}, атмосфера: ${sc.atmosphere.titleRu}."

            val reply: String? = when (cfg.provider) {
                LlmProviderType.RAYA_LOCAL -> rayaClient.generateReply(sys, usr)
                LlmProviderType.CHATGPT_SUBSCRIPTION -> when (val res = chatGptSubClient.generate(cfg.model, sys, usr, cfg.reasoningEffort)) {
                    is LlmResult.Success -> res.text
                    is LlmResult.Error -> null
                }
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

    fun rollDice(count: Int = 1) {
        val n = count.coerceIn(1, 2)
        skazClient.playSfxByQuery("rolling dice on wooden table", 0.9f)
        val line = if (n == 1) {
            val d = fairRandom.nextInt(6) + 1
            "Бросаю кубик... Честно выпало $d!"
        } else {
            val d1 = fairRandom.nextInt(6) + 1
            val d2 = fairRandom.nextInt(6) + 1
            val sum = d1 + d2
            if (d1 == d2) {
                "Бросаю два кубика... Ого, дубль! Выпали две $d1, в сумме $sum!"
            } else {
                "Бросаю два кубика... Выпало $d1 и $d2, в сумме $sum!"
            }
        }
        speakAndLog(
            text = line,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
            postSfxId = null,
            source = "Честный бросок"
        )
    }

    fun flipCoin() {
        skazClient.playSfxByQuery("coin flip spin metallic", 0.9f)
        val heads = fairRandom.nextBoolean()
        val line = if (heads) "Подбрасываю монетку... Выпал Орёл!" else "Подбрасываю монетку... Выпала Решка!"
        speakAndLog(
            text = line,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
            postSfxId = null,
            source = "Монетка"
        )
    }

    /**
     * Handles voice commands & spoken game answers (both from Raya STT and the Games mic button).
     */
    fun handleVoiceGameCommand(rawText: String, speakerName: String? = null): Boolean {
        val text = rawText.lowercase().trim()
        if (text.isEmpty()) return false

        // Voice Battleship coordinate firing (e.g., "Б3", "А1", "Д5") when a match is active
        if (_uiState.value.battleship.active && _uiState.value.battleship.winner == null) {
            val coord = VoiceBattleshipEngine.parseCoordinate(text)
            if (coord != null) {
                fireBattleshipAt(coord.first, coord.second)
                return true
            }
        }

        when {
            text.contains("два кубика") || text.contains("2 кубика") || text.contains("кубики") -> {
                rollDice(2)
                return true
            }
            text.contains("кубик") || text.contains("кость") -> {
                rollDice(1)
                return true
            }
            text.contains("монет") || text.contains("орёл") || text.contains("орел") || text.contains("решк") -> {
                flipCoin()
                return true
            }
            text.contains("следующ") || text.contains("дальше") || text.contains("новый вопрос") -> {
                nextGameCard()
                speakActiveGameCard()
                return true
            }
            text.contains("сдаюсь") || text.contains("какой ответ") || text.contains("скажи ответ") -> {
                revealAndSpeakGameAnswer()
                return true
            }
        }
        return false
    }

    fun submitSpokenGameAnswer(
        spokenText: String,
        spokenLang: ru.tamada.app.domain.PartyLanguage? = null
    ) {
        if (handleVoiceGameCommand(spokenText)) return
        val card = _uiState.value.activeGameCard ?: return
        val cfg = _uiState.value.llmConfig
        val langs = _uiState.value.plan.scenario.languages.ifEmpty { listOf(ru.tamada.app.domain.PartyLanguage.RU) }
        _uiState.update { it.copy(showGameAnswer = true) }

        viewModelScope.launch {
            val langReplyInstruction = if (langs.size > 1) {
                "Компания мультиязычная (${langs.joinToString(" + ") { it.promptName }}). " +
                    "Игрок мог ответить на ЛЮБОМ из этих языков (${spokenLang?.promptName ?: "авто"}) — проверь ответ по смыслу независимо от языка! " +
                    "Ответь коротко (1 предложение на каждый язык) на ВСЕХ языках компании: ${langs.joinToString(" / ") { "[${it.code.uppercase()}] ..." }}."
            } else {
                "Ответь за 1–2 живых предложения на языке ${langs.first().promptName}."
            }

            val sys = "Ты доброжелательный, весёлый голосовой ведущий игры «${card.category.titleRu}». " +
                "В САМОМ НАЧАЛЕ ответа поставь строго один тег: [CORRECT] если игрок ответил верно/отлично, [WRONG] если ошибся, или [NEUTRAL] если в игре нет правильного ответа. " +
                "После тега оцени устный ответ игрока: похвали, если угадал, либо мягко с юмором подскажи правильный ответ. " +
                "ВАЖНО: названия фильмов, книг и понятий в разных языках переводятся по-разному (например, «Крепкий орешек» = «Die Hard» = «Smrtonosná past») — засчитывай правильный ответ на ЛЮБОМ языке или в оригинале! " +
                "Также засчитывай интернациональные ответы «Fake» / «Not Fake». $langReplyInstruction"
            val usr = "Задание было: ${card.prompt}\n" +
                "Эталонный ответ/подсказка: ${card.answerOrHint ?: "творческий ответ без жёсткого эталона"}\n" +
                "Игрок ответил голосом (${spokenLang?.code?.uppercase() ?: "AUTO"}): «$spokenText»."

            val rawReply: String? = when (cfg.provider) {
                LlmProviderType.RAYA_LOCAL -> rayaClient.generateReply(sys, usr)
                LlmProviderType.CHATGPT_SUBSCRIPTION -> when (val res = chatGptSubClient.generate(cfg.model, sys, usr, ReasoningEffort.NONE)) {
                    is LlmResult.Success -> res.text
                    is LlmResult.Error -> null
                }
                else -> when (val res = openAiClient.generate(cfg, sys, usr, maxTokens = 220)) {
                    is LlmResult.Success -> res.text
                    is LlmResult.Error -> null
                }
            }

            val (verdict, cleanReply) = if (rawReply != null) {
                val v = when {
                    rawReply.contains("[CORRECT]", ignoreCase = true) -> AnswerVerdict.CORRECT
                    rawReply.contains("[WRONG]", ignoreCase = true) -> AnswerVerdict.WRONG
                    else -> AnswerVerdict.NEUTRAL
                }
                val cleaned = rawReply
                    .replace(Regex("\\[(CORRECT|WRONG|NEUTRAL)]", RegexOption.IGNORE_CASE), "")
                    .trim()
                v to cleaned
            } else {
                evaluateMultilingualOfflineAnswerWithVerdict(spokenText, card)
            }

            val finishedMatch = recordGameVerdict(verdict)
            val scoreNote = when {
                finishedMatch -> "\n\n" + _uiState.value.scoreboard.buildWinnerAnnouncement()
                verdict == AnswerVerdict.CORRECT && _uiState.value.scoreboard.mode == GameCompetitionMode.TEAM_VS_PHONE ->
                    " Очко вашей команде! (${_uiState.value.scoreboard.teamScore}:${_uiState.value.scoreboard.phoneScore})"
                verdict == AnswerVerdict.WRONG && _uiState.value.scoreboard.mode == GameCompetitionMode.TEAM_VS_PHONE ->
                    " Очко телефону! (${_uiState.value.scoreboard.teamScore}:${_uiState.value.scoreboard.phoneScore})"
                else -> ""
            }

            speakAndLog(
                text = cleanReply + scoreNote,
                voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                preSfxId = if (verdict == AnswerVerdict.CORRECT) ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE else null,
                postSfxId = if (finishedMatch) ru.tamada.ipc.IpcConstants.Sfx.FANFARE else null,
                source = "Голосовой ответ (${spokenLang?.code?.uppercase() ?: "AUTO"})"
            )
        }
    }

    private fun evaluateMultilingualOfflineAnswerWithVerdict(
        spokenText: String,
        card: GameCard
    ): Pair<AnswerVerdict, String> {
        val lowSpoken = spokenText.lowercase().trim()
        val ans = card.answerOrHint.orEmpty()
        val lowAns = ans.lowercase()

        // Check "not fake" / "не фейк" BEFORE "fake" / "фейк"!
        val explicitNotFake = listOf("not fake", "не фейк", "geen fake", "kein fake", "není fake")
            .any { lowSpoken.contains(it) }
        val trueWords = listOf("да", "правда", "верю", "верно", "ja", "waar", "klopt", "yes", "true", "ano", "stimmt", "richtig")
        val falseWords = listOf("нет", "ложь", "фейк", "не верю", "nee", "niet waar", "onwaar", "no", "false", "fake", "nein", "falsch", "ne")

        val spokeTrue = explicitNotFake || trueWords.any { lowSpoken.contains(it) }
        val spokeFalse = !explicitNotFake && falseWords.any { lowSpoken.contains(it) }
        val ansFalse = listOf("фейк", "ложь", "niet waar", "onwaar", "false", "fake")
            .any { lowAns.contains(it) } &&
            !listOf("не фейк", "not fake").any { lowAns.contains(it) }
        val ansTrue = !ansFalse && listOf("правда", "waar", "true", "верно", "not fake", "не фейк")
            .any { lowAns.contains(it) }

        return when {
            (spokeTrue && ansTrue) || (spokeFalse && ansFalse) ->
                AnswerVerdict.CORRECT to "🎉 В точку! / Correct! / Precies! «$spokenText» — $ans"
            (spokeTrue && ansFalse) || (spokeFalse && ansTrue) ->
                AnswerVerdict.WRONG to "😄 Почти! / Almost! / Bijna! «$spokenText» — $ans"
            ans.isNotBlank() ->
                AnswerVerdict.NEUTRAL to "Принято («$spokenText»)! $ans"
            else ->
                AnswerVerdict.CORRECT to "Принято! «$spokenText» — отличный ответ!"
        }
    }

    fun startDanceBreak() {
        val dancers = _uiState.value.guests.filter { it.likesDancing }.map { it.name }
        val invite = if (dancers.isNotEmpty()) {
            "Друзья, объявляю танцевальную паузу! ${dancers.joinToString(", ")} — ваш выход, а кто хочет передохнуть за столом, просто наслаждается музыкой!"
        } else {
            "Друзья, пора немного размяться! Включаю танцевальную музыку — танцуем по желанию, без принуждения!"
        }
        danceStartedAtMs = System.currentTimeMillis()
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

    // === Telegram Bot integration ===

    fun updateTelegramBotToken(token: String) {
        val updated = _uiState.value.telegramConfig.copy(botToken = token)
        telegramConfigStore.save(updated)
        _uiState.update { it.copy(telegramConfig = updated) }
    }

    fun verifyTelegramBot() {
        if (_uiState.value.isBusyTelegram) return
        val token = _uiState.value.telegramConfig.botToken
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTelegram = true, telegramStatus = "Проверяем бота...") }
            val res = telegramClient.getMe(token)
            res.onSuccess { username ->
                telegramClient.setRussianBotMenu(token)
                val updated = _uiState.value.telegramConfig.copy(botUsername = username)
                telegramConfigStore.save(updated)
                _uiState.update {
                    it.copy(
                        isBusyTelegram = false,
                        telegramConfig = updated,
                        telegramStatus = "✅ Бот $username готов (меню и кнопки настроены)! Пусть гости нажмут /start"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusyTelegram = false, telegramStatus = "❌ ${err.message}")
                }
            }
        }
    }

    fun discoverTelegramGuests() {
        if (_uiState.value.isBusyTelegram) return
        val token = _uiState.value.telegramConfig.botToken
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTelegram = true, telegramStatus = "Ищем гостей, нажавших /start...") }
            val res = telegramClient.discoverChats(token)
            res.onSuccess { chats ->
                val group = chats.firstOrNull { it.isGroup }
                if (group != null) {
                    val updated = _uiState.value.telegramConfig.copy(groupChatId = group.chatId)
                    telegramConfigStore.save(updated)
                    _uiState.update { it.copy(telegramConfig = updated) }
                }
                _uiState.update {
                    it.copy(
                        isBusyTelegram = false,
                        discoveredTelegramChats = chats,
                        telegramStatus = if (chats.isEmpty()) {
                            "Пока никого не найдено — пусть гости отправят /start боту"
                        } else {
                            "✅ Найдено чатов: ${chats.size}"
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusyTelegram = false, telegramStatus = "❌ ${err.message}")
                }
            }
        }
    }

    fun bindTelegramChatToGuest(chat: TelegramDiscoveredChat) {
        if (chat.isGroup) {
            val updated = _uiState.value.telegramConfig.copy(groupChatId = chat.chatId)
            telegramConfigStore.save(updated)
            _uiState.update {
                it.copy(telegramConfig = updated, telegramStatus = "✅ Группа «${chat.displayName}» привязана")
            }
            return
        }
        val existing = _uiState.value.guests.firstOrNull {
            it.name.equals(chat.displayName.substringBefore(" "), ignoreCase = true) ||
                it.telegramChatId == chat.chatId
        }
        if (existing != null) {
            _uiState.update { st ->
                st.copy(
                    guests = st.guests.map { g ->
                        if (g.id == existing.id) g.copy(telegramChatId = chat.chatId) else g
                    },
                    telegramStatus = "✅ Telegram привязан к гостю ${existing.name}"
                )
            }
        } else {
            val newGuest = Guest(
                name = chat.displayName.substringBefore(" ").ifBlank { chat.displayName },
                telegramChatId = chat.chatId
            )
            _uiState.update { st ->
                st.copy(
                    guests = st.guests + newGuest,
                    telegramStatus = "✅ Гость ${newGuest.name} добавлен с Telegram"
                )
            }
        }
    }

    fun callGuestToTableViaTelegram(guest: Guest) {
        val chatId = guest.telegramChatId ?: return
        val token = _uiState.value.telegramConfig.botToken
        viewModelScope.launch {
            val msg = "👋 ${guest.name}, Тамада на связи! Возвращайся к столу — мы тебя ждём, сейчас будет весело!"
            val res = telegramClient.sendMessage(token, chatId, msg)
            val status = if (res.isSuccess) "✈️ Позвали ${guest.name} в Telegram!" else "❌ ${res.exceptionOrNull()?.message}"
            _uiState.update { it.copy(telegramStatus = status) }
            val feedItem = HostFeedItem(
                voiceId = "telegram",
                preSfxId = null,
                text = "✈️ Отправлено в Telegram (${guest.name}): «Возвращайся к столу!»",
                source = "Telegram Bot"
            )
            _uiState.update { it.copy(feed = listOf(feedItem) + it.feed.take(29)) }
        }
    }

    fun sendSecretGameCardToGuest(guest: Guest) {
        val chatId = guest.telegramChatId ?: return
        val card = _uiState.value.activeGameCard ?: return
        val token = _uiState.value.telegramConfig.botToken
        viewModelScope.launch {
            val msg = "🤫 Секретное задание от Тамады (${card.category.titleRu}):\n\n${card.prompt}\n\nНикому не показывай экран!"
            val res = telegramClient.sendMessage(token, chatId, msg)
            val status = if (res.isSuccess) {
                "🤫 Секретная карточка отправлена в личку ${guest.name}!"
            } else {
                "❌ ${res.exceptionOrNull()?.message}"
            }
            _uiState.update { it.copy(telegramStatus = status) }
            if (res.isSuccess) {
                speakAndLog(
                    text = "${guest.name}, я отправил твоё секретное задание тебе в Telegram! Загляни в телефон — остальные не подглядывают!",
                    voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                    preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
                    postSfxId = null,
                    source = "Секрет -> Telegram"
                )
            }
        }
    }

    /**
     * Toggles live Telegram guest onboarding:
     * Guests tap /start -> bot asks for a selfie + 10s voice reading a calibration phrase ->
     * Tamada automatically downloads both, creates the Guest card, and enrolls voice in Raya!
     */
    fun toggleTelegramOnboarding() {
        if (_uiState.value.isTelegramOnboardingActive) {
            telegramOnboardingJob?.cancel()
            telegramOnboardingJob = null
            _uiState.update {
                it.copy(
                    isTelegramOnboardingActive = false,
                    telegramStatus = "Приём гостей в Telegram остановлен"
                )
            }
            return
        }

        val token = _uiState.value.telegramConfig.botToken.trim()
        if (token.isEmpty()) {
            _uiState.update { it.copy(telegramStatus = "❌ Сначала введите токен бота на вкладке «План»") }
            return
        }

        _uiState.update {
            it.copy(
                isTelegramOnboardingActive = true,
                telegramStatus = "🤖 Ждём /start, селфи и 10-сек голосовые от гостей в Telegram..."
            )
        }

        ensureTelegramBotPollingIfConfigured()
    }

    private fun ensureTelegramBotPollingIfConfigured() {
        val token = _uiState.value.telegramConfig.botToken.trim()
        if (token.isEmpty()) return
        if (telegramOnboardingJob?.isActive == true) return
        telegramOnboardingJob = viewModelScope.launch {
            while (_uiState.value.isTelegramOnboardingActive ||
                _uiState.value.telegramLotteryActive ||
                _uiState.value.isLive
            ) {
                val res = telegramClient.pollUpdates(token, lastTelegramUpdateId + 1)
                res.onSuccess { updates ->
                    for (upd in updates) {
                        if (upd.updateId > lastTelegramUpdateId) {
                            lastTelegramUpdateId = upd.updateId
                        }
                        if (handleTelegramGameCommands(token, upd)) continue
                        if (!upd.isGroup && _uiState.value.isTelegramOnboardingActive) {
                            handleTelegramOnboardingUpdate(token, upd)
                        }
                    }
                }
                delay(2800L)
            }
        }
    }

    fun startTelegramDiceLottery() {
        val token = _uiState.value.telegramConfig.botToken.trim()
        if (token.isEmpty()) {
            _uiState.update { it.copy(telegramStatus = "❌ Сначала введите токен бота в ⚙️ Настройках") }
            return
        }
        _uiState.update {
            it.copy(
                telegramLotteryActive = true,
                telegramDiceRolls = emptyMap(),
                telegramStatus = "🎲 Жребий запущен! Ждём нажатий «🎲 Бросить кубик» в Telegram..."
            )
        }
        ensureTelegramBotPollingIfConfigured()

        // Notify group or all Telegram-connected guests with visual reply keyboard!
        viewModelScope.launch {
            val prompt = "🎲 Внимание, честный жребий от Тамады!\nНажмите кнопку «🎲 Бросить кубик» ниже — у кого выпадет меньше всех, тот и выбран!"
            val groupId = _uiState.value.telegramConfig.groupChatId
            if (!groupId.isNullOrBlank()) {
                telegramClient.sendMessage(token, groupId, prompt, withPartyKeyboard = true)
            } else {
                _uiState.value.guests.filter { it.isPresent && it.telegramChatId != null }.forEach { g ->
                    g.telegramChatId?.let { cid ->
                        telegramClient.sendMessage(token, cid, prompt, withPartyKeyboard = true)
                    }
                }
            }
        }
        speakAndLog(
            text = "Объявляю честный жребий в Telegram! Нажимайте кнопку «Бросить кубик» у бота — у кого выпадет меньше всех, тому и идти!",
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
            postSfxId = null,
            source = "Жребий Telegram"
        )
    }

    fun finishTelegramDiceLottery() {
        val rolls = _uiState.value.telegramDiceRolls
        if (rolls.isEmpty()) {
            _uiState.update { it.copy(telegramLotteryActive = false, telegramStatus = "Никто ещё не бросил кубик") }
            return
        }
        val minVal = rolls.values.min()
        val losers = rolls.filterValues { it == minVal }.keys.toList()
        val summary = rolls.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key}: ${it.value}" }
        val announcement = if (losers.size == 1) {
            "Итоги жребия! Меньше всех выпало у ${losers.first()} — всего $minVal! ${losers.first()}, жребий выбрал тебя! Все результаты: $summary."
        } else {
            "Ничья по минимуму ($minVal) у ${losers.joinToString(" и ")}! Перебросьте кубик между собой или идите вместе!"
        }

        _uiState.update {
            it.copy(
                telegramLotteryActive = false,
                telegramStatus = "🏁 $announcement"
            )
        }

        val token = _uiState.value.telegramConfig.botToken.trim()
        val groupId = _uiState.value.telegramConfig.groupChatId
        if (token.isNotEmpty() && !groupId.isNullOrBlank()) {
            viewModelScope.launch {
                telegramClient.sendMessage(token, groupId, "🏁 $announcement")
            }
        }

        speakAndLog(
            text = announcement,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
            postSfxId = ru.tamada.ipc.IpcConstants.Sfx.LAUGHTER,
            source = "Итог жребия"
        )
    }

    private suspend fun handleTelegramGameCommands(
        token: String,
        upd: ru.tamada.app.telegram.TelegramIncomingUpdate
    ): Boolean {
        val name = upd.displayName.substringBefore(" ").ifBlank { upd.displayName }
        val txt = upd.text?.lowercase()?.trim().orEmpty()

        // Native Telegram animated dice 🎲 or button "🎲 Бросить кубик" / /dice
        if (upd.diceValue != null ||
            txt == TelegramBotClient.BTN_DICE.lowercase() ||
            txt.startsWith("/dice") ||
            txt == "кубик" ||
            txt == "кубики"
        ) {
            val value = upd.diceValue ?: run {
                // Send native 3D animated dice in Telegram and get its fair value!
                val animated = telegramClient.sendAnimatedDice(token, upd.chatId, "🎲")
                delay(2800L) // let the 3D dice animation finish rolling in Telegram!
                animated.getOrElse { fairRandom.nextInt(6) + 1 }
            }
            val updatedRolls = _uiState.value.telegramDiceRolls.toMutableMap().apply { put(name, value) }
            _uiState.update {
                it.copy(
                    telegramDiceRolls = updatedRolls,
                    telegramStatus = "🎲 $name выбросил $value (${updatedRolls.size} уч.)"
                )
            }
            val board = updatedRolls.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key}: ${it.value}" }
            telegramClient.sendMessage(
                token,
                upd.chatId,
                "🎲 $name: выпало $value!\n📊 Таблица: $board",
                withPartyKeyboard = true
            )
            return true
        }

        if (txt == TelegramBotClient.BTN_COIN.lowercase() || txt.startsWith("/coin") || txt == "монетка") {
            val side = if (fairRandom.nextBoolean()) "🦅 Орёл!" else "🪙 Решка!"
            telegramClient.sendMessage(
                token,
                upd.chatId,
                "🪙 $name подбросил монетку — выпало: $side",
                withPartyKeyboard = true
            )
            return true
        }

        if (txt == TelegramBotClient.BTN_TOAST.lowercase() || txt.startsWith("/toast")) {
            announceGuestWantsToast(name)
            telegramClient.sendMessage(
                token,
                upd.chatId,
                "🥂 Отлично, $name! Тамада уже объявил твой тост за столом — бери слово!",
                withPartyKeyboard = true
            )
            return true
        }

        if (txt == TelegramBotClient.BTN_GAME.lowercase()) {
            nextGameCard()
            speakActiveGameCard()
            val cardPrompt = _uiState.value.activeGameCard?.prompt ?: "Новая игра запущена!"
            telegramClient.sendMessage(
                token,
                upd.chatId,
                "🎭 Запустили игру за столом:\n$cardPrompt",
                withPartyKeyboard = true
            )
            return true
        }

        // === Moderated Music Request via Telegram Bot (Anti-Spam + Moderator Approval!) ===
        if (!upd.isGroup && (txt.startsWith("/approve") || txt.startsWith("/reject"))) {
            val isApprove = txt.startsWith("/approve")
            val num = txt.substringAfter(" ", "").trim().toIntOrNull()
            val targetReq = if (num != null) {
                _uiState.value.pendingMusicRequests.firstOrNull { it.id == num }
            } else {
                _uiState.value.pendingMusicRequests.firstOrNull()
            }
            if (targetReq != null) {
                if (isApprove) approveMusicRequest(targetReq.id) else rejectMusicRequest(targetReq.id)
                telegramClient.sendMessage(
                    token,
                    upd.chatId,
                    if (isApprove) "✅ Одобрено: ${targetReq.guestName} — «${targetReq.requestLabel}»"
                    else "❌ Отклонено: ${targetReq.guestName} — «${targetReq.requestLabel}»",
                    withPartyKeyboard = true
                )
            } else {
                telegramClient.sendMessage(token, upd.chatId, "Очередь музыкальных заявок пуста.", withPartyKeyboard = true)
            }
            return true
        }

        if (txt == TelegramBotClient.BTN_MUSIC.lowercase() || txt == "/music") {
            val lastMs = lastMusicRequestByChatMs[upd.chatId] ?: 0L
            val hasPending = _uiState.value.pendingMusicRequests.any { it.guestChatId == upd.chatId }
            if (hasPending || (System.currentTimeMillis() - lastMs) < 300_000L) {
                telegramClient.sendMessage(
                    token,
                    upd.chatId,
                    "⏳ Вы уже недавно отправили музыкальную заявку (лимит — 1 заявка раз в 5 минут, чтобы не заспамить плейлист).",
                    withPartyKeyboard = true
                )
                return true
            }
            pendingCustomMusicPromptChats.add(upd.chatId)
            val rows = listOf(
                listOf(MusicRequestStyle.PARTY_HITS.buttonLabel, MusicRequestStyle.DANCE_90S.buttonLabel),
                listOf(MusicRequestStyle.COZY_JAZZ.buttonLabel, MusicRequestStyle.QUIET_LOUNGE.buttonLabel),
                listOf(TelegramBotClient.BTN_CANCEL)
            )
            telegramClient.sendMessage(
                token,
                upd.chatId,
                "🎵 Выберите стиль кнопкой или напишите название трека — заявка уйдёт модератору на согласование:",
                customKeyboardRows = rows
            )
            return true
        }

        val requestedStyle = MusicRequestStyle.entries.firstOrNull {
            it.buttonLabel.equals(upd.text?.trim(), ignoreCase = true)
        }
        if (requestedStyle != null || (pendingCustomMusicPromptChats.remove(upd.chatId) && !upd.text.isNullOrBlank() && !txt.startsWith("/") && txt != TelegramBotClient.BTN_CANCEL.lowercase())) {
            pendingCustomMusicPromptChats.remove(upd.chatId)
            val rawLabel = requestedStyle?.titleRu ?: upd.text.orEmpty().trim().take(80)
            // Look up real track metadata via free Cloud Search (iTunes Search API) for custom songs
            val resolved = if (requestedStyle == null) cloudMusic.searchCloudTrack(rawLabel) else null
            val displayLabel = resolved?.let { "${it.displayTitle()} (${it.genre})" } ?: rawLabel
            val mood = requestedStyle?.skazMood ?: rawLabel
            val vol = requestedStyle?.defaultVolume ?: 0.65f
            val req = PendingMusicRequest(
                id = nextMusicRequestId++,
                guestName = name,
                guestChatId = upd.chatId,
                requestLabel = displayLabel,
                skazMood = mood,
                volume = vol,
                resolvedTrackTitle = resolved?.displayTitle(),
                resolvedGenre = resolved?.genre,
                appleUrl = resolved?.appleUrl
            )
            lastMusicRequestByChatMs[upd.chatId] = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    pendingMusicRequests = it.pendingMusicRequests + req,
                    extrasStatus = "🎵 Заявка #${req.id} от $name: «$displayLabel» (ждёт одобрения)"
                )
            }
            telegramClient.sendMessage(
                token,
                upd.chatId,
                "🎵 Заявка «$displayLabel» отправлена на согласование! Как только одобрят — сразу включим.",
                withPartyKeyboard = true
            )
            // Notify DJs first (if assigned), otherwise fall back to Moderators in Telegram!
            val djs = _uiState.value.guests.filter { it.isDj && it.telegramChatId != null }
            val musicApprovers = djs.ifEmpty {
                _uiState.value.guests.filter { it.isModerator && it.telegramChatId != null }
            }
            val roleLabel = if (djs.isNotEmpty()) "🎧 Диджею" else "👑 Модератору"
            musicApprovers.forEach { approver ->
                approver.telegramChatId?.let { cid ->
                    telegramClient.sendMessage(
                        token,
                        cid,
                        "$roleLabel — заявка на музыку #${req.id} от $name:\n«$displayLabel»\n\nОдобрить: /approve ${req.id}\nОтклонить: /reject ${req.id}",
                        withPartyKeyboard = true
                    )
                }
            }
            return true
        }

        // === Private question to Moderator(s) & Guest-to-Guest private messages ===
        if (!upd.isGroup && txt == TelegramBotClient.BTN_CANCEL.lowercase()) {
            pendingPrivateQuestionTarget.remove(upd.chatId)
            pendingGuestDmTarget.remove(upd.chatId)
            telegramClient.sendMessage(token, upd.chatId, "Отменено 👌", withPartyKeyboard = true)
            return true
        }

        // Quick guest-to-guest reply: "/dm Имя текст"
        if (!upd.isGroup && txt.startsWith("/dm ")) {
            val rest = upd.text.orEmpty().removePrefix("/dm ").trim()
            val targetName = rest.substringBefore(" ").trim()
            val dmBody = rest.substringAfter(" ", "").trim()
            val recipient = _uiState.value.guests.firstOrNull {
                it.isPresent && it.telegramChatId != null && it.name.equals(targetName, ignoreCase = true)
            }
            if (recipient?.telegramChatId != null && dmBody.isNotBlank()) {
                telegramClient.sendMessage(
                    token,
                    recipient.telegramChatId,
                    "💌 Тайная записка от $name:\n\n«$dmBody»\n\n(Чтобы ответить, напишите: /dm $name ваш ответ)",
                    withPartyKeyboard = true
                )
                telegramClient.sendMessage(
                    token,
                    upd.chatId,
                    "✅ Записка доставлена ${recipient.name} (без свидетелей).",
                    withPartyKeyboard = true
                )
            } else {
                telegramClient.sendMessage(
                    token,
                    upd.chatId,
                    "Формат: /dm Имя текст сообщения",
                    withPartyKeyboard = true
                )
            }
            return true
        }

        // Button "💌 Написать гостю" -> choose any present guest from the event list!
        if (!upd.isGroup && (txt == TelegramBotClient.BTN_PRIVATE_GUEST.lowercase() || txt == "💌 написать гостю")) {
            pendingPrivateQuestionTarget.remove(upd.chatId)
            val others = _uiState.value.guests.filter {
                it.isPresent && it.telegramChatId != null && it.telegramChatId != upd.chatId
            }
            if (others.isEmpty()) {
                telegramClient.sendMessage(
                    token,
                    upd.chatId,
                    "Пока никто из других гостей не подключился к боту.",
                    withPartyKeyboard = true
                )
            } else {
                pendingGuestDmTarget[upd.chatId] = "CHOOSE_GUEST"
                val rows = buildList {
                    others.chunked(2).forEach { pair ->
                        add(pair.map { "👤 ${it.name}" })
                    }
                    add(listOf(TelegramBotClient.BTN_CANCEL))
                }
                telegramClient.sendMessage(
                    token,
                    upd.chatId,
                    "💌 Кому из гостей написать тайно (без свидетелей)?",
                    customKeyboardRows = rows
                )
            }
            return true
        }

        // Handle Guest-to-Guest selection or message delivery
        val pendingDm = pendingGuestDmTarget[upd.chatId]
        if (!upd.isGroup && pendingDm != null && !upd.text.isNullOrBlank() && !txt.startsWith("/")) {
            val rawMsg = upd.text.trim()
            if (pendingDm == "CHOOSE_GUEST") {
                val pickedName = rawMsg.removePrefix("👤").trim()
                val recipient = _uiState.value.guests.firstOrNull {
                    it.isPresent && it.telegramChatId != null && it.name.equals(pickedName, ignoreCase = true)
                }
                if (recipient?.telegramChatId != null) {
                    pendingGuestDmTarget[upd.chatId] = recipient.telegramChatId
                    val quickPrompts = listOf(
                        listOf("💃 Потанцуем?", "🚬 Пойдём проветримся?"),
                        listOf("🎁 Пора дарить подарок!", "🥂 Чокнемся?"),
                        listOf(TelegramBotClient.BTN_CANCEL)
                    )
                    telegramClient.sendMessage(
                        token,
                        upd.chatId,
                        "💌 Выберите быстрое приглашение для ${recipient.name} или напишите свой текст:",
                        customKeyboardRows = quickPrompts
                    )
                } else {
                    pendingGuestDmTarget.remove(upd.chatId)
                    telegramClient.sendMessage(token, upd.chatId, "Гость не найден.", withPartyKeyboard = true)
                }
                return true
            } else {
                val recipient = _uiState.value.guests.firstOrNull { it.telegramChatId == pendingDm }
                pendingGuestDmTarget.remove(upd.chatId)
                if (recipient?.telegramChatId != null) {
                    telegramClient.sendMessage(
                        token,
                        recipient.telegramChatId,
                        "💌 Тайная записка от $name:\n\n«$rawMsg»\n\n(Чтобы ответить, напишите: /dm $name ваш ответ)",
                        withPartyKeyboard = true
                    )
                    telegramClient.sendMessage(
                        token,
                        upd.chatId,
                        "✅ Отправлено ${recipient.name} в тайне от остальных!",
                        withPartyKeyboard = true
                    )
                } else {
                    telegramClient.sendMessage(token, upd.chatId, "Не удалось найти получателя.", withPartyKeyboard = true)
                }
                return true
            }
        }

        // Moderator replying privately to a guest: "/reply Имя текст"
        if (!upd.isGroup && txt.startsWith("/reply ")) {
            val rest = upd.text.orEmpty().removePrefix("/reply ").trim()
            val targetName = rest.substringBefore(" ").trim()
            val replyBody = rest.substringAfter(" ", "").trim()
            val recipient = _uiState.value.guests.firstOrNull {
                it.telegramChatId != null && it.name.equals(targetName, ignoreCase = true)
            }
            if (recipient?.telegramChatId != null && replyBody.isNotBlank()) {
                telegramClient.sendMessage(
                    token,
                    recipient.telegramChatId,
                    "👑 Личный ответ от модератора ($name):\n\n$replyBody",
                    withPartyKeyboard = true
                )
                telegramClient.sendMessage(
                    token,
                    upd.chatId,
                    "✅ Ответ доставлен в личку ${recipient.name}.",
                    withPartyKeyboard = true
                )
            } else {
                telegramClient.sendMessage(
                    token,
                    upd.chatId,
                    "Формат ответа: /reply Имя текст сообщения",
                    withPartyKeyboard = true
                )
            }
            return true
        }

        if (!upd.isGroup && (txt == TelegramBotClient.BTN_PRIVATE_MOD.lowercase() || txt.startsWith("/mod"))) {
            val mods = _uiState.value.guests.filter { it.isModerator && it.telegramChatId != null }
            when {
                mods.isEmpty() -> {
                    // Fallback: deliver directly to the Host screen!
                    pendingPrivateQuestionTarget[upd.chatId] = "HOST_SCREEN"
                    telegramClient.sendMessage(
                        token,
                        upd.chatId,
                        "🔒 Напишите ваш частный вопрос (его увидит только организатор на экране Тамады):",
                        customKeyboardRows = listOf(listOf(TelegramBotClient.BTN_CANCEL))
                    )
                }
                mods.size == 1 -> {
                    val m = mods.first()
                    val mChatId = m.telegramChatId ?: "HOST_SCREEN"
                    pendingPrivateQuestionTarget[upd.chatId] = mChatId
                    telegramClient.sendMessage(
                        token,
                        upd.chatId,
                        "🔒 Напишите ваш частный вопрос для модератора (${m.name}) — никто за столом не увидит:",
                        customKeyboardRows = listOf(listOf(TelegramBotClient.BTN_CANCEL))
                    )
                }
                else -> {
                    pendingPrivateQuestionTarget[upd.chatId] = "CHOOSE_MOD"
                    val rows = buildList {
                        mods.forEach { m -> add(listOf("👑 Спросить: ${m.name}")) }
                        add(listOf(TelegramBotClient.BTN_ALL_MODS))
                        add(listOf(TelegramBotClient.BTN_CANCEL))
                    }
                    telegramClient.sendMessage(
                        token,
                        upd.chatId,
                        "🔒 Кому из модераторов передать ваш частный вопрос?",
                        customKeyboardRows = rows
                    )
                }
            }
            return true
        }

        // Handle moderator selection or the private question message itself
        val pending = pendingPrivateQuestionTarget[upd.chatId]
        if (!upd.isGroup && pending != null && !upd.text.isNullOrBlank() && !txt.startsWith("/")) {
            val rawMessage = upd.text.trim()
            if (pending == "CHOOSE_MOD") {
                val mods = _uiState.value.guests.filter { it.isModerator && it.telegramChatId != null }
                if (rawMessage == TelegramBotClient.BTN_ALL_MODS) {
                    pendingPrivateQuestionTarget[upd.chatId] = "ALL"
                    telegramClient.sendMessage(
                        token,
                        upd.chatId,
                        "🔒 Напишите ваш вопрос — отправлю всем модераторам, кто быстрее ответит:",
                        customKeyboardRows = listOf(listOf(TelegramBotClient.BTN_CANCEL))
                    )
                } else {
                    val pickedName = rawMessage.removePrefix("👑 Спросить:").trim()
                    val picked = mods.firstOrNull { it.name.equals(pickedName, ignoreCase = true) }
                    if (picked?.telegramChatId != null) {
                        pendingPrivateQuestionTarget[upd.chatId] = picked.telegramChatId
                        telegramClient.sendMessage(
                            token,
                            upd.chatId,
                            "🔒 Напишите ваш вопрос для ${picked.name}:",
                            customKeyboardRows = listOf(listOf(TelegramBotClient.BTN_CANCEL))
                        )
                    } else {
                        // User already typed the question directly -> send to all moderators
                        deliverPrivateQuestionToModerators(token, name, upd.chatId, "ALL", rawMessage)
                        pendingPrivateQuestionTarget.remove(upd.chatId)
                    }
                }
                return true
            } else {
                deliverPrivateQuestionToModerators(token, name, upd.chatId, pending, rawMessage)
                pendingPrivateQuestionTarget.remove(upd.chatId)
                return true
            }
        }
        return false
    }

    private suspend fun deliverPrivateQuestionToModerators(
        token: String,
        guestName: String,
        guestChatId: String,
        target: String,
        questionText: String
    ) {
        val mods = _uiState.value.guests.filter { it.isModerator && it.telegramChatId != null }
        val recipients = when (target) {
            "ALL" -> mods
            "HOST_SCREEN" -> emptyList()
            else -> mods.filter { it.telegramChatId == target }
        }
        val modAlert = "🔒 Частный вопрос от $guestName (в тайне от стола):\n\n«$questionText»\n\n" +
            "Чтобы ответить в личку, напишите:\n/reply $guestName ваш ответ"

        recipients.forEach { m ->
            m.telegramChatId?.let { cid ->
                telegramClient.sendMessage(token, cid, modAlert, withPartyKeyboard = true)
            }
        }

        val targetLabel = when {
            recipients.isEmpty() -> "организатору на экран"
            recipients.size == 1 -> recipients.first().name
            else -> "всем модераторам (${recipients.joinToString(", ") { it.name }})"
        }

        telegramClient.sendMessage(
            token,
            guestChatId,
            "✅ Ваш частный вопрос передан $targetLabel! Никто за столом этого не видел.",
            withPartyKeyboard = true
        )

        val feedItem = HostFeedItem(
            voiceId = "private",
            preSfxId = null,
            text = "🔒 ЛС модератору ($targetLabel) от $guestName: «$questionText»",
            source = "Частный вопрос"
        )
        _uiState.update {
            it.copy(
                feed = listOf(feedItem) + it.feed.take(29),
                telegramStatus = "🔒 Частный вопрос от $guestName -> $targetLabel"
            )
        }
    }

    private suspend fun handleTelegramOnboardingUpdate(
        token: String,
        upd: ru.tamada.app.telegram.TelegramIncomingUpdate
    ) {
        val firstName = upd.displayName.substringBefore(" ").ifBlank { upd.displayName }
        var guest = _uiState.value.guests.firstOrNull { it.telegramChatId == upd.chatId }
        if (guest == null) {
            guest = Guest(
                name = firstName,
                telegramChatId = upd.chatId
            )
            _uiState.update { it.copy(guests = it.guests + guest) }
        }

        val samplesDir = File(appContext.filesDir, "guest_samples").apply { mkdirs() }

        when {
            upd.text?.startsWith("/start") == true -> {
                val welcome = "Привет, $firstName! Я Тамада сегодняшнего вечера 🎉\n\n" +
                    "Чтобы я узнавал тебя за столом по лицу и голосу:\n" +
                    "1️⃣ Пришли сюда своё селфи 📸\n" +
                    "2️⃣ Запиши голосовое на ~10 секунд, прочитав вслух эту фразу:\n\n" +
                    "«Привет, Тамада! Меня зовут $firstName, сегодня отличный праздничный вечер, я рад видеть всех друзей за этим столом и готов отлично провести время!» 🎤\n\n" +
                    "А кнопки ниже работают весь вечер — команды запоминать не нужно 👇"
                telegramClient.sendMessage(token, upd.chatId, welcome, withPartyKeyboard = true)
                _uiState.update { it.copy(telegramStatus = "👋 $firstName подключился — отправили кнопки и инструкцию") }
            }

            upd.photoFileId != null -> {
                val faceFile = File(samplesDir, "${guest.id}_face.jpg")
                val dl = telegramClient.downloadFile(token, upd.photoFileId, faceFile)
                if (dl.isSuccess) {
                    _uiState.update { st ->
                        st.copy(
                            guests = st.guests.map { g ->
                                if (g.id == guest.id) g.copy(faceCaptured = true, facePhotoPath = faceFile.absolutePath) else g
                            },
                            telegramStatus = "📸 Получено селфи от $firstName!"
                        )
                    }
                    val updatedGuest = _uiState.value.guests.firstOrNull { it.id == guest.id }
                    val reply = if (updatedGuest?.voiceEnrolled == true) {
                        "🎉 Отлично, $firstName! И селфи, и голос готовы — я тебя запомнил. Увидимся за столом!"
                    } else {
                        "📸 Селфи получено, супер! Осталось записать голосовое на ~10 секунд с фразой выше 🎤"
                    }
                    telegramClient.sendMessage(token, upd.chatId, reply)
                }
            }

            upd.voiceFileId != null -> {
                val voiceFile = File(samplesDir, "${guest.id}_voice.ogg")
                val dl = telegramClient.downloadFile(token, upd.voiceFileId, voiceFile)
                if (dl.isSuccess) {
                    val uri = FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        voiceFile
                    )
                    rayaClient.enrollSpeaker(guest.id, guest.name, uri.toString())
                    _uiState.update { st ->
                        st.copy(
                            guests = st.guests.map { g ->
                                if (g.id == guest.id) g.copy(voiceEnrolled = true, voiceSamplePath = voiceFile.absolutePath) else g
                            },
                            telegramStatus = "🎤 Получен образец голоса от $firstName!"
                        )
                    }
                    val updatedGuest = _uiState.value.guests.firstOrNull { it.id == guest.id }
                    val reply = if (updatedGuest?.faceCaptured == true) {
                        "🎉 Отлично, $firstName! И голос, и селфи готовы — я тебя запомнил. Отличного вечера!"
                    } else {
                        "🎤 Голос записан, спасибо! Осталось прислать селфи 📸"
                    }
                    telegramClient.sendMessage(token, upd.chatId, reply)
                }
            }
        }
    }

    fun updateEventTitle(title: String) {
        _uiState.update { it.copy(eventTitle = title, plan = it.plan.copy(title = title)) }
        persistActiveEvent()
    }

    fun createNewEvent(customTitle: String? = null) {
        val title = customTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: "Новое мероприятие ${(_uiState.value.savedEvents.size + 1)}"
        val newCard = EventCard(title = title)
        eventStorage.saveEvent(newCard)
        _uiState.update {
            it.copy(
                activeEventId = newCard.id,
                eventTitle = newCard.title,
                plan = newCard.plan,
                guests = emptyList(),
                savedEvents = eventStorage.loadAllEvents(),
                eventStatusMessage = "✅ Создана новая карточка «${newCard.title}»"
            )
        }
    }

    fun createSoloCompanionEvent() {
        val soloPlan = PartyPlan(
            title = "Уютный вечер с собеседником",
            mode = PartyMode.SOLO_COMPANION,
            durationMinutes = 120,
            scenario = ScenarioSettings(
                occasion = ru.tamada.app.domain.PartyOccasion.SOLO_EVENING,
                atmosphere = ru.tamada.app.domain.PartyAtmosphere.CALM,
                enableToasts = false,
                toastIntervalMinutes = 25,
                randomToastInterval = true,
                allowMusicAndDance = false,
                hasGifts = false
            )
        )
        val newCard = EventCard(
            title = "🌙 Уютный вечер наедине",
            plan = soloPlan
        )
        eventStorage.saveEvent(newCard)
        _uiState.update {
            it.copy(
                activeEventId = newCard.id,
                eventTitle = newCard.title,
                plan = newCard.plan,
                guests = emptyList(),
                savedEvents = eventStorage.loadAllEvents(),
                eventStatusMessage = "🌙 Создан режим собеседника для уютного вечера"
            )
        }
    }

    fun deleteEvent(eventId: String) {
        eventStorage.deleteEvent(eventId)
        val remaining = eventStorage.loadAllEvents()
        val fallback = remaining.firstOrNull() ?: EventCard().also { eventStorage.saveEvent(it) }
        val finalEvents = eventStorage.loadAllEvents()
        _uiState.update {
            it.copy(
                activeEventId = fallback.id,
                eventTitle = fallback.title,
                plan = fallback.plan,
                guests = fallback.guests,
                savedEvents = finalEvents,
                eventStatusMessage = "🗑 Мероприятие удалено"
            )
        }
    }

    fun exportEventJson(card: EventCard) {
        runCatching {
            val file = eventStorage.exportEventToFile(card)
            val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Карточка мероприятия: ${card.title}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(
                Intent.createChooser(shareIntent, "Экспорт карточки мероприятия").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            _uiState.update { it.copy(eventStatusMessage = "📤 Карточка экспортирована: ${file.name}") }
        }.onFailure { err ->
            _uiState.update { it.copy(eventStatusMessage = "❌ Ошибка экспорта: ${err.message}") }
        }
    }

    fun selectEvent(event: EventCard) {
        eventStorage.setActiveEventId(event.id)
        val presentNames = event.guests.filter { it.isPresent }.map { it.name }
        val photoCount = autoPhotographer.listPhotos(event.id).size
        _uiState.update { st ->
            st.copy(
                activeEventId = event.id,
                eventTitle = event.title,
                plan = event.plan,
                guests = event.guests,
                capturedPhotosCount = photoCount,
                secretMissions = emptyMap(),
                pendingMusicRequests = emptyList(),
                reminders = emptyList(),
                floorState = FloorState.Idle,
                isRecordingToastVideo = false,
                scoreboard = st.scoreboard.copy(
                    players = buildPlayerList(st.scoreboard.playerCount, presentNames),
                    currentPlayerIndex = 0,
                    playerScores = emptyMap(),
                    teamScore = 0,
                    phoneScore = 0,
                    roundsPlayed = 0
                ),
                eventStatusMessage = "📂 Открыта карточка «${event.title}»"
            )
        }
    }

    fun exportActiveEventJson() {
        persistActiveEvent()
        val st = _uiState.value
        val card = EventCard(id = st.activeEventId, title = st.eventTitle, plan = st.plan, guests = st.guests)
        runCatching {
            val file = eventStorage.exportEventToFile(card)
            val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Карточка мероприятия: ${card.title}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(
                Intent.createChooser(shareIntent, "Экспорт карточки мероприятия").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            _uiState.update { it.copy(eventStatusMessage = "📤 Карточка экспортирована: ${file.name}") }
        }.onFailure { err ->
            _uiState.update { it.copy(eventStatusMessage = "❌ Ошибка экспорта: ${err.message}") }
        }
    }

    fun importEventFromUri(uri: Uri) {
        runCatching {
            val raw = appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("Не удалось прочитать файл")
            val imported = eventStorage.importEventFromJson(raw).getOrThrow()
            _uiState.update {
                it.copy(
                    activeEventId = imported.id,
                    eventTitle = imported.title,
                    plan = imported.plan,
                    guests = imported.guests,
                    savedEvents = eventStorage.loadAllEvents(),
                    guestDirectory = eventStorage.loadGuestDirectory(),
                    eventStatusMessage = "📥 Импортировано мероприятие «${imported.title}» (${imported.guests.size} гостей)"
                )
            }
        }.onFailure { err ->
            _uiState.update { it.copy(eventStatusMessage = "❌ Ошибка импорта: ${err.message}") }
        }
    }

    fun addGuestFromDirectory(savedGuest: Guest) {
        if (_uiState.value.guests.any { it.name.equals(savedGuest.name, ignoreCase = true) }) return
        val copyForEvent = savedGuest.copy(
            id = java.util.UUID.randomUUID().toString(),
            isPresent = true,
            toastsCount = 0,
            mood = GuestMood.ACTIVE
        )
        _uiState.update { it.copy(guests = it.guests + copyForEvent) }
        persistActiveEvent()
    }

    fun toggleGuestPresence(guestId: String) {
        _uiState.update { st ->
            st.copy(guests = st.guests.map { g -> if (g.id == guestId) g.copy(isPresent = !g.isPresent) else g })
        }
        persistActiveEvent()
    }

    fun toggleGuestModerator(guestId: String) {
        _uiState.update { st ->
            st.copy(guests = st.guests.map { g -> if (g.id == guestId) g.copy(isModerator = !g.isModerator) else g })
        }
        persistActiveEvent()
    }

    fun toggleGuestDj(guestId: String) {
        _uiState.update { st ->
            st.copy(guests = st.guests.map { g -> if (g.id == guestId) g.copy(isDj = !g.isDj) else g })
        }
        persistActiveEvent()
    }

    fun toggleGuestDrinksAlcohol(guestId: String) {
        _uiState.update { st ->
            st.copy(
                guests = st.guests.map { g ->
                    if (g.id == guestId) {
                        val next = !g.drinksAlcohol
                        g.copy(drinksAlcohol = next, preferredDrink = if (next) g.preferredDrink else "Без алкоголя")
                    } else g
                }
            )
        }
        persistActiveEvent()
    }

    fun updateTableMenuText(text: String) {
        _uiState.update { it.copy(plan = it.plan.copy(tableMenuText = text)) }
        persistActiveEvent()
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

    fun signInWithChatGptSubscription() {
        if (_uiState.value.isSigningInChatGpt) return
        chatGptSignInJob?.cancel()
        chatGptSignInJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSigningInChatGpt = true,
                    llmTestStatus = "Открываем браузер для входа в подписку ChatGPT..."
                )
            }
            val res = chatGptSubClient.signIn(
                isCancelled = { !_uiState.value.isSigningInChatGpt },
                openBrowser = { url ->
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    appContext.startActivity(intent)
                }
            )
            res.onSuccess { email ->
                _uiState.update {
                    it.copy(
                        isSigningInChatGpt = false,
                        chatGptSubSignedIn = true,
                        chatGptSubEmail = email,
                        llmTestStatus = "✅ Подписка ChatGPT подключена ($email)! Загружаем модели..."
                    )
                }
                fetchAvailableModels()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSigningInChatGpt = false,
                        llmTestStatus = "❌ Вход не завершён: ${err.message}"
                    )
                }
            }
        }
    }

    fun signOutChatGptSubscription() {
        viewModelScope.launch {
            chatGptSubClient.signOut()
            _uiState.update {
                it.copy(
                    chatGptSubSignedIn = false,
                    chatGptSubEmail = null,
                    availableModels = emptyList(),
                    llmTestStatus = "Вы вышли из подписки ChatGPT"
                )
            }
        }
    }

    fun fetchAvailableModels() {
        if (_uiState.value.isFetchingModels) return
        val cfg = _uiState.value.llmConfig
        if (cfg.provider == LlmProviderType.RAYA_LOCAL) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, llmTestStatus = "Загрузка списка моделей...") }
            val res = if (cfg.provider == LlmProviderType.CHATGPT_SUBSCRIPTION) {
                chatGptSubClient.fetchModels()
            } else {
                openAiClient.fetchModels(cfg)
            }
            when (res) {
                is ModelsFetchResult.Success -> {
                    val autoSelected = if (cfg.model.isBlank() && res.models.isNotEmpty()) {
                        res.models.first()
                    } else {
                        cfg.model
                    }
                    if (autoSelected != cfg.model) {
                        val updated = cfg.copy(model = autoSelected)
                        llmConfigStore.save(updated)
                        _uiState.update { it.copy(llmConfig = updated) }
                    }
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
            val status = when (cfg.provider) {
                LlmProviderType.RAYA_LOCAL -> {
                    val reply = rayaClient.generateReply(
                        systemPrompt = "Ты домашний Тамада.",
                        userPrompt = "Ответь одной короткой фразой: проверка связи."
                    )
                    if (reply != null) "✅ Рая ответила: $reply" else "⚠️ Сервис Раи не подключён (будет локальный фоллбэк)"
                }
                LlmProviderType.CHATGPT_SUBSCRIPTION -> {
                    when (val res = chatGptSubClient.generate(
                        model = cfg.model,
                        systemPrompt = "Ты домашний Тамада. Ответь одним весёлым предложением.",
                        userPrompt = "Проверка связи перед праздником!",
                        reasoningEffort = cfg.reasoningEffort
                    )) {
                        is LlmResult.Success -> "✅ ${res.providerLabel}: ${res.text}"
                        is LlmResult.Error -> "❌ Ошибка: ${res.message}"
                    }
                }
                else -> {
                    when (val res = openAiClient.generate(
                        config = cfg,
                        systemPrompt = "Ты домашний Тамада. Ответь одним весёлым предложением.",
                        userPrompt = "Проверка связи перед праздником!"
                    )) {
                        is LlmResult.Success -> "✅ ${res.providerLabel}: ${res.text}"
                        is LlmResult.Error -> "❌ Ошибка: ${res.message}"
                    }
                }
            }
            _uiState.update { it.copy(isTestingLlm = false, llmTestStatus = status) }
        }
    }

    fun updatePartyMode(mode: PartyMode) {
        _uiState.update { it.copy(plan = it.plan.copy(mode = mode)) }
        persistActiveEvent()
    }

    fun updateScenario(scenario: ScenarioSettings) {
        _uiState.update { it.copy(plan = it.plan.copy(scenario = scenario)) }
        persistActiveEvent()
    }

    fun updateSoloProfile(profile: SoloProfile) {
        eventStorage.saveSoloProfile(profile)
        _uiState.update { it.copy(soloProfile = profile) }
    }

    fun appendDictatedSoloInfo(spokenText: String) {
        val clean = spokenText.trim()
        if (clean.isEmpty()) return
        val current = _uiState.value.soloProfile
        val combined = if (current.characterAndTopics.isBlank()) clean else "${current.characterAndTopics}. $clean"
        updateSoloProfile(current.copy(characterAndTopics = combined))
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
                LlmProviderType.CHATGPT_SUBSCRIPTION -> {
                    when (val res = chatGptSubClient.generate(cfg.model, sys, usr, cfg.reasoningEffort)) {
                        is LlmResult.Success -> res.text
                        is LlmResult.Error -> null
                    }
                }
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
            eventStorage.upsertGuestInDirectory(finalGuest)
            _uiState.update { it.copy(guests = it.guests + finalGuest) }
            persistActiveEvent()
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
            drinksAlcohol = !isChild && !preferredDrink.contains("б/а", ignoreCase = true) && !preferredDrink.contains("сок", ignoreCase = true) && !preferredDrink.contains("чай", ignoreCase = true),
            preferredDrink = if (isChild) "Сок / лимонад" else preferredDrink,
            temperament = temperament,
            likesToasts = if (isChild) false else likesToasts,
            likesDancing = likesDancing,
            likesSpotlight = likesSpotlight,
            characterNote = characterNote.trim()
        )
        eventStorage.upsertGuestInDirectory(guest)
        _uiState.update { it.copy(guests = it.guests + guest) }
        persistActiveEvent()
    }

    fun removeGuest(guestId: String) {
        _uiState.update { it.copy(guests = it.guests.filterNot { g -> g.id == guestId }) }
        persistActiveEvent()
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

    fun setAutoPhotographerEnabled(enabled: Boolean) {
        _uiState.update { it.copy(autoPhotographerEnabled = enabled) }
    }

    fun setAutoVolumeEnabled(enabled: Boolean) {
        _uiState.update { it.copy(autoVolumeEnabled = enabled) }
    }

    fun capturePhotoMomentNow() {
        val snap = latestSnapshotBase64
        if (snap.isNullOrBlank()) {
            _uiState.update { it.copy(extrasStatus = "📸 Камера ещё не сделала кадр — откройте Эфир") }
            return
        }
        val evId = _uiState.value.activeEventId
        val saved = autoPhotographer.saveSnapshotBase64(evId, snap, "Ручной снимок", isAuto = false)
        val count = autoPhotographer.listPhotos(evId).size
        _uiState.update {
            it.copy(
                capturedPhotosCount = count,
                extrasStatus = if (saved != null) "📸 Момент сохранён! Всего фото: $count" else "⚠️ Не удалось сохранить кадр"
            )
        }
    }

    fun sendPhotoAlbumToTelegram() {
        val token = _uiState.value.telegramConfig.botToken.trim()
        val evId = _uiState.value.activeEventId
        val photos = autoPhotographer.listPhotos(evId).takeLast(8)
        if (token.isBlank()) {
            _uiState.update { it.copy(extrasStatus = "⚠️ Подключите Telegram-бота в ⚙️ Настройках") }
            return
        }
        if (photos.isEmpty()) {
            _uiState.update { it.copy(extrasStatus = "📸 Пока нет снятых моментов — включите авто-фотограф или снимите кадр") }
            return
        }
        val targets = buildList {
            _uiState.value.telegramConfig.groupChatId?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (isEmpty()) {
                _uiState.value.guests.mapNotNull { it.telegramChatId }.distinct().forEach { add(it) }
            }
        }
        if (targets.isEmpty()) {
            _uiState.update { it.copy(extrasStatus = "⚠️ Нет подключённой группы или гостей в Telegram") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(extrasStatus = "📤 Отправляем фотоальбом (${photos.size} фото) в Telegram...") }
            var sent = 0
            photos.forEachIndexed { idx, file ->
                targets.forEach { chatId ->
                    val cap = if (idx == 0) "📸 Фотоальбом вечера «${_uiState.value.eventTitle}» от Тамады!" else ""
                    if (telegramClient.sendPhoto(token, chatId, file, cap).isSuccess) sent++
                }
            }
            _uiState.update {
                it.copy(extrasStatus = "✅ Фотоальбом отправлен в Telegram ($sent отправок)!")
            }
        }
    }

    // === Secret Evening Missions ===

    fun distributeSecretMissions() {
        val present = _uiState.value.guests.filter { it.isPresent }
        if (present.isEmpty()) {
            _uiState.update { it.copy(extrasStatus = "🕵️ Сначала добавьте гостей на вкладке «Гости»") }
            return
        }
        val assigned = SecretMissionsCatalog.assignToGuests(present.map { it.name })
        _uiState.update {
            it.copy(
                secretMissions = assigned,
                extrasStatus = "🕵️ Раздали ${assigned.size} тайных миссий!"
            )
        }
        val token = _uiState.value.telegramConfig.botToken.trim()
        viewModelScope.launch {
            var sentTg = 0
            if (token.isNotBlank()) {
                present.forEach { g ->
                    val chatId = g.telegramChatId
                    val mission = assigned[g.name]
                    if (chatId != null && mission != null) {
                        val res = telegramClient.sendMessage(
                            token,
                            chatId,
                            "🕵️ Твоя СЕКРЕТНАЯ МИССИЯ на вечер (никому не показывай!):\n\n«$mission»\n\nВ конце вечера гости будут угадывать, кто какое задание выполнял!",
                            withPartyKeyboard = true
                        )
                        if (res.isSuccess) sentTg++
                    }
                }
            }
            _uiState.update {
                it.copy(extrasStatus = "🕵️ Миссии готовы (${assigned.size} шт., отправлено в Telegram: $sentTg)")
            }
            speakAndLog(
                text = "Внимание! Я раздал тайные миссии на весь вечер! Проверьте личку в Telegram — никому не показывайте своё задание. В конце вечера раскроем все карты!",
                voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                preSfxId = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL,
                postSfxId = null,
                source = "Секретные миссии"
            )
        }
    }

    fun revealSecretMissions() {
        val missions = _uiState.value.secretMissions
        if (missions.isEmpty()) {
            _uiState.update { it.copy(extrasStatus = "🕵️ Сначала раздайте секретные миссии") }
            return
        }
        val revealText = buildString {
            append("🕵️ Раскрываем тайные миссии вечера! Вот кто какое секретное задание выполнял:\n")
            missions.forEach { (guest, mission) ->
                append("• $guest: $mission\n")
            }
            append("Кто справился незаметно — аплодисменты!")
        }
        speakAndLog(
            text = revealText,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.FANFARE,
            postSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
            source = "Раскрытие миссий"
        )
    }

    // === Clock Reminders (New Year chimes, Kitchen alerts to Moderator) ===

    fun addQuickReminder(minutesFromNow: Int, title: String, target: ReminderTarget) {
        val cal = Calendar.getInstance().apply { add(Calendar.MINUTE, minutesFromNow.coerceAtLeast(1)) }
        val r = PartyReminder(
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            title = title,
            target = target
        )
        _uiState.update {
            it.copy(
                reminders = it.reminders + r,
                extrasStatus = "⏰ Напоминание на ${r.formattedTime()}: $title"
            )
        }
    }

    fun addNewYearChimesReminder() {
        val r = PartyReminder(
            hour = 23,
            minute = 55,
            title = "5 минут до Нового года! Наливаем шампанское и готовимся к бою курантов!",
            target = ReminderTarget.NEW_YEAR_CHIMES
        )
        _uiState.update {
            it.copy(
                reminders = it.reminders + r,
                extrasStatus = "🥂 Поставили куранты на 23:55!"
            )
        }
    }

    fun removeReminder(id: String) {
        _uiState.update { it.copy(reminders = it.reminders.filterNot { r -> r.id == id }) }
    }

    private fun checkAndFireClockReminders() {
        val cal = Calendar.getInstance()
        val nowH = cal.get(Calendar.HOUR_OF_DAY)
        val nowM = cal.get(Calendar.MINUTE)
        val due = _uiState.value.reminders.filter { !it.fired && it.hour == nowH && it.minute == nowM }
        if (due.isEmpty()) return

        _uiState.update { st ->
            st.copy(
                reminders = st.reminders.map { r ->
                    if (due.any { it.id == r.id }) r.copy(fired = true) else r
                }
            )
        }

        val token = _uiState.value.telegramConfig.botToken.trim()
        due.forEach { r ->
            when (r.target) {
                ReminderTarget.NEW_YEAR_CHIMES -> {
                    speakAndLog(
                        text = "🥂 Внимание, друзья! ${r.title}",
                        voiceId = ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ,
                        preSfxId = ru.tamada.ipc.IpcConstants.Sfx.BELL,
                        postSfxId = ru.tamada.ipc.IpcConstants.Sfx.FANFARE,
                        source = "Куранты (${r.formattedTime()})"
                    )
                }
                ReminderTarget.PUBLIC_SPEAK -> {
                    speakAndLog(
                        text = "⏰ Напоминание вечера: ${r.title}",
                        voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                        preSfxId = ru.tamada.ipc.IpcConstants.Sfx.BELL,
                        postSfxId = null,
                        source = "Таймер (${r.formattedTime()})"
                    )
                }
                ReminderTarget.PRIVATE_MODERATOR -> {
                    // Silent alert ONLY to moderator(s) in Telegram + quiet banner on screen!
                    _uiState.update { it.copy(extrasStatus = "🔒 Тихое напоминание организатору (${r.formattedTime()}): ${r.title}") }
                    if (token.isNotBlank()) {
                        val mods = _uiState.value.guests.filter { it.isModerator && it.telegramChatId != null }
                        viewModelScope.launch {
                            mods.forEach { m ->
                                m.telegramChatId?.let { cid ->
                                    telegramClient.sendMessage(
                                        token,
                                        cid,
                                        "⏰ Тихое напоминание организатору (${r.formattedTime()}):\n${r.title}\n(Гости этого не слышали!)",
                                        withPartyKeyboard = true
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // === Moderated Music Queue, Cloud Music Players & Dance Time Limit ===

    fun cycleCloudMusicService() {
        val entries = CloudMusicService.entries
        _uiState.update { st ->
            val next = entries[(entries.indexOf(st.cloudMusicService) + 1) % entries.size]
            st.copy(
                cloudMusicService = next,
                extrasStatus = "🎵 Облачный плеер для заявок: ${next.labelRu}"
            )
        }
    }

    fun cycleMusicTimeoutPolicy() {
        val entries = MusicApprovalTimeoutPolicy.entries
        _uiState.update { st ->
            val next = entries[(entries.indexOf(st.musicTimeoutPolicy) + 1) % entries.size]
            st.copy(
                musicTimeoutPolicy = next,
                extrasStatus = "🛡️ Если нет ответа диджея: ${next.labelRu}"
            )
        }
    }

    fun updatePlexServerUrl(url: String) {
        val next = PlexConfig(url, _uiState.value.plexToken)
        plexConfigStore.save(next)
        _uiState.update { it.copy(plexServerUrl = url) }
    }

    fun updatePlexToken(token: String) {
        val next = PlexConfig(_uiState.value.plexServerUrl, token)
        plexConfigStore.save(next)
        _uiState.update { it.copy(plexToken = token) }
    }

    fun testPlexConnection() {
        val url = _uiState.value.plexServerUrl
        val tok = _uiState.value.plexToken
        viewModelScope.launch {
            _uiState.update { it.copy(plexStatus = "Проверяем Plex...") }
            val res = cloudMusic.testPlexServer(url, tok)
            _uiState.update {
                it.copy(
                    plexStatus = res.getOrElse { e -> "⚠️ ${e.message}" },
                    cloudMusicService = if (res.isSuccess) CloudMusicService.PLEX else it.cloudMusicService
                )
            }
        }
    }

    fun approveMusicRequest(requestId: Int, byAiCensor: Boolean = false) {
        val req = _uiState.value.pendingMusicRequests.firstOrNull { it.id == requestId } ?: return
        val service = _uiState.value.cloudMusicService
        _uiState.update {
            it.copy(
                pendingMusicRequests = it.pendingMusicRequests.filterNot { r -> r.id == requestId },
                isMusicPlaying = true,
                extrasStatus = "✅ Включили заявку (${service.labelRu}) от ${req.guestName}: «${req.requestLabel}»"
            )
        }
        danceStartedAtMs = System.currentTimeMillis()
        val approverWord = if (byAiCensor) "одобрена ИИ-цензором" else "одобрена"

        if (service == CloudMusicService.PLEX) {
            val plexUrl = _uiState.value.plexServerUrl
            val plexTok = _uiState.value.plexToken
            viewModelScope.launch {
                val res = cloudMusic.searchAndPlayPlexInBackground(
                    serverUrl = plexUrl,
                    token = plexTok,
                    query = req.resolvedTrackTitle ?: req.requestLabel,
                    volume = req.volume
                )
                if (res.started) {
                    val playedTitle = res.trackTitle ?: req.requestLabel
                    _uiState.update { it.copy(extrasStatus = "🟠 Plex играет в фоне: $playedTitle") }
                    speakAndLog(
                        text = "Музыкальная заявка от ${req.guestName} $approverWord! Включаю из вашей коллекции Plex: $playedTitle.",
                        voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                        preSfxId = ru.tamada.ipc.IpcConstants.Sfx.BELL,
                        postSfxId = null,
                        source = "Plex (в фоне)"
                    )
                } else {
                    skazClient.playBackgroundMusic(req.skazMood, req.volume)
                    _uiState.update { it.copy(extrasStatus = "🟠 Plex: ${res.errorMessage} — включили фон Skaz") }
                }
            }
            return
        }

        val trackInfo = req.resolvedTrackTitle?.let { title ->
            val parts = title.split(" — ")
            CloudTrackInfo(
                trackName = parts.getOrNull(1) ?: title,
                artistName = parts.getOrNull(0) ?: "",
                genre = req.resolvedGenre ?: "Music",
                appleUrl = req.appleUrl
            )
        }
        val launchedCloud = if (service != CloudMusicService.SKAZ) {
            cloudMusic.playInCloudService(service, req.requestLabel, trackInfo)
        } else {
            false
        }
        if (!launchedCloud) {
            skazClient.playBackgroundMusic(req.skazMood, req.volume)
        }
        speakAndLog(
            text = "Музыкальная заявка от ${req.guestName} $approverWord! Включаем: ${req.requestLabel}.",
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.BELL,
            postSfxId = null,
            source = "Музыка (${service.labelRu})"
        )
        val token = _uiState.value.telegramConfig.botToken.trim()
        if (token.isNotBlank()) {
            viewModelScope.launch {
                telegramClient.sendMessage(
                    token,
                    req.guestChatId,
                    "✅ Заявка «${req.requestLabel}» $approverWord — включаем в ${service.labelRu}!",
                    withPartyKeyboard = true
                )
            }
        }
    }

    private fun checkMusicApprovalTimeouts() {
        val st = _uiState.value
        val policy = st.musicTimeoutPolicy
        if (policy == MusicApprovalTimeoutPolicy.WAIT_MODERATOR) return
        val now = System.currentTimeMillis()
        val expired = st.pendingMusicRequests.filter {
            (now - it.createdAtMs) >= 60_000L && autoProcessingMusicIds.add(it.id)
        }
        if (expired.isEmpty()) return

        expired.forEach { req ->
            when (policy) {
                MusicApprovalTimeoutPolicy.AUTO_REJECT_60S -> {
                    rejectMusicRequest(req.id)
                    autoProcessingMusicIds.remove(req.id)
                }
                MusicApprovalTimeoutPolicy.AI_CENSOR_APPROVE_60S -> {
                    viewModelScope.launch {
                        try {
                            val ok = evaluateMusicRequestWithAiCensor(req)
                            if (ok) approveMusicRequest(req.id, byAiCensor = true)
                            else rejectMusicRequest(req.id)
                        } finally {
                            autoProcessingMusicIds.remove(req.id)
                        }
                    }
                }
                MusicApprovalTimeoutPolicy.WAIT_MODERATOR -> Unit
            }
        }
    }

    private suspend fun evaluateMusicRequestWithAiCensor(req: PendingMusicRequest): Boolean {
        val sc = _uiState.value.plan.scenario
        val low = req.requestLabel.lowercase()
        val bannedOffline = listOf("похорон", "траур", "funeral", "мат", "18+")
        if (bannedOffline.any { low.contains(it) }) return false

        val cfg = _uiState.value.llmConfig
        val sys = "Ты диджей-цензор на празднике (${sc.occasion.titleRu}, 18+=${sc.isAdult18Plus}). " +
            "Ответь СТРОГО одним словом: ALLOW (если песня/стиль уместны и не испортят настроение) или REJECT (если это троллинг, траурная музыка или неуместный контент)."
        val usr = "Заявка гостя ${req.guestName}: «${req.requestLabel}»."
        val reply: String? = when (cfg.provider) {
            LlmProviderType.RAYA_LOCAL -> rayaClient.generateReply(sys, usr)
            LlmProviderType.CHATGPT_SUBSCRIPTION -> when (val res = chatGptSubClient.generate(cfg.model, sys, usr, ReasoningEffort.NONE)) {
                is LlmResult.Success -> res.text
                is LlmResult.Error -> null
            }
            else -> when (val res = openAiClient.generate(cfg, sys, usr, maxTokens = 20)) {
                is LlmResult.Success -> res.text
                is LlmResult.Error -> null
            }
        }
        return reply?.contains("REJECT", ignoreCase = true) != true
    }

    fun rejectMusicRequest(requestId: Int) {
        val req = _uiState.value.pendingMusicRequests.firstOrNull { it.id == requestId } ?: return
        _uiState.update {
            it.copy(
                pendingMusicRequests = it.pendingMusicRequests.filterNot { r -> r.id == requestId },
                extrasStatus = "❌ Отклонена заявка от ${req.guestName}: «${req.requestLabel}»"
            )
        }
        val token = _uiState.value.telegramConfig.botToken.trim()
        if (token.isNotBlank()) {
            viewModelScope.launch {
                telegramClient.sendMessage(
                    token,
                    req.guestChatId,
                    "Модератор пока отложил заявку «${req.requestLabel}» — сейчас другой формат вечера 👌",
                    withPartyKeyboard = true
                )
            }
        }
    }

    fun cycleDanceLimitMinutes() {
        val options = listOf(10, 15, 25, 0) // 0 = no auto-stop
        _uiState.update { st ->
            val nextIdx = (options.indexOf(st.danceLimitMinutes) + 1) % options.size
            val nextVal = options[nextIdx]
            st.copy(
                danceLimitMinutes = nextVal,
                extrasStatus = if (nextVal > 0) "⏱ Авто-стоп танцев через $nextVal мин" else "⏱ Авто-стоп танцев выключен"
            )
        }
    }

    private fun checkDanceTimeLimit() {
        val st = _uiState.value
        if (!st.isMusicPlaying || st.danceLimitMinutes <= 0 || danceStartedAtMs <= 0L) return
        val elapsedMin = (System.currentTimeMillis() - danceStartedAtMs) / 60_000L
        if (elapsedMin >= st.danceLimitMinutes) {
            danceStartedAtMs = 0L
            skazClient.stopBackgroundMusic()
            cloudMusic.stopPlexBackground()
            cloudMusic.pauseExternalCloudPlayer()
            _uiState.update {
                it.copy(
                    isMusicPlaying = false,
                    extrasStatus = "⏱ Танцевальная пауза (${st.danceLimitMinutes} мин) завершена — музыка остановлена"
                )
            }
            speakAndLog(
                text = "Друзья, танцевальная пауза подошла к концу! Возвращаемся за стол, переводим дух и наполняем бокалы!",
                voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                preSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
                postSfxId = null,
                source = "Лимит танцев"
            )
        }
    }

    // === Personalized Party Oscars ===

    fun announcePartyOscars() {
        val state = _uiState.value
        val present = state.guests.filter { it.isPresent }.ifEmpty { state.guests }
        val cfg = state.llmConfig
        viewModelScope.launch {
            _uiState.update { it.copy(extrasStatus = "🏆 Готовим персональные «Оскары вечера»...") }
            val statsText = present.joinToString("\n") { g ->
                val pts = state.scoreboard.playerScores[g.name] ?: 0
                "- ${g.name}: тостов=${g.toastsCount}, баллов в играх=$pts, танцы=${g.likesDancing}, характер=${g.temperament.titleRu}"
            }
            val sys = "Ты весёлый и очень добрый Тамада. Вручи каждому гостю короткую, смешную и тёплую персональную номинацию «Оскар вечера» (по 1 предложению на человека, с прибауткой и без обид)."
            val usr = "Событие: ${state.eventTitle}. Гости и статистика вечера:\n$statsText"

            val aiReply: String? = when (cfg.provider) {
                LlmProviderType.RAYA_LOCAL -> rayaClient.generateReply(sys, usr)
                LlmProviderType.CHATGPT_SUBSCRIPTION -> when (val res = chatGptSubClient.generate(cfg.model, sys, usr, ReasoningEffort.NONE)) {
                    is LlmResult.Success -> res.text
                    is LlmResult.Error -> null
                }
                else -> when (val res = openAiClient.generate(cfg, sys, usr, maxTokens = 450)) {
                    is LlmResult.Success -> res.text
                    is LlmResult.Error -> null
                }
            }

            val awardsText = aiReply ?: PartyOscarsGenerator.buildOfflineAwards(present, state.scoreboard, state.secretMissions)
            speakAndLog(
                text = awardsText,
                voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                preSfxId = ru.tamada.ipc.IpcConstants.Sfx.FANFARE,
                postSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
                source = "Оскары вечера"
            )
            // Also send recap to Telegram group or guests
            val token = state.telegramConfig.botToken.trim()
            if (token.isNotBlank()) {
                val targetChat = state.telegramConfig.groupChatId?.takeIf { it.isNotBlank() }
                if (targetChat != null) {
                    telegramClient.sendMessage(token, targetChat, "🏆 Итоги и «Оскары вечера»:\n\n$awardsText")
                } else {
                    present.mapNotNull { it.telegramChatId }.distinct().forEach { chatId ->
                        telegramClient.sendMessage(token, chatId, "🏆 Итоги и «Оскары вечера»:\n\n$awardsText", withPartyKeyboard = true)
                    }
                }
            }
            _uiState.update { it.copy(extrasStatus = "🏆 Персональные «Оскары вечера» вручены!") }
        }
    }

    // === Adaptive Auto-Volume based on Room Noise dB ===

    private fun adjustAutoVolumeForRoomNoise(roomEnergyDb: Float) {
        if (!_uiState.value.autoVolumeEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastAutoVolumeAdjustMs < 6_000L) return
        lastAutoVolumeAdjustMs = now
        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            // Map room noise [-48 dB quiet .. -10 dB loud party] -> [45% .. 88%] media volume
            val norm = ((roomEnergyDb + 48f) / 38f).coerceIn(0f, 1f)
            val targetRatio = 0.45f + norm * 0.43f
            val targetVol = (maxVol * targetRatio).toInt().coerceIn(1, maxVol)
            val currentVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (kotlin.math.abs(targetVol - currentVol) >= 2) {
                val step = if (targetVol > currentVol) currentVol + 1 else currentVol - 1
                am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
            }
        }
    }

    fun onVisionSnapshot(base64Jpeg: String) {
        latestSnapshotBase64 = base64Jpeg
        val state = _uiState.value

        // Silent Auto-Photographer: save lively moments automatically without flash!
        if (autoPhotographer.shouldAutoCapture(
                enabled = state.autoPhotographerEnabled && state.isLive,
                peopleCount = state.localVision.peopleCount,
                roomEnergyDb = state.observation.roomEnergyDb
            )
        ) {
            val saved = autoPhotographer.saveSnapshotBase64(
                eventId = state.activeEventId,
                base64Jpeg = base64Jpeg,
                caption = "Авто-момент (${state.observation.audioVibeLabel})",
                isAuto = true
            )
            if (saved != null) {
                val cnt = autoPhotographer.listPhotos(state.activeEventId).size
                _uiState.update {
                    it.copy(
                        capturedPhotosCount = cnt,
                        extrasStatus = "📸 Авто-фотограф поймал весёлый момент! (всего: $cnt)"
                    )
                }
            }
        }

        val cfg = state.llmConfig
        if (!state.isLive || !cfg.enableCloudVision || !cfg.provider.supportsVision || isAnalyzingVision) {
            return
        }
        if (cfg.provider == LlmProviderType.RAYA_LOCAL) return
        if (cfg.provider == LlmProviderType.CHATGPT_SUBSCRIPTION && !chatGptSubClient.isSignedIn()) return
        if (cfg.provider.requiresApiKey && cfg.apiKey.isBlank()) return

        isAnalyzingVision = true
        viewModelScope.launch {
            try {
                val sys = "Ты глаза домашнего Тамады. Опиши кадр со стола за 1 короткое предложение на русском (макс 18 слов): сколько людей видно, их настроение (бодрые/устали/смотрят в телефон), не пустеет ли стол."
                val res = if (cfg.provider == LlmProviderType.CHATGPT_SUBSCRIPTION) {
                    chatGptSubClient.generate(
                        model = cfg.model,
                        systemPrompt = sys,
                        userPrompt = "Что сейчас происходит за столом?",
                        reasoningEffort = ReasoningEffort.NONE,
                        imageBase64Jpeg = base64Jpeg
                    )
                } else {
                    openAiClient.generate(
                        config = cfg.copy(reasoningEffort = ReasoningEffort.NONE),
                        systemPrompt = sys,
                        userPrompt = "Что сейчас происходит за столом?",
                        imageBase64Jpeg = base64Jpeg,
                        imageDetail = "low",
                        maxTokens = 70,
                        temperature = 0.3
                    )
                }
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
        val (addr, btOk) = startHostRemoteServers()
        _uiState.update {
            it.copy(
                isLive = true,
                partyStartedAtMs = now,
                elapsedMinutes = 0,
                currentPhase = PartyPhase.WARMUP,
                hostRemoteAddress = addr,
                hostBluetoothActive = btOk
            )
        }
        val primaryLang = _uiState.value.plan.scenario.languages.firstOrNull()?.code ?: "ru"
        rayaClient.startListening(ru.tamada.ipc.RayaListenConfig(language = primaryLang))
        ensureTelegramBotPollingIfConfigured()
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
                // Adaptive room-noise auto-volume
                adjustAutoVolumeForRoomNoise(audio.roomEnergyDb)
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

        // Welcome line (adapts automatically to Solo Companion mode!)
        val isSolo = _uiState.value.plan.mode == PartyMode.SOLO_COMPANION ||
            _uiState.value.plan.scenario.occasion == ru.tamada.app.domain.PartyOccasion.SOLO_EVENING
        val guestNames = _uiState.value.guests.filter { it.isPresent }.joinToString(", ") { it.name }
        val welcome = when {
            isSolo -> "Привет! Рад составить тебе компанию сегодня вечером. Наливай, устраивайся поудобнее — можем просто поболтать, чокнуться за хороший вечер или сыграть пару раундов в викторину."
            guestNames.isNotBlank() -> "Всем привет! Я ваш Тамада на ближайшие ${_uiState.value.plan.durationMinutes / 60} часа. Рад видеть за столом: $guestNames! Объявляю вечер открытым!"
            else -> "Всем привет! Я ваш домашний Тамада. Ставьте меня на штатив, наполняйте бокалы — скучать сегодня не дадим!"
        }
        speakAndLog(
            text = welcome,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = if (isSolo) ru.tamada.ipc.IpcConstants.Sfx.GLASS_CLINK else ru.tamada.ipc.IpcConstants.Sfx.FANFARE,
            postSfxId = null,
            source = if (isSolo) "Старт (Собеседник)" else "Старт вечера"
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
                checkAndFireClockReminders()
                checkMusicApprovalTimeouts()
                checkDanceTimeLimit()
                val decision = director.evaluateAutomaticTrigger(
                    plan = state.plan,
                    guests = state.guests,
                    observation = state.observation,
                    elapsedMinutes = elapsedMin,
                    secondsSinceLastHostSpeech = (nowMs - lastHostSpeechAtMs) / 1000L,
                    secondsSinceLastToast = (nowMs - lastToastAtMs) / 1000L,
                    soloProfile = state.soloProfile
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
        remoteServer.stop()
        bluetoothServer.stop()
        localAudioAnalyzer.stop()
        rayaClient.stopListening()
        skazClient.stopBackgroundMusic()
        skazClient.stop()
        _uiState.update {
            it.copy(
                isLive = false,
                dimScreenForTripod = false,
                isMusicPlaying = false,
                hostRemoteAddress = null,
                hostBluetoothActive = false
            )
        }
    }

    fun setCameraZoom(ratio: Float) {
        _uiState.update { it.copy(cameraZoomRatio = ratio.coerceIn(1f, 5f)) }
    }

    fun flipCamera() {
        _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera, cameraZoomRatio = 1f) }
    }

    fun announceGuestWantsToast(guestName: String) {
        val clean = guestName.trim().ifBlank { "наш гость" }
        skazClient.stop()
        if (_uiState.value.isMusicPlaying) {
            skazClient.setBackgroundMusicVolume(0.10f)
            cloudMusic.setPlexBackgroundVolume(0.10f)
        }
        _uiState.update { it.copy(floorState = FloorState.GuestSpeaking(clean)) }
        speakAndLog(
            text = "Внимание за стол! $clean хочет сказать тост! Друзья, передаю слово, а я замолкаю и слушаю.",
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.GLASS_CLINK,
            postSfxId = null,
            source = "Пульт -> Тост ($clean)"
        )
    }

    private fun startHostRemoteServers(): Pair<String, Boolean> {
        val statusProvider: () -> String = {
            val st = _uiState.value
            JSONObject().apply {
                put("eventTitle", st.eventTitle)
                put("isLive", st.isLive)
                put("elapsedMinutes", st.elapsedMinutes)
                put("phaseTitle", st.currentPhase.titleRu)
                put("cameraSummary", st.observation.summaryText)
                put("isMusicPlaying", st.isMusicPlaying)
                put("guests", JSONArray(st.guests.filter { it.isPresent }.map { it.name }))
            }.toString()
        }
        val commandHandler: (JSONObject) -> String = { cmd ->
            val action = cmd.optString("action", "")
            val guestName = cmd.optString("guestName", "")
            val value = cmd.optString("value", "")
            val replyMsg = when (action) {
                "guest_toast" -> {
                    announceGuestWantsToast(guestName)
                    "Объявили тост: $guestName"
                }
                "toast" -> {
                    triggerAction(PartyDirector.ActionType.TOAST)
                    "Запустили тост"
                }
                "open_floor" -> {
                    askOpenFloor()
                    "Спросили, кто хочет слово"
                }
                "gifts" -> {
                    triggerAction(PartyDirector.ActionType.GIFT_TIME)
                    "Объявили время подарков"
                }
                "game_adult" -> {
                    triggerAction(PartyDirector.ActionType.GAME_ADULT)
                    "Запустили шараду"
                }
                "game_kids" -> {
                    triggerAction(PartyDirector.ActionType.GAME_KIDS)
                    "Запустили игру для детей"
                }
                "dance" -> {
                    startDanceBreak()
                    "Запустили танцевальную паузу"
                }
                "music_toggle" -> {
                    toggleBackgroundMusic()
                    "Переключили музыку"
                }
                "silence" -> {
                    interruptHostNow()
                    "Тамада замолчал"
                }
                "zoom" -> {
                    val z = value.toFloatOrNull() ?: 1f
                    setCameraZoom(z)
                    "Зум камеры: ${z.toInt()}x"
                }
                "flip_camera" -> {
                    flipCamera()
                    "Переключили камеру"
                }
                "sfx" -> {
                    val q = when (value) {
                        "glass_clink" -> "clinking wine glasses cheers"
                        "applause" -> "warm crowd applause"
                        "laughter" -> "friendly party laughter"
                        else -> value
                    }
                    triggerSoundEffect(value, q, value)
                    "Звук: $value"
                }
                else -> "Неизвестная команда: $action"
            }
            JSONObject().put("ok", true).put("message", replyMsg).toString()
        }

        val httpAddr = remoteServer.start(viewModelScope, statusProvider, commandHandler)
        val btOk = bluetoothServer.start(viewModelScope, statusProvider, commandHandler)
        return httpAddr to btOk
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
            observation = state.observation,
            soloProfile = state.soloProfile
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
            val llmRes = if (cfg.provider == LlmProviderType.CHATGPT_SUBSCRIPTION) {
                chatGptSubClient.generate(
                    model = cfg.model,
                    systemPrompt = decision.llmSystemPrompt,
                    userPrompt = decision.llmUserPrompt,
                    reasoningEffort = cfg.reasoningEffort,
                    imageBase64Jpeg = attachedImage
                )
            } else {
                openAiClient.generate(
                    config = cfg,
                    systemPrompt = decision.llmSystemPrompt,
                    userPrompt = decision.llmUserPrompt,
                    imageBase64Jpeg = attachedImage,
                    imageDetail = "low"
                )
            }
            when (llmRes) {
                is LlmResult.Success -> {
                    line = llmRes.text
                    source = "${llmRes.providerLabel} (${cfg.model.ifBlank { cfg.provider.defaultModel }})"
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
        telegramOnboardingJob?.cancel()
        offlinePackJob?.cancel()
        remoteServer.stop()
        bluetoothServer.stop()
        localAudioAnalyzer.stop()
        cloudMusic.stopPlexBackground()
        runCatching { mediaRecorder?.release() }
        rayaClient.disconnect()
        skazClient.disconnect()
    }
}
