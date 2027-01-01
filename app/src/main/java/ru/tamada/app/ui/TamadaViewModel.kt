package ru.tamada.app.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tamada.app.PartyService
import ru.tamada.app.audio.BuiltInSfx
import ru.tamada.app.audio.CloudMusicDispatcher
import ru.tamada.app.audio.CloudMusicService
import ru.tamada.app.audio.CloudTrackInfo
import ru.tamada.app.audio.LentSounds
import ru.tamada.app.audio.LocalAudioAnalyzer
import ru.tamada.app.audio.LocalAudioMetrics
import ru.tamada.app.audio.MusicVolume
import ru.tamada.app.audio.PlexConfig
import ru.tamada.app.audio.PlexConfigStore
import ru.tamada.app.audio.PlexPlayResult
import ru.tamada.app.domain.AnswerVerdict
import ru.tamada.app.domain.BattleshipState
import ru.tamada.app.domain.DrinkInventoryItem
import ru.tamada.app.domain.EventCard
import ru.tamada.app.domain.GameCard
import ru.tamada.app.domain.FolkRounds
import ru.tamada.app.domain.GameCategory
import ru.tamada.app.domain.GameCompetitionMode
import ru.tamada.app.domain.GameJudge
import ru.tamada.app.domain.GameScoreboardState
import ru.tamada.app.domain.Guest
import ru.tamada.app.domain.GuestMood
import ru.tamada.app.domain.GuestTemperament
import ru.tamada.app.domain.HostCommand
import ru.tamada.app.domain.HostFeedItem
import ru.tamada.app.domain.MusicApprovalTimeoutPolicy
import ru.tamada.app.domain.MusicRequestStyle
import ru.tamada.app.domain.OfflineAnswerJudge
import ru.tamada.app.domain.PacingMode
import ru.tamada.app.domain.PartyDirector
import ru.tamada.app.domain.PartyGamesCatalog
import ru.tamada.app.domain.PartyLanguage
import ru.tamada.app.domain.PartyOscarsGenerator
import ru.tamada.app.domain.PartyPhase
import ru.tamada.app.domain.PartyPlan
import ru.tamada.app.domain.PartyReminder
import ru.tamada.app.domain.PendingMusicRequest
import ru.tamada.app.domain.PolyglotPhrases
import ru.tamada.app.domain.PolyglotRounds
import ru.tamada.app.domain.ReminderTarget
import ru.tamada.app.domain.RoundParser
import ru.tamada.app.domain.ScenarioSettings
import ru.tamada.app.domain.SecretMissionsCatalog
import ru.tamada.app.domain.SoloProfile
import ru.tamada.app.domain.TableObservation
import ru.tamada.app.domain.VoiceBattleshipEngine
import ru.tamada.app.domain.VoiceGameCommand
import ru.tamada.app.domain.VoiceIntents
import ru.tamada.app.domain.isUnsuitableMusicRequest
import ru.tamada.app.domain.spokenWords
import ru.tamada.app.domain.WordGames
import ru.tamada.app.ipc.HelperApp
import ru.tamada.app.ipc.HelperLink
import ru.tamada.app.ipc.HostVoice
import ru.tamada.app.ipc.PartyCommands
import ru.tamada.app.ipc.RayaBridge
import ru.tamada.app.ipc.SkazBridge
import ru.tamada.app.ipc.SkazVoice
import ru.tamada.app.ipc.SpeechText
import ru.tamada.app.llm.ChatGptSubscriptionClient
import ru.tamada.app.llm.LlmConfig
import ru.tamada.app.llm.LlmConfigStore
import ru.tamada.app.llm.LlmProviderType
import ru.tamada.app.llm.LlmResult
import ru.tamada.app.llm.ModelsFetchResult
import ru.tamada.app.llm.OpenAiCompatibleClient
import ru.tamada.app.llm.ReasoningEffort
import ru.tamada.app.remote.TamadaBluetoothServer
import ru.tamada.app.remote.TamadaRemoteServer
import ru.tamada.app.speech.Listening
import ru.tamada.app.speech.OnDeviceSpeech
import ru.tamada.app.speech.SpeechPack
import ru.tamada.app.storage.CustomGamesStorage
import ru.tamada.app.storage.EventStorage
import ru.tamada.app.storage.KnowledgeSourceManager
import ru.tamada.app.storage.VerifiedFact
import ru.tamada.app.telegram.TelegramBotClient
import ru.tamada.app.telegram.TelegramConfig
import ru.tamada.app.telegram.TelegramConfigStore
import ru.tamada.app.telegram.TelegramDiscoveredChat
import ru.tamada.app.telegram.TelegramIncomingUpdate
import ru.tamada.app.update.AppUpdater
import ru.tamada.app.update.InstallStep
import ru.tamada.app.update.ReleaseInfo
import ru.tamada.app.update.UpdateCheckResult
import ru.tamada.app.vision.AutoPhotographer
import ru.tamada.app.vision.LocalNeuralVisionEngine
import ru.tamada.app.vision.LocalVisionMetrics

/** The microphone dialog of Tamada's own recognizer. */
data class Dictation(
    val hint: String,
    val heard: String = "",
    /** The time a game gives for the answer. */
    val seconds: Int? = null,
    val progress: String? = null
)

/** What Tamada said to an answer, for those who did not catch it by ear. */
data class GameReply(val cardId: String, val text: String)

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
    val skaz: HelperLink = HelperLink(),
    val skazLendsMusic: Boolean = false,
    val skazVoices: List<SkazVoice> = emptyList(),
    val hostVoice: String = "",
    val dedMorozVoice: String = "",
    val raya: HelperLink = HelperLink(),
    val rayaHasAi: Boolean = false,
    val rayaTranslates: Boolean = false,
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
    val gameReply: GameReply? = null,
    val lastRoll: String? = null,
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
    val hostRemotePin: String = "",
    val speechModels: OnDeviceSpeech.Models = OnDeviceSpeech.Models(),
    val dictation: Dictation? = null,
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
    val cloudMusicService: CloudMusicService = CloudMusicService.NONE,
    val musicTimeoutPolicy: MusicApprovalTimeoutPolicy = MusicApprovalTimeoutPolicy.AI_CENSOR_APPROVE_60S,
    val danceLimitMinutes: Int = 15,
    val plexServerUrl: String = "",
    val plexToken: String = "",
    val plexStatus: String? = null,
    val extrasStatus: String? = null
)

class TamadaViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val lentSounds = LentSounds(File(appContext.filesDir, "skaz_sounds"))
    private val sfx = BuiltInSfx(appContext, lentSounds)
    private val hostVoice = HostVoice(appContext, sfx)
    private val skazBridge = SkazBridge(appContext, lentSounds)
    private val rayaBridge = RayaBridge(appContext)
    private val phrasesFromRaya = PhrasesFromRaya()
    private var skazJob: Job? = null
    private var rayaJob: Job? = null
    private var rayaHeldAtMs: Long = 0L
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
    private val musicPrefs = appContext.getSharedPreferences("tamada_music", Context.MODE_PRIVATE)
    private var lastAutoVolumeAdjustMs: Long = 0L
    private val autoProcessingMusicIds = mutableSetOf<Int>()
    private val lastMusicRequestByChatMs = mutableMapOf<String, Long>()
    private val pendingCustomMusicPromptChats = mutableSetOf<String>()
    private var nextMusicRequestId = 1
    private var danceStartedAtMs: Long = 0L
    // Level the current music was started with; ducking for speech is counted from it.
    private var musicTargetVolume = MusicVolume.DEFAULT
    private var externalPlayerActive = false
    // Background mood to continue with when a track ends; null for a single requested track.
    private var backgroundMood: String? = null
    private var skazMusicTurn = 0
    private val remoteServer = TamadaRemoteServer(appContext)
    private val onDeviceSpeech = OnDeviceSpeech(appContext)
    private var speechDownloadJob: Job? = null
    private var dictationJob: Job? = null
    private var speechReleaseJob: Job? = null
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
            plexToken = plexConfigStore.load().token,
            cloudMusicService = CloudMusicService.entries
                .firstOrNull { it.name == musicPrefs.getString("service", null) }
                ?: CloudMusicService.default(plexConfigStore.load()),
            musicTimeoutPolicy = MusicApprovalTimeoutPolicy.entries
                .firstOrNull { it.name == musicPrefs.getString("timeout_policy", null) }
                ?: MusicApprovalTimeoutPolicy.AI_CENSOR_APPROVE_60S,
            danceLimitMinutes = musicPrefs.getInt("dance_limit", 15)
        )
    }

    private fun persistActiveEvent() {
        val st = _uiState.value
        val saved = st.savedEvents.firstOrNull { it.id == st.activeEventId }
        val card = EventCard(
            id = st.activeEventId.ifBlank { java.util.UUID.randomUUID().toString() },
            title = st.eventTitle.ifBlank { "Мероприятие" },
            createdAtMs = saved?.createdAtMs ?: System.currentTimeMillis(),
            plan = st.plan,
            guests = st.guests
        )
        eventStorage.saveEvent(card)
        _uiState.update {
            it.copy(
                activeEventId = card.id,
                savedEvents = listOf(card) + it.savedEvents.filterNot { e -> e.id == card.id }
            )
        }
    }

    private fun refreshGuestDirectory() {
        _uiState.update { it.copy(guestDirectory = eventStorage.loadGuestDirectory()) }
    }

    /** Every way into an event goes through here, so nothing from the previous evening leaks into it. */
    private fun openEvent(event: EventCard, message: String) {
        if (_uiState.value.isLive) stopParty()
        eventStorage.setActiveEventId(event.id)
        latestSnapshotBase64 = null
        playedGameCardIds.clear()
        pendingCustomMusicPromptChats.clear()
        pendingPrivateQuestionTarget.clear()
        pendingGuestDmTarget.clear()
        lastMusicRequestByChatMs.clear()
        diceRollers.clear()
        val presentNames = event.guests.filter { it.isPresent }.map { it.name }
        _uiState.update { st ->
            st.copy(
                activeEventId = event.id,
                eventTitle = event.title,
                plan = event.plan,
                guests = event.guests,
                savedEvents = eventStorage.loadAllEvents(),
                elapsedMinutes = 0,
                currentPhase = PartyPhase.WARMUP,
                observation = TableObservation(),
                visionAiSummary = null,
                feed = emptyList(),
                capturedPhotosCount = autoPhotographer.listPhotos(event.id).size,
                recordedToastVideosCount = 0,
                secretMissions = emptyMap(),
                pendingMusicRequests = emptyList(),
                reminders = emptyList(),
                floorState = FloorState.Idle,
                isRecordingToastVideo = false,
                isTelegramOnboardingActive = false,
                telegramLotteryActive = false,
                telegramDiceRolls = emptyMap(),
                battleship = BattleshipState(),
                scoreboard = st.scoreboard.fresh(buildPlayerList(st.scoreboard.playerCount, presentNames)),
                extrasStatus = null,
                eventStatusMessage = message
            )
        }
        selectGameCategory(null)
    }
    val uiState: StateFlow<TamadaUiState> = _uiState.asStateFlow()

    private var partyTickerJob: Job? = null
    private var telegramOnboardingJob: Job? = null
    private var chatGptSignInJob: Job? = null
    private var lastTelegramUpdateId: Long = 0L
    private var telegramPollingSinceMs: Long = 0L
    private var lastHostSpeechAtMs: Long = 0L
    private var hostSpeechStartedAtMs: Long = 0L
    private var hostLineJob: Job? = null
    private var lastToastAtMs: Long = 0L
    private var mediaRecorder: MediaRecorder? = null
    // Written by the camera thread.
    @Volatile private var latestSnapshotBase64: String? = null
    @Volatile private var latestSnapshotAtMs: Long = 0L
    @Volatile private var isAnalyzingVision: Boolean = false
    private var visionAiSummaryAtMs: Long = 0L
    private var judgingCardId: String? = null
    private val wordGames = WordGames()
    private val playedGameCardIds = mutableSetOf<String>()
    private var repeatAskedForCardId: String? = null
    // Maps guest chatId -> target moderator chatId ("ALL" means all moderators) while awaiting private question text
    private val pendingPrivateQuestionTarget = mutableMapOf<String, String>()
    // Maps sender chatId -> "CHOOSE_GUEST" or recipient chatId for guest-to-guest private messages
    private val pendingGuestDmTarget = mutableMapOf<String, String>()
    // Telegram user id -> name on the lottery board; also keeps anyone from rolling twice
    private val diceRollers = mutableMapOf<String, String>()

    init {
        selectGameCategory(null)
        skazMusicTurn = fairRandom.nextInt(1000)
        PartyCommands.host = phrasesFromRaya

        viewModelScope.launch {
            hostVoice.skazState.collect { onSkazState(it) }
        }
        viewModelScope.launch {
            hostVoice.voices.collect { showVoices(it) }
        }
        viewModelScope.launch {
            onDeviceSpeech.models.collect { models -> _uiState.update { it.copy(speechModels = models) } }
        }
        viewModelScope.launch {
            hostVoice.isSpeaking.collect { speaking ->
                _uiState.update { it.copy(isSpeaking = speaking) }
                // Echo avoidance + automatic music ducking while Tamada speaks
                localAudioAnalyzer.setPausedForSpeech(speaking)
                if (!speaking) lastHostSpeechAtMs = System.currentTimeMillis()
                applyMusicVolume()
            }
        }
        cloudMusic.onTrackFinished = {
            val mood = backgroundMood
            if (mood != null && _uiState.value.isMusicPlaying) {
                playMood(mood)
            } else {
                _uiState.update { it.copy(isMusicPlaying = false) }
            }
        }
    }

    // === Skaz and Raya ===

    private var isOnScreen = false

    /** Each time Tamada comes to the screen it looks for the other apps: one may just have been installed or updated. */
    fun onShown() {
        isOnScreen = true
        hostVoice.connect()
        findRaya()
        if (PartyCommands.takeStart()) startParty()
    }

    fun onHidden() {
        isOnScreen = false
    }

    private fun onSkazState(voice: HelperLink.State) {
        skazJob?.cancel()
        _uiState.update {
            it.copy(
                skaz = HelperLink(
                    voice,
                    when (voice) {
                        HelperLink.State.MISSING -> "не установлен, говорит голос телефона"
                        HelperLink.State.CONNECTING -> "подключаюсь…"
                        HelperLink.State.LIMITED -> "установлен, но русский голос в нём не скачан"
                        HelperLink.State.CONNECTED -> "говорит за Тамаду"
                    }
                ),
                skazLendsMusic = false
            )
        }
        if (voice != HelperLink.State.CONNECTED && voice != HelperLink.State.LIMITED) return
        skazJob = viewModelScope.launch {
            val lends = skazBridge.info()?.lendsMusic == true
            _uiState.update {
                it.copy(
                    skazLendsMusic = lends,
                    skaz = it.skaz.copy(detailRu = it.skaz.detailRu + if (lends) ", даёт музыку и звуки" else ". Музыка и звуки появятся после его обновления"),
                    // Nobody has chosen a player yet, and this one is at hand.
                    cloudMusicService = if (lends && it.cloudMusicService == CloudMusicService.NONE && !musicPrefs.contains("service")) {
                        CloudMusicService.SKAZ
                    } else {
                        it.cloudMusicService
                    }
                )
            }
            hostVoice.describeVoices(skazBridge.voices())
            if (lends) skazBridge.borrowSounds()
        }
    }

    private fun showVoices(voices: List<SkazVoice>) {
        _uiState.update {
            it.copy(
                skazVoices = voices,
                hostVoice = hostVoice.voiceOf(ru.tamada.ipc.IpcConstants.Voices.TAMADA),
                dedMorozVoice = hostVoice.voiceOf(ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ)
            )
        }
    }

    fun selectVoice(personaId: String, voiceName: String) {
        hostVoice.setVoice(personaId, voiceName)
        showVoices(_uiState.value.skazVoices)
        if (isGuestSpeaking()) return
        hostVoice.stop()
        hostVoice.speak(
            if (personaId == ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ) "Здравствуйте, ребятишки! Дед Мороз уже в пути." else "Добрый вечер, друзья! Сегодня веду я.",
            personaId
        )
    }

    private fun findRaya() {
        if (rayaJob?.isActive == true) return
        if (!HelperApp.RAYA.isInstalled(appContext)) {
            _uiState.update { it.copy(raya = HelperLink(detailRu = "не установлена"), rayaHasAi = false, rayaTranslates = false) }
            return
        }
        rayaJob = viewModelScope.launch {
            if (!_uiState.value.raya.isInstalled) _uiState.update { it.copy(raya = HelperLink(HelperLink.State.CONNECTING, "подключаюсь…")) }
            val info = rayaBridge.info()
            _uiState.update {
                it.copy(
                    raya = when {
                        info == null -> HelperLink(HelperLink.State.LIMITED, "установлена, но эту версию нужно обновить")
                        info.aiRu.isBlank() -> HelperLink(HelperLink.State.CONNECTED, "передаёт команды голосом. ИИ в ней не настроен")
                        else -> HelperLink(HelperLink.State.CONNECTED, "передаёт команды голосом, отвечает её ИИ: ${info.aiRu}")
                    },
                    rayaHasAi = info?.aiRu?.isNotBlank() == true,
                    rayaTranslates = info?.translates == true
                )
            }
            if (info != null && _uiState.value.isLive) holdRaya()
        }
    }

    /** During a party the microphone is Tamada's; Raya still comes when she is touched or her button is pressed. */
    private fun holdRaya(nowMs: Long = System.currentTimeMillis()) {
        rayaHeldAtMs = nowMs
        rayaBridge.holdMicrophone(true)
    }

    private inner class PhrasesFromRaya : PartyCommands.Host {
        override val isLive get() = _uiState.value.isLive

        override fun onPhrase(text: String, isNamed: Boolean): PartyCommands.Outcome {
            val phrase = VoiceIntents.withoutWakeWord(text)
            val command = VoiceIntents.hostCommand(phrase)
            if (command == HostCommand.START && isNamed && !isLive && !isOnScreen) return PartyCommands.startWhenShown()
            if (command != null && (isNamed || isLive)) return PartyCommands.Outcome(true, obey(command))
            if (!isNamed && !isLive) return PartyCommands.Outcome(false)
            val floor = _uiState.value.floorState
            if (floor == FloorState.Idle) {
                if (handleVoiceGameCommand(phrase)) return PartyCommands.Outcome(true)
                if (!isNamed) return PartyCommands.Outcome(false)
                replyToSpeech(phrase, null)
                return PartyCommands.Outcome(true)
            }
            if (!isNamed) return PartyCommands.Outcome(false)
            handleInteractiveTranscript(phrase, null, calledByName = true)
            return PartyCommands.Outcome(true)
        }
    }

    /** @return what Raya says; empty when the host itself is heard */
    private fun obey(command: HostCommand): String {
        if (isGuestSpeaking() && command in setOf(
                HostCommand.TOAST, HostCommand.OPEN_FLOOR, HostCommand.ADULT_GAME, HostCommand.KIDS_GAME, HostCommand.GIFTS, HostCommand.DANCE
            )
        ) return "Сейчас говорит гость."
        when (command) {
            HostCommand.START -> if (isLive()) return "Вечер уже идёт." else startParty()
            HostCommand.STOP -> if (isLive()) stopParty().also { return "Вечер закончен." } else return "Вечер ещё не начат."
            HostCommand.TOAST -> triggerAction(PartyDirector.ActionType.TOAST)
            HostCommand.OPEN_FLOOR -> askOpenFloor()
            HostCommand.ADULT_GAME -> triggerAction(PartyDirector.ActionType.GAME_ADULT)
            HostCommand.KIDS_GAME -> triggerAction(PartyDirector.ActionType.GAME_KIDS)
            HostCommand.GIFTS -> triggerAction(PartyDirector.ActionType.GIFT_TIME)
            HostCommand.DANCE -> startDanceBreak()
            HostCommand.MUSIC_ON -> if (!_uiState.value.isMusicPlaying) {
                toggleBackgroundMusic()
                if (!hasMusicSource()) return "Тамаде нечем играть музыку."
            }
            HostCommand.MUSIC_OFF -> stopMusic()
            HostCommand.SILENCE -> interruptHostNow()
        }
        return ""
    }

    private fun isLive() = _uiState.value.isLive

    private fun isSoloEvening(state: TamadaUiState = _uiState.value): Boolean = state.plan.isSolo

    /** One question to whichever LLM is selected; null when it is unavailable. */
    private suspend fun askLlm(
        system: String,
        user: String,
        maxTokens: Int,
        effort: ReasoningEffort = ReasoningEffort.NONE,
        temperature: Double = 0.85
    ): String? {
        val cfg = _uiState.value.llmConfig
        val reply = when (cfg.provider) {
            LlmProviderType.RAYA_LOCAL -> null
            LlmProviderType.CHATGPT_SUBSCRIPTION ->
                (chatGptSubClient.generate(cfg.model, system, user, effort) as? LlmResult.Success)?.text
            else -> (openAiClient.generate(
                config = cfg.copy(reasoningEffort = effort),
                systemPrompt = system,
                userPrompt = user,
                maxTokens = maxTokens,
                temperature = temperature
            ) as? LlmResult.Success)?.text
        }
        // Chosen or not, Raya's AI is better than none.
        return reply ?: askRaya(system, user, maxTokens)
    }

    private suspend fun askRaya(system: String, user: String, maxTokens: Int = 180): String? =
        if (_uiState.value.rayaHasAi) rayaBridge.generateReply(system, user, maxTokens) else null

    private fun handleInteractiveTranscript(rawText: String, detectedSpeaker: String?, calledByName: Boolean) {
        when (val floor = _uiState.value.floorState) {
            is FloorState.GuestSpeaking -> {
                // Nothing said during a toast is a command; only its closing words matter.
                if (VoiceIntents.endsToast(rawText)) finishGuestFloorAndThank()
                return
            }
            is FloorState.AskingOpenFloor -> {
                val named = guestNamedIn(rawText)
                if (named != null || VoiceIntents.volunteersToSpeak(rawText)) {
                    val onlyAdult = _uiState.value.guests.filter { it.isPresent && !it.isChild }.singleOrNull()?.name
                    val candidate = detectedSpeaker ?: named ?: onlyAdult
                    if (candidate != null) {
                        askGuestConfirmation(candidate, floor.forChildPoem)
                    } else {
                        say("Слышу желающего! Назовите, пожалуйста, своё имя.", "Интерактив")
                    }
                    return
                }
            }
            is FloorState.ConfirmingGuest -> when (VoiceIntents.confirmation(rawText)) {
                true -> {
                    confirmGuestFloor(floor.candidateName)
                    return
                }
                false -> {
                    declineGuestFloor()
                    return
                }
                null -> Unit
            }
            is FloorState.Idle -> Unit
        }

        val phrase = VoiceIntents.withoutWakeWord(rawText)
        if (handleVoiceGameCommand(phrase)) return
        // At a table the host answers only when called by name; alone with one person it is a conversation.
        if (calledByName || isSoloEvening()) replyToSpeech(phrase, detectedSpeaker)
    }

    private fun guestNamedIn(rawText: String): String? {
        val words = spokenWords(rawText)
        return _uiState.value.guests.firstOrNull { g ->
            val name = spokenWords(g.name)
            g.isPresent && name.isNotEmpty() && words.windowed(name.size).any { it == name }
        }?.name
    }

    private fun replyToSpeech(phrase: String, speaker: String?) {
        if (phrase.isBlank()) {
            triggerAction(PartyDirector.ActionType.SILENCE_BREAKER)
            return
        }
        val base = decisionFor(PartyDirector.ActionType.SILENCE_BREAKER)
        val who = speaker ?: if (isSoloEvening()) "Собеседник" else "Гость"
        launchHostLine(
            base.copy(
                preSfxId = null,
                postSfxId = null,
                llmUserPrompt = "$who обращается к тебе: «$phrase». Ответь по существу и коротко, без объявлений на весь стол.",
                fallbackLine = "Слышу вас! Без связи с ИИ поддержать разговор не смогу, зато могу бросить кубик, монетку или открыть следующую карточку."
            )
        )
    }

    private fun say(text: String, source: String, voiceId: String = ru.tamada.ipc.IpcConstants.Voices.TAMADA) =
        speakAndLog(text = text, voiceId = voiceId, preSfxId = null, postSfxId = null, source = source)

    fun interruptHostNow() {
        hostLineJob?.cancel()
        hostVoice.stop()
    }

    fun askOpenFloor() {
        if (isGuestSpeaking()) return
        _uiState.update { it.copy(floorState = FloorState.AskingOpenFloor()) }
        triggerAction(PartyDirector.ActionType.OPEN_FLOOR)
    }

    private fun isGuestSpeaking() = _uiState.value.floorState is FloorState.GuestSpeaking

    /** «Это не я»: the question stays open for everyone else. */
    fun declineGuestFloor() {
        val asked = _uiState.value.floorState as? FloorState.ConfirmingGuest ?: return
        _uiState.update { it.copy(floorState = FloorState.AskingOpenFloor(asked.forChildPoem)) }
        say("Ой, прошу прощения! Представьтесь, пожалуйста, кто хочет взять слово?", "Интерактив")
    }

    fun cancelFloor() {
        if (!isGuestSpeaking()) _uiState.update { it.copy(floorState = FloorState.Idle) }
    }

    fun askGuestConfirmation(candidateName: String, forChildPoem: Boolean = false) {
        _uiState.update { it.copy(floorState = FloorState.ConfirmingGuest(candidateName, forChildPoem)) }
        say("А это вы, $candidateName? Хотите взять слово? Я вас правильно понял?", "Подтверждение гостя")
    }

    fun startChildPoemRecording() {
        if (isGuestSpeaking()) return
        val kids = _uiState.value.guests.filter { it.isChild && it.isPresent }
        if (kids.size == 1) {
            confirmGuestFloor(kids.first().name, isChildPoem = true)
        } else {
            // Multiple kids or no child named yet -> let adult moderator pick who recites!
            _uiState.update {
                it.copy(
                    floorState = FloorState.AskingOpenFloor(forChildPoem = true),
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
        val forPoem = isChildPoem || when (val floor = _uiState.value.floorState) {
            is FloorState.AskingOpenFloor -> floor.forChildPoem
            is FloorState.ConfirmingGuest -> floor.forChildPoem
            else -> false
        }
        val isChild = forPoem || isChildGuest(guestName)
        giveFloor(
            guestName = guestName,
            isChild = isChild,
            announcement = if (isChild) {
                "Ой, молодец, $guestName! Дедушка Мороз внимательно слушает твой стишок — начинай!"
            } else {
                "Отлично, $guestName, слово ваше! Я замолкаю и не перебиваю."
            },
            preSfxId = if (isChild) ru.tamada.ipc.IpcConstants.Sfx.MAGIC_CHIME else null,
            source = if (isChild) "Стих Деду Морозу" else "Слово гостю"
        )
    }

    private fun isChildGuest(name: String): Boolean {
        val st = _uiState.value
        val guest = st.guests.firstOrNull { it.name.equals(name, ignoreCase = true) }
        return guest?.isChild ?: st.plan.isForKids
    }

    private fun giveFloor(guestName: String, isChild: Boolean, announcement: String, preSfxId: String?, source: String) {
        interruptHostNow()
        val record = _uiState.value.isLive && _uiState.value.autoRecordToastVideo
        _uiState.update {
            it.copy(
                floorState = FloorState.GuestSpeaking(guestName, isChildPoem = isChild),
                cameraZoomRatio = 2f, // Auto-focus / optical zoom 2x on the speaker!
                isRecordingToastVideo = record,
                extrasStatus = if (record) {
                    if (isChild) "🎅 Запись стишка ($guestName) под присмотром взрослого + зум 2x"
                    else "🎥 Авто-запись видео тоста ($guestName) + зум 2x"
                } else it.extrasStatus
            )
        }
        applyMusicVolume()
        if (externalPlayerActive) cloudMusic.pauseExternalCloudPlayer()
        speakAndLog(
            text = announcement,
            voiceId = if (isChild) ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ else ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = preSfxId,
            postSfxId = null,
            source = source
        )
    }

    fun finishGuestFloorAndThank() {
        val speaking = _uiState.value.floorState as? FloorState.GuestSpeaking ?: return
        val name = speaking.guestName
        val isChild = speaking.isChildPoem

        if (isChild) {
            sfx.play(ru.tamada.ipc.IpcConstants.Sfx.MAGIC_CHIME, 0.95f)
        } else {
            sfx.play(ru.tamada.ipc.IpcConstants.Sfx.GLASS_CLINK, 0.95f)
        }
        _uiState.update { state ->
            state.copy(
                floorState = FloorState.Idle,
                isRecordingToastVideo = false, // Stop & save video automatically!
                cameraZoomRatio = 1f,          // Return smoothly to wide table view!
                guests = state.guests.map { g ->
                    if (!isChild && g.name.equals(name, ignoreCase = true)) g.copy(toastsCount = g.toastsCount + 1) else g
                }
            )
        }
        if (!isChild) countToastDrinks()
        applyMusicVolume()
        if (externalPlayerActive && _uiState.value.isMusicPlaying) cloudMusic.resumeExternalCloudPlayer()
        persistActiveEvent()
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

    /** A toast was made, by a guest or by the host: the next scheduled one is counted from now. */
    private fun countToastDrinks() {
        lastToastAtMs = System.currentTimeMillis()
        _uiState.update { state ->
            val drinkers = state.guests.count { it.isPresent && !it.isChild && it.drinksAlcohol && it.mood != GuestMood.AWAY }
            state.copy(
                plan = state.plan.copy(
                    drinks = state.plan.drinks.mapIndexed { idx, d ->
                        if (idx == 0) d.copy(consumedServings = d.consumedServings + drinkers) else d
                    }
                )
            )
        }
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

    fun triggerSoundEffect(sfxId: String, displayLabel: String) {
        sfx.play(sfxId, 0.95f)
        val item = HostFeedItem(
            voiceId = "sfx",
            preSfxId = sfxId,
            text = "🎵 Звуковой эффект: $displayLabel",
            source = "Звуковой эффект"
        )
        _uiState.update { it.copy(feed = listOf(item) + it.feed.take(29)) }
    }

    fun toggleBackgroundMusic() {
        if (_uiState.value.isMusicPlaying) {
            stopMusic()
            return
        }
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
        startMoodMusic(moodQuery, MusicVolume.DEFAULT)
    }

    /**
     * Starts background music from a source that can play without leaving the app: Skaz, otherwise Plex.
     * @return false when neither is available, so nobody is told about music that will not sound.
     */
    private fun startMoodMusic(mood: String, volume: Float): Boolean {
        stopMusic()
        musicTargetVolume = volume
        if (!hasMusicSource()) {
            _uiState.update {
                it.copy(extrasStatus = "🎵 Нет источника фоновой музыки: установите Skaz или укажите Plex в ⚙️ Настройках")
            }
            return false
        }
        playMood(mood)
        return true
    }

    private fun hasPlex(st: TamadaUiState = _uiState.value) = st.plexServerUrl.isNotBlank() && st.plexToken.isNotBlank()

    private fun hasMusicSource(st: TamadaUiState = _uiState.value) = st.skazLendsMusic || hasPlex(st)

    /** The owner's own library goes first when it was chosen for the party; what is silent gives way to the other. */
    private fun playMood(mood: String) {
        backgroundMood = mood
        viewModelScope.launch {
            val st = _uiState.value
            val sources = listOfNotNull(
                CloudMusicService.SKAZ.takeIf { st.skazLendsMusic },
                CloudMusicService.PLEX.takeIf { hasPlex(st) }
            ).sortedByDescending { it == st.cloudMusicService }
            val problems = mutableListOf<String>()
            for (source in sources) {
                val res = if (source == CloudMusicService.SKAZ) playSkaz(mood) else playPlex(mood)
                if (res.cancelled) return@launch
                if (res.started) {
                    _uiState.update { it.copy(isMusicPlaying = true, extrasStatus = "${source.labelRu} играет: ${res.trackTitle}") }
                    applyMusicVolume()
                    return@launch
                }
                problems += "${source.labelRu}: ${res.errorMessage}"
            }
            _uiState.update { it.copy(isMusicPlaying = false, extrasStatus = "⚠️ " + problems.joinToString("; ")) }
        }
    }

    private suspend fun playSkaz(mood: String): PlexPlayResult =
        cloudMusic.playLentInBackground(currentMusicLevel()) { skazBridge.music(mood, skazMusicTurn++) }

    private fun currentMusicLevel(st: TamadaUiState = _uiState.value) =
        MusicVolume.effective(musicTargetVolume, st.isSpeaking, isGuestSpeaking() || st.dictation != null)

    private suspend fun playPlex(query: String): PlexPlayResult {
        val st = _uiState.value
        return cloudMusic.searchAndPlayPlexInBackground(
            serverUrl = st.plexServerUrl,
            token = st.plexToken,
            query = query,
            volume = currentMusicLevel(st)
        )
    }

    private fun stopMusic() {
        danceStartedAtMs = 0L
        backgroundMood = null
        cloudMusic.stopPlexBackground()
        if (externalPlayerActive) cloudMusic.pauseExternalCloudPlayer()
        externalPlayerActive = false
        _uiState.update { it.copy(isMusicPlaying = false) }
    }

    private fun applyMusicVolume() {
        val st = _uiState.value
        if (!st.isMusicPlaying) return
        cloudMusic.setPlexBackgroundVolume(currentMusicLevel(st))
    }

    private fun availableCards(category: GameCategory?): List<GameCard> {
        val state = _uiState.value
        val languages = languagesInPlay(state)
        return PartyGamesCatalog.filtered(
            category,
            allow18Plus = state.plan.scenario.safeFor(state.guests).isAdult18Plus,
            soloOnly = isSoloEvening(state),
            extraCards = customGamesStorage.loadAll() + PolyglotRounds.cards(languages) + FolkRounds.cards(languages) +
                wordGames.cards(languages, tableLanguages(state), state.scoreboard.level).map { it.inLanguages(languages) }
        )
    }

    private fun tableLanguages(state: TamadaUiState = _uiState.value): List<PartyLanguage> =
        state.scoreboard.tableLanguages(state.plan.scenario.languages.ifEmpty { listOf(PartyLanguage.RU) })

    /** The player whose turn it is hears the round in their own language, a whole table in all of its languages. */
    private fun languagesInPlay(state: TamadaUiState = _uiState.value): List<PartyLanguage> =
        state.scoreboard.activePlayerLanguage?.let { listOf(it) }
            ?: state.plan.scenario.languages.ifEmpty { listOf(PartyLanguage.RU) }

    /** Rounds written for the languages in play; Russian-only ones are the last resort, they have to be translated by AI. */
    private fun List<GameCard>.understoodBy(languages: List<PartyLanguage>): List<GameCard> =
        if (languages == listOf(PartyLanguage.RU)) this else filter { it.polyglot != null }.ifEmpty { this }

    /** Shows the round on screen in the languages of whoever plays now. */
    private fun relabelActiveCard() {
        _uiState.update { it.copy(activeGameCard = it.activeGameCard?.inLanguages(languagesInPlay(it))) }
    }

    /** A Russian-only round on the screen gives way to one that the players understand. */
    private fun onPlayerLanguagesChanged() {
        relabelActiveCard()
        val st = _uiState.value
        val card = st.activeGameCard ?: return
        if (card.polyglot != null || st.showGameAnswer || !needsTranslation(card.prompt, languagesInPlay(st))) return
        val next = availableCards(st.selectedGameCategory).firstOrNull { it.polyglot != null && it.id !in playedGameCardIds }
        if (next != null) _uiState.update { it.copy(activeGameCard = next) }
    }

    fun cyclePlayerLanguage(seat: Int) {
        _uiState.update { st ->
            val now = st.scoreboard.playerLanguages[seat]
            val all = PartyLanguage.entries
            val next = all[(now?.let { all.indexOf(it) + 1 } ?: 0) % all.size]
            st.copy(scoreboard = st.scoreboard.copy(playerLanguages = st.scoreboard.playerLanguages + (seat to next)))
        }
        onPlayerLanguagesChanged()
    }

    fun selectGameCategory(category: GameCategory?) {
        val cards = availableCards(category).understoodBy(languagesInPlay())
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
        val pool = availableCards(state.selectedGameCategory).understoodBy(languagesInPlay(state))
        var unplayed = pool.filter { it.id !in playedGameCardIds }
        if (unplayed.isEmpty()) {
            playedGameCardIds.clear()
            unplayed = pool.filter { it.id != state.activeGameCard?.id }.ifEmpty { pool }
        }
        _uiState.update { it.copy(activeGameCard = unplayed.randomOrNull(), showGameAnswer = false) }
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
                        "⚠️ Не удалось прочитать файл (поддерживаются .txt и .md)"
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
        if (category.madeByTamada) {
            _uiState.update { it.copy(offlinePackStatus = "«${category.titleRu}»: запас не нужен, Тамада играет в это сам и без интернета") }
            return
        }
        launchChunkedOfflineGeneration(listOf(category to count))
    }

    /**
     * Generates a full "Flight / Cruise Mega-Pack" (~150+ rounds across all active game categories)
     * in one tap so a small group or solo traveler has hours of offline voice games.
     */
    fun generateFlightCruiseMegaPack() {
        if (_uiState.value.isGeneratingGameRound) return
        val state = _uiState.value
        val isSolo = isSoloEvening(state)
        val allow18 = state.plan.scenario.safeFor(state.guests).isAdult18Plus
        val categories = GameCategory.entries.filter { cat ->
            (!isSolo || cat.soloFriendly) && !cat.madeByTamada &&
                (allow18 || cat != GameCategory.DRINKING_GAMES)
        }
        val plan = categories.map { it to 15 }
        launchChunkedOfflineGeneration(plan)
    }

    private fun launchChunkedOfflineGeneration(plan: List<Pair<GameCategory, Int>>) {
        val totalTarget = plan.sumOf { it.second }.coerceAtLeast(1)
        val state = _uiState.value
        val sc = state.plan.scenario.safeFor(state.guests)
        val langs = sc.languages.ifEmpty { listOf(PartyLanguage.RU) }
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

                    // 20 rounds take about 2000 tokens in one language, and every extra language adds as much again.
                    val reply = askLlm(sys, usr, maxTokens = (2500 * langs.size).coerceAtMost(8000))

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

                    val parsed = RoundParser.parsePack(reply)
                        .filter { round -> recentPrompts.none { it.equals(round.prompt, ignoreCase = true) } }
                        .map { round ->
                            GameCard(
                                id = "pack_${System.currentTimeMillis()}_${fairRandom.nextInt(100000)}",
                                category = category,
                                prompt = round.prompt,
                                answerOrHint = round.answer,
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
                    offlinePackStatus = if (anySuccess) {
                        "✅ Готово в дорогу! Добавлено +$generatedSoFar раундов (всего в офлайн-запасе: $finalTotal)"
                    } else {
                        "⚠️ ИИ ответил не по формату — ни одного раунда не сохранено. Попробуйте другую модель в ⚙️ Настройках"
                    }
                )
            }
        }
    }

    fun toggleGameLanguage(lang: ru.tamada.app.domain.PartyLanguage) {
        _uiState.update { st ->
            val current = st.plan.scenario.languages.ifEmpty { listOf(PartyLanguage.RU) }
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
        onPlayerLanguagesChanged()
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
            st.copy(scoreboard = st.scoreboard.fresh(buildPlayerList(st.scoreboard.playerCount, presentNames)))
        }
    }

    fun announceGameFinalResults() {
        speakAndLog(
            text = _uiState.value.scoreboard.finalResult(tableLanguages()),
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.FANFARE,
            postSfxId = ru.tamada.ipc.IpcConstants.Sfx.APPLAUSE,
            source = "Итоги игры"
        )
    }

    /** The table says who has won the contest on the screen; null is a draw. */
    fun finishContest(winner: String?) {
        val card = _uiState.value.activeGameCard?.takeIf { it.isContest } ?: return
        // One contest gives one point, however many times the button is pressed.
        if (_uiState.value.showGameAnswer) return
        _uiState.update { it.copy(scoreboard = it.scoreboard.afterContest(winner), showGameAnswer = true) }
        val languages = tableLanguages()
        val board = _uiState.value.scoreboard
        val outcome = PolyglotPhrases.inEach(languages) { lang ->
            winner?.let { PolyglotPhrases.contestWonBy(lang, it) } ?: PolyglotPhrases.draw(lang)
        }
        speakAndLog(
            text = if (board.isFinished) outcome + "\n\n" + board.finalResult(languages) else outcome,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.CORRECT.takeIf { winner != null },
            postSfxId = ru.tamada.ipc.IpcConstants.Sfx.FANFARE.takeIf { board.isFinished },
            source = "Конкурс"
        )
    }

    private fun buildPlayerList(count: Int, guestNames: List<String>): List<String> {
        return List(count.coerceAtLeast(1)) { idx ->
            guestNames.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: "Игрок ${idx + 1}"
        }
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
        val langs = languagesInPlay()
        // The turn may have passed to somebody who plays in another language.
        relabelActiveCard()
        val card = _uiState.value.activeGameCard ?: return
        val sb = _uiState.value.scoreboard
        val turnPrefix = if (sb.mode == GameCompetitionMode.INDIVIDUAL_TURNS) {
            PolyglotPhrases.inEach(langs.take(1)) { PolyglotPhrases.yourTurn(it, sb.activePlayerName) } + " "
        } else {
            ""
        }
        val voice = if (card.category == GameCategory.KIDS_RIDDLES) {
            ru.tamada.ipc.IpcConstants.Voices.DED_MOROZ
        } else {
            ru.tamada.ipc.IpcConstants.Voices.TAMADA
        }

        // If multilingual party and this built-in card isn't translated yet, translate on-the-fly!
        val needsTranslation = card.polyglot == null && needsTranslation(card.prompt, langs)
        if (needsTranslation) {
            viewModelScope.launch {
                val translatedPrompt = translateTextToPartyLanguages(card.prompt, langs) ?: card.prompt
                val translatedAnswer = card.answerOrHint?.let { ans ->
                    translateTextToPartyLanguages(ans, langs) ?: ans
                }
                // The table may have moved on to another card while this one was being translated.
                if (_uiState.value.activeGameCard?.id != card.id) return@launch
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
        val langs = languagesInPlay()
        val card = _uiState.value.activeGameCard?.inLanguages(langs) ?: return
        val answer = card.answerOrHint ?: return
        _uiState.update { it.copy(showGameAnswer = true) }

        val needsTranslation = card.polyglot == null && needsTranslation(answer, langs)
        if (needsTranslation) {
            viewModelScope.launch {
                val translated = translateTextToPartyLanguages(answer, langs) ?: answer
                if (_uiState.value.activeGameCard?.id != card.id) return@launch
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

    /** A Russian text for people who play in other languages too, or in another one only. */
    private fun needsTranslation(text: String, languages: List<PartyLanguage>): Boolean {
        val foreign = languages - PartyLanguage.RU
        if (foreign.all { "[${it.code.uppercase()}]" in text }) return false
        return languages.size > 1 || text.any { it in 'а'..'я' }
    }

    private suspend fun translateTextToPartyLanguages(
        text: String,
        langs: List<ru.tamada.app.domain.PartyLanguage>
    ): String? {
        val fmt = langs.joinToString(" / ") { "[${it.code.uppercase()}] перевод на ${it.promptName}" }
        val sys = "Ты синхронный переводчик ведущего вечеринки. Верни переданный текст на всех языках компании в одну строку строго в формате: $fmt. Без лишних пояснений."
        return askLlm(sys, text, maxTokens = (160 + text.length * langs.size).coerceAtMost(2000), temperature = 0.3)
            ?: translateOffline(text, langs)
    }

    fun generateAiGameRound() {
        if (_uiState.value.isGeneratingGameRound) return
        val state = _uiState.value
        val category = state.selectedGameCategory ?: GameCategory.TRUTH_OR_FAKE
        if (category.madeByTamada) return nextGameCard()
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingGameRound = true) }
            val sc = state.plan.scenario.safeFor(state.guests)
            val langs = sc.languages.ifEmpty { listOf(PartyLanguage.RU) }
            val langInstruction = if (langs.size > 1) {
                "Мультиязычная компания (${langs.joinToString(", ") { it.promptName }}): напиши задание коротко на всех этих языках! "
            } else if (langs.first() != PartyLanguage.RU) {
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

            val reply = askLlm(sys, usr, maxTokens = 400 * langs.size, effort = state.llmConfig.reasoningEffort)

            if (reply != null) {
                val round = RoundParser.parseSingle(reply)
                val aiCard = GameCard(
                    id = "ai_${System.currentTimeMillis()}",
                    category = category,
                    prompt = round.prompt,
                    answerOrHint = round.answer,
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
                _uiState.update {
                    it.copy(
                        isGeneratingGameRound = false,
                        offlinePackStatus = "⚠️ ИИ не ответил — открыли карточку из встроенного запаса"
                    )
                }
                nextGameCard()
            }
        }
    }

    /** Without any AI Raya's translator still works, and without the internet too. All languages or nothing: half a table must not be left out. */
    private suspend fun translateOffline(text: String, langs: List<PartyLanguage>): String? {
        if (!_uiState.value.rayaTranslates) return null
        return langs.map { lang ->
            val said = if (lang == PartyLanguage.RU) text else rayaBridge.translate(text, lang.code) ?: return null
            "[${lang.code.uppercase()}] $said"
        }.joinToString(" / ")
    }

    fun rollDice(count: Int = 1) {
        val n = count.coerceIn(1, 2)
        val dice = List(n) { fairRandom.nextInt(6) + 1 }
        val result = PolyglotPhrases.inEach(languagesInPlay()) { PolyglotPhrases.rolled(it, dice) }
        _uiState.update { it.copy(lastRoll = result) }
        speakAndLog(
            text = result,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = soundOr(ru.tamada.ipc.IpcConstants.Sfx.DICE),
            postSfxId = null,
            source = "Честный бросок"
        )
    }

    fun flipCoin() {
        val heads = fairRandom.nextBoolean()
        val result = PolyglotPhrases.inEach(languagesInPlay()) { PolyglotPhrases.coin(it, heads) }
        _uiState.update { it.copy(lastRoll = result) }
        speakAndLog(
            text = result,
            voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
            preSfxId = soundOr(ru.tamada.ipc.IpcConstants.Sfx.COIN),
            postSfxId = null,
            source = "Монетка"
        )
    }

    private fun soundOr(sfxId: String, otherwise: String = ru.tamada.ipc.IpcConstants.Sfx.DRUMROLL) =
        if (sfx.has(sfxId)) sfxId else otherwise

    /**
     * Handles voice commands & spoken game answers (both from Raya STT and the Games mic button).
     */
    fun handleVoiceGameCommand(rawText: String, asAnswer: Boolean = false): Boolean {
        // Voice Battleship coordinate firing (e.g., "Б3", "А1", "Д5") when a match is active
        if (_uiState.value.battleship.active && _uiState.value.battleship.winner == null) {
            val coord = VoiceBattleshipEngine.parseCoordinate(rawText)
            if (coord != null) {
                fireBattleshipAt(coord.first, coord.second)
                return true
            }
        }
        when (VoiceIntents.gameCommand(rawText, asAnswer)) {
            VoiceGameCommand.ROLL_ONE -> rollDice(1)
            VoiceGameCommand.ROLL_TWO -> rollDice(2)
            VoiceGameCommand.FLIP_COIN -> flipCoin()
            VoiceGameCommand.NEXT_CARD -> {
                nextGameCard()
                speakActiveGameCard()
            }
            VoiceGameCommand.REVEAL_ANSWER -> revealAndSpeakGameAnswer()
            null -> return false
        }
        return true
    }

    fun submitSpokenGameAnswer(
        spokenText: String,
        spokenLang: ru.tamada.app.domain.PartyLanguage? = null
    ) {
        if (spokenText.isBlank() || handleVoiceGameCommand(spokenText, asAnswer = true)) return
        val card = _uiState.value.activeGameCard ?: return
        if (judgingCardId == card.id) return
        val langs = languagesInPlay()
        if (_uiState.value.showGameAnswer && (card.answerOrHint != null || card.polyglot != null)) {
            val reply = PolyglotPhrases.inEach(langs, PolyglotPhrases::alreadyAnswered)
            _uiState.update { it.copy(gameReply = GameReply(card.id, reply)) }
            say(reply, "Игра")
            return
        }
        judgingCardId = card.id

        viewModelScope.launch {
            val judged = try {
                if (card.polyglot != null) {
                    OfflineAnswerJudge.judge(spokenText, card, langs, mayAskAgain = repeatAskedForCardId != card.id)
                        .also { if (it.verdict == null) repeatAskedForCardId = card.id }
                } else askLlm(
                    system = GameJudge.systemPrompt(card, langs),
                    user = GameJudge.userPrompt(card, spokenText, spokenLang),
                    maxTokens = 220 * langs.size,
                    temperature = 0.5
                )?.let { GameJudge.parse(it, card) } ?: GameJudge.offline(card, spokenText)
            } finally {
                judgingCardId = null
            }

            val verdict = judged.verdict
            if (verdict != null) {
                repeatAskedForCardId = null
                _uiState.update { st ->
                    st.copy(
                        scoreboard = st.scoreboard.afterRound(verdict),
                        showGameAnswer = st.showGameAnswer || st.activeGameCard?.id == card.id
                    )
                }
            }
            val board = _uiState.value.scoreboard
            val finishedMatch = verdict != null && board.isFinished
            val scoreNote = when {
                finishedMatch -> "\n\n" + board.finalResult(tableLanguages())
                board.mode != GameCompetitionMode.TEAM_VS_PHONE || verdict == null || verdict == AnswerVerdict.NEUTRAL -> ""
                else -> "\n\n" + PolyglotPhrases.inEach(langs) {
                    PolyglotPhrases.point(it, verdict == AnswerVerdict.CORRECT, board.teamScore, board.phoneScore)
                }
            }

            _uiState.update { it.copy(gameReply = GameReply(card.id, judged.reply)) }
            speakAndLog(
                text = judged.reply + scoreNote,
                voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                preSfxId = when (verdict) {
                    AnswerVerdict.CORRECT -> ru.tamada.ipc.IpcConstants.Sfx.CORRECT
                    AnswerVerdict.WRONG -> ru.tamada.ipc.IpcConstants.Sfx.WRONG
                    else -> null
                },
                postSfxId = if (finishedMatch) ru.tamada.ipc.IpcConstants.Sfx.FANFARE else null,
                source = "Голосовой ответ (${spokenLang?.code?.uppercase() ?: "AUTO"})"
            )
        }
    }

    fun startDanceBreak() {
        if (isGuestSpeaking()) return
        val dancers = _uiState.value.guests.filter { it.isPresent && it.likesDancing }.map { it.name }
        val invite = if (dancers.isNotEmpty()) {
            "Друзья, объявляю танцевальную паузу! ${dancers.joinToString(", ")} — ваш выход, а кто хочет передохнуть за столом, просто наслаждается музыкой!"
        } else {
            "Друзья, пора немного размяться — танцуем по желанию, без принуждения!"
        }
        if (startMoodMusic(ru.tamada.ipc.IpcConstants.MusicMoods.DANCE_ENERGY, 0.7f)) {
            danceStartedAtMs = System.currentTimeMillis()
        }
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
        val current = _uiState.value.telegramConfig
        if (token.trim() == current.botToken.trim()) return
        // Another bot counts its updates from its own number and has its own name.
        lastTelegramUpdateId = 0L
        val updated = current.copy(botToken = token, botUsername = null)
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
        val guest = bindOrAddTelegramGuest(chat.chatId, chat.displayName)
        _uiState.update { it.copy(telegramStatus = "✅ Telegram привязан к гостю ${guest.name}") }
    }

    /** The guest with this chat; otherwise the one the host already added under that name; otherwise a new card. */
    private fun bindOrAddTelegramGuest(chatId: String, displayName: String): Guest {
        val guests = _uiState.value.guests
        guests.firstOrNull { it.telegramChatId == chatId }?.let { return it }
        val firstName = displayName.substringBefore(" ").ifBlank { displayName }
        val sameName = guests.firstOrNull {
            it.telegramChatId == null && (it.name.equals(firstName, ignoreCase = true) || it.name.equals(displayName, ignoreCase = true))
        }
        val bound = sameName?.copy(telegramChatId = chatId)
            ?: Guest(name = uniqueGuestName(firstName), telegramChatId = chatId)
        _uiState.update { st ->
            st.copy(
                guests = if (sameName != null) st.guests.map { if (it.id == bound.id) bound else it } else st.guests + bound
            )
        }
        saveGuest(bound)
        return bound
    }

    private fun saveGuest(guest: Guest) {
        eventStorage.upsertGuestInDirectory(guest)
        refreshGuestDirectory()
        persistActiveEvent()
    }

    /** Toasts, scores and missions are kept by name, so two guests called Саша must differ. */
    private fun uniqueGuestName(name: String): String {
        val taken = _uiState.value.guests.map { it.name.lowercase() }.toSet()
        if (name.lowercase() !in taken) return name
        return generateSequence(2) { it + 1 }.map { "$name $it" }.first { it.lowercase() !in taken }
    }

    fun callGuestToTableViaTelegram(guest: Guest) {
        val chatId = guest.telegramChatId ?: return
        val token = _uiState.value.telegramConfig.botToken
        viewModelScope.launch {
            val msg = "👋 ${guest.name}, Тамада на связи! Возвращайся к столу — мы тебя ждём, сейчас будет весело!"
            telegramClient.sendMessage(token, chatId, msg).onSuccess {
                val feedItem = HostFeedItem(
                    voiceId = "telegram",
                    preSfxId = null,
                    text = "✈️ Отправлено в Telegram (${guest.name}): «Возвращайся к столу!»",
                    source = "Telegram Bot"
                )
                _uiState.update {
                    it.copy(
                        telegramStatus = "✈️ Позвали ${guest.name} в Telegram!",
                        feed = listOf(feedItem) + it.feed.take(29)
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(telegramStatus = "❌ ${err.message}") }
            }
        }
    }

    fun sendSecretGameCardToGuest(guest: Guest) {
        val chatId = guest.telegramChatId ?: return
        val card = _uiState.value.activeGameCard ?: return
        val token = _uiState.value.telegramConfig.botToken
        viewModelScope.launch {
            val msg = "🤫 Секретное задание от Тамады (${card.category.titleRu}):\n\n${SpeechText.forScreen(card.prompt)}\n\nНикому не показывай экран!"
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
            // The same job also serves the buttons of a live party, so it ends by itself when nobody needs it.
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
            _uiState.update { it.copy(telegramStatus = "❌ Сначала введите токен бота в ⚙️ Настройках") }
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
        if (_uiState.value.telegramConfig.botToken.isBlank()) return
        if (telegramOnboardingJob?.isActive == true) return
        telegramPollingSinceMs = System.currentTimeMillis()
        telegramOnboardingJob = viewModelScope.launch {
            var failures = 0
            while (_uiState.value.isTelegramOnboardingActive ||
                _uiState.value.telegramLotteryActive ||
                _uiState.value.isLive
            ) {
                // Read every time: the host may correct the token in the middle of the party.
                val token = _uiState.value.telegramConfig.botToken.trim()
                telegramClient.pollUpdates(token, lastTelegramUpdateId + 1)
                    .onSuccess { poll ->
                        failures = 0
                        if (token != _uiState.value.telegramConfig.botToken.trim()) return@onSuccess
                        lastTelegramUpdateId = maxOf(lastTelegramUpdateId, poll.lastUpdateId)
                        for (upd in poll.updates) {
                            try {
                                handleTelegramUpdate(token, upd)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w(TAG, "Telegram update ${upd.updateId} failed", e)
                            }
                        }
                    }
                    .onFailure { err ->
                        failures++
                        if (failures == 3) {
                            _uiState.update { it.copy(telegramStatus = "⚠️ Telegram-бот не отвечает: ${err.message}") }
                        }
                    }
                delay(2800L)
            }
        }
    }

    private suspend fun handleTelegramUpdate(token: String, upd: TelegramIncomingUpdate) {
        // Telegram keeps updates for a day: yesterday's «Хочу сказать тост» must not fire tonight.
        val isStale = upd.sentAtMs in 1 until telegramPollingSinceMs - 5 * 60_000L
        if (!isStale && handleTelegramGameCommands(token, upd)) return
        if (upd.isGroup) return
        if (_uiState.value.isTelegramOnboardingActive) {
            handleTelegramOnboardingUpdate(token, upd)
        } else if (!isStale && upd.text?.startsWith("/start") == true) {
            telegramClient.sendMessage(
                token,
                upd.chatId,
                "Привет! Я Тамада 🎉 Кнопки ниже работают весь вечер. Чтобы попасть в список гостей, попросите хозяина включить приём гостей и нажмите /start ещё раз.",
                withPartyKeyboard = true
            )
        }
    }

    fun startTelegramDiceLottery() {
        val token = _uiState.value.telegramConfig.botToken.trim()
        if (token.isEmpty()) {
            _uiState.update { it.copy(telegramStatus = "❌ Сначала введите токен бота в ⚙️ Настройках") }
            return
        }
        diceRollers.clear()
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
        upd: TelegramIncomingUpdate
    ): Boolean {
        val sender = _uiState.value.guests.firstOrNull { it.telegramChatId == upd.senderId }
        val name = sender?.name ?: upd.displayName.substringBefore(" ").ifBlank { upd.displayName }
        val txt = upd.text?.lowercase()?.trim().orEmpty()

        if (upd.text?.trim() in TelegramBotClient.MENU_BUTTONS || txt.startsWith("/")) {
            pendingCustomMusicPromptChats.remove(upd.chatId)
            pendingPrivateQuestionTarget.remove(upd.chatId)
            pendingGuestDmTarget.remove(upd.chatId)
        }

        // Native Telegram animated dice 🎲 or button "🎲 Бросить кубик" / /dice
        if (upd.diceValue != null ||
            txt == TelegramBotClient.BTN_DICE.lowercase() ||
            txt.startsWith("/dice") ||
            txt == "кубик" ||
            txt == "кубики"
        ) {
            handleTelegramDice(token, upd, name)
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
            floorRefusal()?.let { reason ->
                telegramClient.sendMessage(token, upd.chatId, reason, withPartyKeyboard = true)
                return true
            }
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
            floorRefusal()?.let { reason ->
                telegramClient.sendMessage(token, upd.chatId, reason, withPartyKeyboard = true)
                return true
            }
            nextGameCard()
            speakActiveGameCard()
            val cardPrompt = _uiState.value.activeGameCard?.screenPrompt?.let(SpeechText::forScreen) ?: "Новая игра запущена!"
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
            if (sender?.isDj != true && sender?.isModerator != true) {
                telegramClient.sendMessage(token, upd.chatId, "🎧 Заявки одобряют только диджей и модератор.", withPartyKeyboard = true)
                return true
            }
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
            if (upd.isGroup) {
                telegramClient.sendMessage(token, upd.chatId, "🎵 Музыку заказывают в личке — откройте чат со мной.")
                return true
            }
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
            val rest = upd.text.orEmpty().trim().drop("/dm ".length).trim()
            val recipient = addresseeOf(rest)
            val dmBody = recipient?.let { rest.drop(it.name.length).trim() }.orEmpty()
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
            if (sender?.isModerator != true) {
                telegramClient.sendMessage(token, upd.chatId, "👑 Отвечать от имени модератора может только модератор.", withPartyKeyboard = true)
                return true
            }
            val rest = upd.text.orEmpty().trim().drop("/reply ".length).trim()
            val recipient = addresseeOf(rest)
            val replyBody = recipient?.let { rest.drop(it.name.length).trim() }.orEmpty()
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

    /** «Анна Мария привет» -> the guest whose whole name opens the text; the longest match wins. */
    private fun addresseeOf(text: String): Guest? = _uiState.value.guests
        .filter { it.telegramChatId != null && (text.equals(it.name, true) || text.startsWith("${it.name} ", true)) }
        .maxByOrNull { it.name.length }

    /** Why the table can't be interrupted right now, or null when it can. */
    private fun floorRefusal(): String? {
        val st = _uiState.value
        val floor = st.floorState
        return when {
            !st.isLive -> "Тамада ещё не в эфире — нажмите кнопку, когда вечер начнётся 🙂"
            floor is FloorState.GuestSpeaking -> "Сейчас слово у гостя ${floor.guestName}. Нажмите ещё раз, когда закончит 👏"
            else -> null
        }
    }

    private suspend fun handleTelegramDice(token: String, upd: TelegramIncomingUpdate, name: String) {
        val inLottery = _uiState.value.telegramLotteryActive
        if (inLottery && upd.senderId in diceRollers) {
            val rolled = _uiState.value.telegramDiceRolls[diceRollers[upd.senderId]]
            val already = if (rolled != null) "Вы уже бросили: $rolled" else "Ваш кубик ещё катится"
            telegramClient.sendMessage(token, upd.chatId, "🎲 $already. Жребий честный — второй попытки нет 🙂", withPartyKeyboard = true)
            return
        }
        val boardName = if (name in diceRollers.values) upd.displayName.takeIf { it !in diceRollers.values } ?: "$name ${diceRollers.size + 1}" else name
        if (inLottery) diceRollers[upd.senderId] = boardName

        // In its own coroutine: the rolling animation must not hold up everyone else's buttons.
        viewModelScope.launch {
            val value = upd.diceValue ?: run {
                val animated = telegramClient.sendAnimatedDice(token, upd.chatId)
                delay(2800L) // let the 3D dice animation finish rolling in Telegram!
                animated.getOrElse { fairRandom.nextInt(6) + 1 }
            }
            if (!inLottery) {
                telegramClient.sendMessage(token, upd.chatId, "🎲 $name: выпало $value!", withPartyKeyboard = true)
                return@launch
            }
            if (!_uiState.value.telegramLotteryActive) {
                telegramClient.sendMessage(token, upd.chatId, "🎲 Выпало $value, но жребий уже завершён.", withPartyKeyboard = true)
                return@launch
            }
            _uiState.update {
                val rolls = it.telegramDiceRolls + (boardName to value)
                it.copy(telegramDiceRolls = rolls, telegramStatus = "🎲 $boardName: $value (${rolls.size} уч.)")
            }
            val board = _uiState.value.telegramDiceRolls.entries
                .sortedByDescending { it.value }.joinToString(", ") { "${it.key}: ${it.value}" }
            telegramClient.sendMessage(
                token,
                upd.chatId,
                "🎲 $boardName: выпало $value!\n📊 Таблица: $board",
                withPartyKeyboard = true
            )
        }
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
        upd: TelegramIncomingUpdate
    ) {
        val isStart = upd.text?.startsWith("/start") == true
        if (!isStart && upd.photoFileId == null && upd.voiceFileId == null) return
        val guest = bindOrAddTelegramGuest(upd.chatId, upd.displayName)
        val firstName = guest.name

        val samplesDir = File(appContext.filesDir, "guest_samples").apply { mkdirs() }

        when {
            isStart -> {
                val welcome = "Привет, $firstName! Я Тамада сегодняшнего вечера 🎉\n\n" +
                    "Чтобы хозяин видел тебя в списке гостей, а я учился узнавать твой голос:\n" +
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
                    updatedGuest?.let(::saveGuest)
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
                    _uiState.update { st ->
                        st.copy(
                            guests = st.guests.map { g ->
                                if (g.id == guest.id) g.copy(voiceEnrolled = true, voiceSamplePath = voiceFile.absolutePath) else g
                            },
                            telegramStatus = "🎤 Получен образец голоса от $firstName!"
                        )
                    }
                    val updatedGuest = _uiState.value.guests.firstOrNull { it.id == guest.id }
                    updatedGuest?.let(::saveGuest)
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
        openEvent(newCard, "✅ Создана новая карточка «${newCard.title}»")
    }

    fun createSoloCompanionEvent() {
        val soloPlan = PartyPlan(
            title = "Уютный вечер с собеседником",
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
        openEvent(newCard, "🌙 Вечер одному создан")
    }

    fun deleteEvent(eventId: String) {
        val wasActive = eventId == _uiState.value.activeEventId
        if (wasActive && _uiState.value.isLive) stopParty()
        val guests = eventStorage.loadAllEvents().firstOrNull { it.id == eventId }?.guests.orEmpty()
        eventStorage.deleteEvent(eventId)
        autoPhotographer.clearPhotos(eventId)
        eventStorage.forgetSamplesOf(guests)
        _uiState.update { it.copy(guestDirectory = eventStorage.loadGuestDirectory()) }
        if (wasActive) {
            val next = eventStorage.loadAllEvents().firstOrNull() ?: EventCard().also { eventStorage.saveEvent(it) }
            openEvent(next, "🗑 Мероприятие удалено")
        } else {
            _uiState.update {
                it.copy(savedEvents = eventStorage.loadAllEvents(), eventStatusMessage = "🗑 Мероприятие удалено")
            }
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
        // Reopening the event that is already on air must not stop it.
        if (event.id == _uiState.value.activeEventId && _uiState.value.isLive) return
        openEvent(event, "📂 Открыта карточка «${event.title}»")
    }

    fun exportActiveEventJson() {
        persistActiveEvent()
        val st = _uiState.value
        st.savedEvents.firstOrNull { it.id == st.activeEventId }?.let(::exportEventJson)
    }

    fun importEventFromUri(uri: Uri, onImported: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                val imported = withContext(Dispatchers.IO) {
                    val raw = appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Не удалось прочитать файл")
                    eventStorage.importEventFromJson(raw).getOrThrow()
                }
                openEvent(imported, "📥 Импортировано мероприятие «${imported.title}» (гостей: ${imported.guests.size})")
                refreshGuestDirectory()
            }.onSuccess {
                onImported()
            }.onFailure { err ->
                _uiState.update { it.copy(eventStatusMessage = "❌ Ошибка импорта: ${err.message}") }
            }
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
        val release = _uiState.value.availableUpdate ?: return
        val apkUrl = release.apkDownloadUrl
        if (apkUrl == null) {
            _uiState.update { it.copy(updateStatus = "⚠️ В релизе ${release.tagName} нет APK-файла: ${release.htmlUrl}") }
            return
        }
        if (_uiState.value.updateDownloadProgress != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(updateDownloadProgress = 0, updateStatus = "Скачиваем обновление...") }
            val status = appUpdater.downloadAndInstall(apkUrl) { pct ->
                _uiState.update { it.copy(updateDownloadProgress = pct) }
            }.fold(
                onSuccess = { step ->
                    when (step) {
                        InstallStep.INSTALLER_OPENED -> "📦 Установщик запущен"
                        InstallStep.PERMISSION_REQUESTED -> "🔐 Разрешите установку из этого источника и нажмите «Установить» ещё раз"
                    }
                },
                onFailure = { "❌ Ошибка загрузки: ${it.message}" }
            )
            _uiState.update { it.copy(updateDownloadProgress = null, updateStatus = status) }
        }
    }

    fun selectLlmProvider(provider: LlmProviderType) {
        // Each provider keeps its own address, model and key.
        val updated = llmConfigStore.load(provider)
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
            if (_uiState.value.llmConfig.provider != cfg.provider) {
                // The user has switched to another provider: this list is not for it.
                _uiState.update { it.copy(isFetchingModels = false) }
                return@launch
            }
            when (res) {
                is ModelsFetchResult.Success -> {
                    val autoSelected = if (cfg.model.isBlank() && res.models.isNotEmpty()) {
                        res.models.first()
                    } else {
                        cfg.model
                    }
                    if (autoSelected != cfg.model) {
                        val updated = _uiState.value.llmConfig.copy(model = autoSelected)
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
                    val raya = rayaBridge.info()
                    val reply = raya?.takeIf { it.aiRu.isNotBlank() }?.let {
                        rayaBridge.generateReply("Ты домашний Тамада.", "Ответь одной короткой фразой: проверка связи.")
                    }
                    when {
                        reply != null -> "✅ Рая ответила: $reply"
                        raya == null -> "⚠️ Рая не установлена или старой версии"
                        raya.aiRu.isBlank() -> "⚠️ В Рае не выбран ИИ: откройте её настройки"
                        else -> "⚠️ ИИ в Рае не ответил: проверьте интернет и ключ в её настройках"
                    }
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

    fun updateScenario(scenario: ScenarioSettings) {
        val languagesChanged = scenario.languages != _uiState.value.plan.scenario.languages
        _uiState.update { it.copy(plan = it.plan.copy(scenario = scenario)) }
        if (languagesChanged) onPlayerLanguagesChanged()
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
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingScenario = true) }
            val (sys, usr) = director.buildScenarioGenerationPrompt(state.plan, state.guests)
            val script = askLlm(sys, usr, maxTokens = 1400, effort = state.llmConfig.reasoningEffort, temperature = 0.8)
                ?: director.buildFallbackScenarioScript(state.plan, state.guests)
            _uiState.update { it.copy(isGeneratingScenario = false) }
            if (_uiState.value.activeEventId == state.activeEventId) {
                _uiState.update { st ->
                    st.copy(plan = st.plan.copy(scenario = st.plan.scenario.copy(scenarioScript = script)))
                }
                persistActiveEvent()
            }
        }
    }

    fun updateDurationHours(hours: Int) {
        val minutes = (hours.coerceIn(1, 8)) * 60
        _uiState.update { it.copy(plan = it.plan.copy(durationMinutes = minutes)) }
        persistActiveEvent()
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
     * Adds a guest on arrival together with a 10-second sample of their voice, which stays on the phone.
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
            val eventId = _uiState.value.activeEventId
            val guest = newGuest(
                trimmed, isChild, preferredDrink, temperament, likesToasts, likesDancing, likesSpotlight, characterNote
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

            val finalGuest = guest.copy(
                voiceEnrolled = recorded,
                voiceSamplePath = if (recorded) audioFile.absolutePath else null
            )
            if (!recorded) {
                _uiState.update { it.copy(telegramStatus = "⚠️ Голос не записан (нет доступа к микрофону) — ${finalGuest.name} добавлен(а) без образца") }
            }
            if (_uiState.value.activeEventId == eventId) {
                _uiState.update { it.copy(guests = it.guests + finalGuest) }
                saveGuest(finalGuest)
            }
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
        val guest = newGuest(
            trimmed, isChild, preferredDrink, temperament, likesToasts, likesDancing, likesSpotlight, characterNote
        )
        _uiState.update { it.copy(guests = it.guests + guest) }
        saveGuest(guest)
    }

    private fun newGuest(
        name: String,
        isChild: Boolean,
        preferredDrink: String,
        temperament: GuestTemperament,
        likesToasts: Boolean,
        likesDancing: Boolean,
        likesSpotlight: Boolean,
        characterNote: String
    ) = Guest(
        name = uniqueGuestName(name),
        isChild = isChild,
        drinksAlcohol = !isChild && listOf("б/а", "сок", "чай", "без алко").none { preferredDrink.contains(it, ignoreCase = true) },
        preferredDrink = if (isChild) "Сок / лимонад" else preferredDrink,
        temperament = temperament,
        likesToasts = !isChild && likesToasts,
        likesDancing = likesDancing,
        likesSpotlight = likesSpotlight,
        characterNote = characterNote.trim()
    )

    fun removeGuest(guestId: String) {
        val removed = _uiState.value.guests.filter { it.id == guestId }
        _uiState.update { it.copy(guests = it.guests.filterNot { g -> g.id == guestId }) }
        persistActiveEvent()
        eventStorage.forgetSamplesOf(removed)
        _uiState.update { it.copy(guestDirectory = eventStorage.loadGuestDirectory()) }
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
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            // An AI description of the table is only worth repeating while it is fresh.
            val freshForMs = maxOf(120_000L, state.llmConfig.visionIntervalSeconds * 3_000L)
            val aiSummary = state.visionAiSummary?.takeIf { now - visionAiSummaryAtMs < freshForMs }
            state.copy(
                localVision = localVision,
                visionAiSummary = aiSummary,
                observation = state.observation.copy(
                    timestampMs = now,
                    averageLuminance = luminance,
                    motionScore = motionScore,
                    summaryText = aiSummary?.let { "$it | $summary" } ?: summary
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
        if (snap.isNullOrBlank() || System.currentTimeMillis() - latestSnapshotAtMs > SNAPSHOT_FRESH_MS) {
            _uiState.update { it.copy(extrasStatus = "📸 Нет свежего кадра с камеры — откройте Эфир и подождите несколько секунд") }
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
        val token = _uiState.value.telegramConfig.botToken.trim()
        val reachable = present.filter { it.telegramChatId != null }
        if (token.isBlank() || reachable.isEmpty()) {
            // A mission nobody has received can't be carried out, let alone revealed at the end.
            _uiState.update {
                it.copy(extrasStatus = "🕵️ Миссии приходят гостям в личку: подключите бота в ⚙️ Настройках, и пусть гости нажмут /start")
            }
            return
        }
        val assigned = SecretMissionsCatalog.assignToGuests(reachable.map { it.name })
        _uiState.update { it.copy(extrasStatus = "🕵️ Рассылаем тайные миссии...") }
        viewModelScope.launch {
            val delivered = reachable.filter { g ->
                telegramClient.sendMessage(
                    token,
                    g.telegramChatId.orEmpty(),
                    "🕵️ Твоя СЕКРЕТНАЯ МИССИЯ на вечер (никому не показывай!):\n\n«${assigned[g.name]}»\n\nВ конце вечера гости будут угадывать, кто какое задание выполнял!",
                    withPartyKeyboard = true
                ).isSuccess
            }.map { it.name }
            _uiState.update {
                it.copy(
                    secretMissions = assigned.filterKeys { name -> name in delivered },
                    extrasStatus = "🕵️ Миссии получили: ${delivered.size} из ${present.size} гостей"
                )
            }
            if (delivered.isEmpty()) return@launch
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
        val r = PartyReminder.inMinutes(minutesFromNow, title, target)
        _uiState.update {
            it.copy(
                reminders = it.reminders + r,
                extrasStatus = "⏰ Напоминание на ${r.formattedTime()}: $title"
            )
        }
    }

    fun addNewYearChimesReminder() {
        val alreadySet = _uiState.value.reminders.any { it.target == ReminderTarget.NEW_YEAR_CHIMES && !it.fired }
        if (alreadySet) {
            _uiState.update { it.copy(extrasStatus = "🥂 Куранты уже стоят на 23:55") }
            return
        }
        val r = PartyReminder.atClock(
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
        val now = System.currentTimeMillis()
        val guestHasFloor = _uiState.value.floorState is FloorState.GuestSpeaking
        val due = _uiState.value.reminders.filter { it.isDue(now, guestHasFloor) }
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

    fun selectCloudMusicService(service: CloudMusicService) {
        musicPrefs.edit().putString("service", service.name).apply()
        _uiState.update { it.copy(cloudMusicService = service) }
    }

    fun selectMusicTimeoutPolicy(policy: MusicApprovalTimeoutPolicy) {
        musicPrefs.edit().putString("timeout_policy", policy.name).apply()
        _uiState.update { it.copy(musicTimeoutPolicy = policy) }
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
            _uiState.update { it.copy(plexStatus = res.getOrElse { e -> "⚠️ ${e.message}" }) }
            if (res.isSuccess) selectCloudMusicService(CloudMusicService.PLEX)
        }
    }

    fun approveMusicRequest(requestId: Int, byAiCensor: Boolean = false) {
        val req = _uiState.value.pendingMusicRequests.firstOrNull { it.id == requestId } ?: return
        val service = _uiState.value.cloudMusicService
        val approverWord = if (byAiCensor) "одобрена ИИ-цензором" else "одобрена"
        _uiState.update { it.copy(pendingMusicRequests = it.pendingMusicRequests.filterNot { r -> r.id == requestId }) }
        stopMusic()
        musicTargetVolume = req.volume

        viewModelScope.launch {
            val (playing, problem) = when (service) {
                CloudMusicService.PLEX -> {
                    val res = playPlex(req.resolvedTrackTitle ?: req.requestLabel)
                    if (res.cancelled) return@launch
                    if (res.started) (res.trackTitle ?: req.requestLabel) to null else null to "Plex: ${res.errorMessage}"
                }
                CloudMusicService.SKAZ -> null to null
                CloudMusicService.NONE -> null to "музыка в Тамаде выключена, плеер выбирается в ⚙️ Настройках"
                else -> {
                    val track = req.resolvedTrackTitle?.let { title ->
                        CloudTrackInfo(
                            trackName = title.substringAfter(" — "),
                            artistName = title.substringBefore(" — ", ""),
                            genre = req.resolvedGenre ?: "Music",
                            appleUrl = req.appleUrl
                        )
                    }
                    externalPlayerActive = cloudMusic.playInCloudService(service, req.requestLabel, track)
                    if (externalPlayerActive) req.requestLabel to null else null to "${service.labelRu} не открылся"
                }
            }
            val started = if (playing != null) {
                _uiState.update { it.copy(isMusicPlaying = true) }
                true
            } else {
                service != CloudMusicService.NONE && startMoodMusic(req.skazMood, req.volume)
            }
            if (!started) {
                _uiState.update { it.copy(extrasStatus = "⚠️ Заявку «${req.requestLabel}» нечем включить${problem?.let { p -> " ($p)" }.orEmpty()}") }
                notifyMusicGuest(req, "Заявка «${req.requestLabel}» $approverWord, но плеер сейчас недоступен — попросите хозяина включить её вручную 🙏")
                return@launch
            }
            // Only dancing has a time limit; a quiet jazz request just plays.
            if (req.skazMood == ru.tamada.ipc.IpcConstants.MusicMoods.DANCE_ENERGY) danceStartedAtMs = System.currentTimeMillis()
            applyMusicVolume()
            val title = playing ?: req.requestLabel
            _uiState.update {
                it.copy(extrasStatus = "✅ Включили заявку от ${req.guestName}: «$title»${problem?.let { p -> " — $p, играет фон" }.orEmpty()}")
            }
            if (!isGuestSpeaking()) {
                speakAndLog(
                    text = "Музыкальная заявка от ${req.guestName} $approverWord! Включаем: $title.",
                    voiceId = ru.tamada.ipc.IpcConstants.Voices.TAMADA,
                    preSfxId = ru.tamada.ipc.IpcConstants.Sfx.BELL,
                    postSfxId = null,
                    source = "Музыка (${service.labelRu})"
                )
            }
            notifyMusicGuest(req, "✅ Заявка «${req.requestLabel}» $approverWord — включаем!")
        }
    }

    private suspend fun notifyMusicGuest(req: PendingMusicRequest, text: String) {
        val token = _uiState.value.telegramConfig.botToken.trim()
        if (token.isNotBlank()) telegramClient.sendMessage(token, req.guestChatId, text, withPartyKeyboard = true)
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
                        // Undecided requests stay in the queue for a person; the censor is asked about each only once.
                        when (evaluateMusicRequestWithAiCensor(req)) {
                            true -> approveMusicRequest(req.id, byAiCensor = true)
                            false -> rejectMusicRequest(req.id)
                            null -> _uiState.update {
                                it.copy(extrasStatus = "🎵 Заявка #${req.id} «${req.requestLabel}» ждёт вашего решения")
                            }
                        }
                    }
                }
                MusicApprovalTimeoutPolicy.WAIT_MODERATOR -> Unit
            }
        }
    }

    /** true = play, false = refuse, null = leave it to a person. */
    private suspend fun evaluateMusicRequestWithAiCensor(req: PendingMusicRequest): Boolean? {
        if (isUnsuitableMusicRequest(req.requestLabel)) return false
        // Another app over the live screen switches off the camera and microphone: only a person may decide on that.
        if (_uiState.value.cloudMusicService.opensAnotherApp) return null
        if (MusicRequestStyle.entries.any { it.titleRu == req.requestLabel }) return true

        val st = _uiState.value
        val sc = st.plan.scenario.safeFor(st.guests)
        val sys = "Ты диджей-цензор на празднике (${sc.occasion.titleRu}, 18+=${sc.isAdult18Plus}). " +
            "Ответь СТРОГО одним словом: ALLOW (если песня/стиль уместны и не испортят настроение) или REJECT (если это троллинг, траурная музыка или неуместный контент)."
        val reply = askLlm(sys, "Заявка гостя ${req.guestName}: «${req.requestLabel}».", maxTokens = 20, temperature = 0.0)
            ?: return null
        return when {
            reply.contains("REJECT", ignoreCase = true) -> false
            reply.contains("ALLOW", ignoreCase = true) -> true
            else -> null
        }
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

    /** @param minutes 0 = the music plays until somebody stops it */
    fun selectDanceLimit(minutes: Int) {
        musicPrefs.edit().putInt("dance_limit", minutes).apply()
        _uiState.update { it.copy(danceLimitMinutes = minutes) }
    }

    private fun checkDanceTimeLimit() {
        val st = _uiState.value
        if (!st.isMusicPlaying || st.danceLimitMinutes <= 0 || danceStartedAtMs <= 0L || isGuestSpeaking()) return
        val elapsedMin = (System.currentTimeMillis() - danceStartedAtMs) / 60_000L
        if (elapsedMin >= st.danceLimitMinutes) {
            stopMusic()
            _uiState.update {
                it.copy(extrasStatus = "⏱ Танцевальная пауза (${st.danceLimitMinutes} мин) завершена — музыка остановлена")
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
        viewModelScope.launch {
            _uiState.update { it.copy(extrasStatus = "🏆 Готовим персональные «Оскары вечера»...") }
            val statsText = present.joinToString("\n") { g ->
                val pts = state.scoreboard.playerScores[g.name] ?: 0
                "- ${g.name}: тостов=${g.toastsCount}, баллов в играх=$pts, танцы=${g.likesDancing}, характер=${g.temperament.titleRu}"
            }
            val sys = "Ты весёлый и очень добрый Тамада. Вручи каждому гостю короткую, смешную и тёплую персональную номинацию «Оскар вечера» (по 1 предложению на человека, с прибауткой и без обид)."
            val usr = "Событие: ${state.eventTitle}. Гости и статистика вечера:\n$statsText"

            val aiReply = askLlm(sys, usr, maxTokens = 200 + present.size * 80)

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
        // The microphone hears our own music too: following it would only ever turn the volume up.
        if (!_uiState.value.autoVolumeEnabled || _uiState.value.isMusicPlaying) return
        val now = System.currentTimeMillis()
        if (now - lastAutoVolumeAdjustMs < 6_000L) return
        lastAutoVolumeAdjustMs = now
        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val targetVol = (maxVol * MusicVolume.phoneShareFor(roomEnergyDb)).toInt().coerceIn(1, maxVol)
            val currentVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (kotlin.math.abs(targetVol - currentVol) >= 2) {
                val step = if (targetVol > currentVol) currentVol + 1 else currentVol - 1
                am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
            }
        }
    }

    fun onVisionSnapshot(base64Jpeg: String) {
        latestSnapshotBase64 = base64Jpeg
        latestSnapshotAtMs = System.currentTimeMillis()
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
                        temperature = 0.3,
                        imageRequired = true
                    )
                }
                if (res is LlmResult.Success) {
                    visionAiSummaryAtMs = System.currentTimeMillis()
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
        lastHostSpeechAtMs = now
        lastToastAtMs = now
        director.startNewParty()
        hostVoice.latinLanguageTag = _uiState.value.plan.scenario.languages
            .firstOrNull { it != PartyLanguage.RU }?.bcp47 ?: "en-US"
        val (addr, btOk) = startHostRemoteServers()
        _uiState.update {
            it.copy(
                isLive = true,
                partyStartedAtMs = now,
                elapsedMinutes = 0,
                currentPhase = PartyPhase.WARMUP,
                floorState = FloorState.Idle,
                hostRemoteAddress = addr,
                hostBluetoothActive = btOk
            )
        }
        holdRaya(now)
        ensureTelegramBotPollingIfConfigured()
        startRoomAnalyzer()
        PartyService.start(appContext)

        // Welcome line (adapts automatically to Solo Companion mode!)
        val isSolo = isSoloEvening()
        val guestNames = _uiState.value.guests.filter { it.isPresent }.joinToString(", ") { it.name }
        val welcome = when {
            isSolo -> "Привет! Рад составить тебе компанию сегодня вечером. Наливай, устраивайся поудобнее — можем просто поболтать, чокнуться за хороший вечер или сыграть пару раундов в викторину."
            guestNames.isNotBlank() -> "Всем привет! Я ваш Тамада на ${nearestHoursRu(_uiState.value.plan.durationMinutes / 60)}. Рад видеть за столом: $guestNames! Объявляю вечер открытым!"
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
                onPartyTick(System.currentTimeMillis())
            }
        }
    }

    private fun startRoomAnalyzer() {
        localAudioAnalyzer.start(
            scope = viewModelScope,
            onMetrics = { audio ->
                _uiState.update { st ->
                    st.copy(
                        localAudio = audio,
                        observation = st.observation.copy(
                            silenceSeconds = audio.silenceSeconds,
                            roomEnergyDb = audio.roomEnergyDb,
                            audioVibeLabel = audio.atmosphereLabel
                        )
                    )
                }
                // Adaptive room-noise auto-volume
                adjustAutoVolumeForRoomNoise(audio.roomEnergyDb)
                // Auto-thank guest if they finished speaking (>6s of silence after >=8s on floor)
                val fl = _uiState.value.floorState
                if (fl is FloorState.GuestSpeaking && fl.soundsFinished(System.currentTimeMillis(), audio.silenceSeconds)) {
                    finishGuestFloorAndThank()
                }
            },
            onBargeIn = {
                // Guest started talking over Tamada -> stop speaking immediately without resisting
                hostVoice.stop()
            }
        )
    }

    private fun onPartyTick(nowMs: Long) {
        val started = _uiState.value
        val elapsedMin = ((nowMs - started.partyStartedAtMs) / 60_000L).toInt()
        val phase = director.computePhase(elapsedMin, started.plan.durationMinutes)
        _uiState.update { it.copy(elapsedMinutes = elapsedMin, currentPhase = phase) }

        // These belong to the clock, not to the conversation: a long toast must not hold them back.
        if (started.floorState.hasExpired(nowMs)) {
            if (started.floorState is FloorState.GuestSpeaking) finishGuestFloorAndThank() else cancelFloor()
        }
        checkAndFireClockReminders()
        checkMusicApprovalTimeouts()
        checkDanceTimeLimit()
        if (nowMs - rayaHeldAtMs >= RayaBridge.HOLD_AGAIN_MS) holdRaya(nowMs)

        val state = _uiState.value
        // A voice engine that never reported the end of a line must not silence the host for good.
        val isTalking = state.isSpeaking && nowMs - hostSpeechStartedAtMs < 120_000L
        if (state.floorState != FloorState.Idle || isTalking || hostLineJob?.isActive == true || state.dictation != null) return
        val decision = director.evaluateAutomaticTrigger(
            plan = state.plan,
            guests = state.guests,
            observation = state.observation,
            elapsedMinutes = elapsedMin,
            secondsSinceLastHostSpeech = (nowMs - lastHostSpeechAtMs) / 1000L,
            secondsSinceLastToast = (nowMs - lastToastAtMs) / 1000L,
            soloProfile = state.soloProfile
        )
        if (decision != null) launchHostLine(decision)
    }

    fun stopParty() {
        partyTickerJob?.cancel()
        partyTickerJob = null
        hostLineJob?.cancel()
        cancelDictation()
        PartyService.stop()
        remoteServer.stop()
        bluetoothServer.stop()
        localAudioAnalyzer.stop()
        rayaBridge.holdMicrophone(false)
        stopMusic()
        hostVoice.stop()
        _uiState.update {
            it.copy(
                isLive = false,
                dimScreenForTripod = false,
                floorState = FloorState.Idle,
                isRecordingToastVideo = false,
                cameraZoomRatio = 1f,
                hostRemoteAddress = null,
                hostBluetoothActive = false
            )
        }
        persistActiveEvent()
    }

    // === Speech recognition inside Tamada ===

    fun downloadSpeech(packs: List<SpeechPack>) {
        if (speechDownloadJob?.isActive == true) return
        speechDownloadJob = viewModelScope.launch { onDeviceSpeech.download(packs) }
    }

    fun cancelSpeechDownload() {
        speechDownloadJob?.cancel()
    }

    fun deleteSpeech(pack: SpeechPack) {
        cancelDictation()
        viewModelScope.launch { onDeviceSpeech.delete(pack) }
    }

    /**
     * Listens with Tamada's own recognizer.
     * @return false without a model for the language or the microphone, so the caller opens the phone's dictation
     */
    fun listenOnDevice(languageTag: String, hint: String, manner: Listening, onText: (String) -> Unit): Boolean {
        val models = _uiState.value.speechModels
        if (!models.isSupported || SpeechPack.of(languageTag) !in models.ready) return false
        val mayListen = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO)
        if (mayListen != PackageManager.PERMISSION_GRANTED) return false
        if (dictationJob?.isActive == true) return true
        speechReleaseJob?.cancel()
        _uiState.update { it.copy(dictation = Dictation(hint, seconds = manner.seconds, progress = manner.progress?.invoke(""))) }
        applyMusicVolume()
        dictationJob = viewModelScope.launch {
            // The host must not answer its own question.
            hostVoice.stop()
            val said = try {
                localAudioAnalyzer.stopAndRelease()
                Result.success(
                    onDeviceSpeech.listen(languageTag, manner) { heard ->
                        if (heard == _uiState.value.dictation?.heard) return@listen
                        val progress = manner.progress?.invoke(heard)
                        _uiState.update { it.copy(dictation = it.dictation?.copy(heard = heard, progress = progress)) }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "On-device speech: ${e.message}")
                Result.failure(e)
            } finally {
                _uiState.update { it.copy(dictation = null) }
                applyMusicVolume()
                if (_uiState.value.isLive) startRoomAnalyzer()
                    releaseSpeechModelWhenIdle()
            }
            said.onSuccess { text ->
                if (text.isNotBlank()) onText(text) else toast("Ничего не услышал. Нажмите и скажите ещё раз.")
            }.onFailure { toast("Не получилось распознать: ${it.message}") }
        }
        return true
    }

    fun finishDictation() = onDeviceSpeech.finish()

    fun cancelDictation() {
        dictationJob?.cancel()
    }

    private fun releaseSpeechModelWhenIdle() {
        speechReleaseJob?.cancel()
        speechReleaseJob = viewModelScope.launch {
            delay(SPEECH_MODEL_IDLE_MS)
            onDeviceSpeech.release()
        }
    }

    private fun toast(text: String) = Toast.makeText(appContext, text, Toast.LENGTH_LONG).show()

    fun setCameraZoom(ratio: Float) {
        _uiState.update { it.copy(cameraZoomRatio = ratio.coerceIn(1f, 5f)) }
    }

    fun flipCamera() {
        _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera, cameraZoomRatio = 1f) }
    }

    fun announceGuestWantsToast(guestName: String) {
        if (floorRefusal() != null) return
        val clean = guestName.trim().ifBlank { "наш гость" }
        giveFloor(
            guestName = clean,
            isChild = isChildGuest(clean),
            announcement = "Внимание за стол! $clean хочет сказать тост! Друзья, передаю слово, а я замолкаю и слушаю.",
            preSfxId = ru.tamada.ipc.IpcConstants.Sfx.GLASS_CLINK,
            source = "Тост ($clean)"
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
        // Commands arrive on network threads, while everything they touch lives on the main one.
        val commandHandler: suspend (JSONObject) -> String = { cmd -> withContext(Dispatchers.Main) { runRemoteCommand(cmd) } }

        // Bluetooth needs no PIN: the phones have been paired by hand.
        val pin = eventStorage.remotePin(_uiState.value.activeEventId)
        _uiState.update { it.copy(hostRemotePin = pin) }
        val httpAddr = remoteServer.start(viewModelScope, pin, statusProvider, commandHandler)
        val btOk = bluetoothServer.start(viewModelScope, statusProvider, commandHandler)
        return httpAddr to btOk
    }

    private fun runRemoteCommand(cmd: JSONObject): String {
        val action = cmd.optString("action", "")
        val guestName = cmd.optString("guestName", "")
        val value = cmd.optString("value", "")
        val replyMsg = when (action) {
            "guest_toast" -> floorRefusal() ?: run {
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
            "sfx" -> when (value) {
                "glass_clink" -> "Звон бокалов"
                "applause" -> "Аплодисменты"
                "laughter" -> "Смех"
                "drumroll" -> "Барабанная дробь"
                else -> null
            }?.let { label ->
                triggerSoundEffect(value, label)
                "Звук: $label"
            } ?: "Неизвестный звук: $value"
            else -> "Неизвестная команда: $action"
        }
        return JSONObject().put("ok", true).put("message", replyMsg).toString()
    }

    fun triggerAction(actionType: PartyDirector.ActionType) {
        if (isGuestSpeaking()) {
            _uiState.update { it.copy(extrasStatus = "🎙 Сейчас говорит гость — сначала нажмите «Закончил 👏»") }
            return
        }
        launchHostLine(decisionFor(actionType))
    }

    private fun decisionFor(actionType: PartyDirector.ActionType): PartyDirector.DirectorDecision {
        val state = _uiState.value
        val atTable = state.guests.filter { it.isPresent && it.mood != GuestMood.AWAY }
        val target = when (actionType) {
            PartyDirector.ActionType.GAME_KIDS -> atTable.filter { it.isChild }.randomOrNull()
            PartyDirector.ActionType.TOAST -> director.pickToastGuest(state.guests)
            else -> atTable.filter { it.likesSpotlight }.randomOrNull()
        }
        return director.buildDecision(
            actionType = actionType,
            plan = state.plan,
            guests = state.guests,
            phase = state.currentPhase,
            targetGuest = target,
            observation = state.observation,
            soloProfile = state.soloProfile
        )
    }

    /** The newest request wins: a line still being written by the LLM is dropped. */
    private fun launchHostLine(decision: PartyDirector.DirectorDecision) {
        hostLineJob?.cancel()
        hostLineJob = viewModelScope.launch { executeDecision(decision) }
    }

    private suspend fun executeDecision(decision: PartyDirector.DirectorDecision) {
        val cfg = _uiState.value.llmConfig
        val wasLive = _uiState.value.isLive
        var line: String? = null
        var source = "Локальный сценарий"

        if (cfg.provider != LlmProviderType.RAYA_LOCAL) {
            val attachedImage = latestSnapshotBase64.takeIf {
                cfg.enableCloudVision && cfg.provider.supportsVision &&
                    System.currentTimeMillis() - latestSnapshotAtMs < SNAPSHOT_FRESH_MS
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
                    Log.i(TAG, "${llmRes.message}; asking Raya")
                }
            }
        }
        if (line == null) {
            line = askRaya(decision.llmSystemPrompt, decision.llmUserPrompt)?.also { source = "ИИ Раи" }
        }

        val finalLine = line ?: decision.fallbackLine

        // While the line was being written a guest may have taken the floor, or the party may have ended.
        if (isGuestSpeaking() || (wasLive && !_uiState.value.isLive)) return

        if (decision.actionType == PartyDirector.ActionType.TOAST) {
            countToastDrinks()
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
        hostSpeechStartedAtMs = lastHostSpeechAtMs
        val hasVoice = hostVoice.speak(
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
        _uiState.update {
            it.copy(
                feed = listOf(item) + it.feed.take(29),
                extrasStatus = if (hasVoice) it.extrasStatus else "🔇 Голоса нет: установите Skaz или включите синтез речи в настройках телефона"
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (PartyCommands.host === phrasesFromRaya) PartyCommands.host = null
        PartyService.stop()
        onDeviceSpeech.close()
        partyTickerJob?.cancel()
        telegramOnboardingJob?.cancel()
        offlinePackJob?.cancel()
        remoteServer.stop()
        bluetoothServer.stop()
        localAudioAnalyzer.stop()
        cloudMusic.stopPlexBackground()
        runCatching { mediaRecorder?.release() }
        if (_uiState.value.isLive) rayaBridge.holdMicrophone(false)
        hostVoice.disconnect()
    }

    private companion object {
        const val TAG = "TamadaViewModel"
        // The slowest snapshot interval is a minute.
        const val SNAPSHOT_FRESH_MS = 90_000L
        const val SPEECH_MODEL_IDLE_MS = 5 * 60_000L

        fun nearestHoursRu(hours: Int): String = when {
            hours <= 1 -> "ближайший час"
            hours in 2..4 -> "ближайшие $hours часа"
            else -> "ближайшие $hours часов"
        }
    }
}
