package ru.tamada.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.tamada.app.domain.PacingMode
import ru.tamada.app.ui.TamadaViewModel
import ru.tamada.app.ui.screens.AppSettingsScreen
import ru.tamada.app.ui.screens.DictationDialog
import ru.tamada.app.ui.screens.EveningScreen
import ru.tamada.app.ui.screens.EventsHomeScreen
import ru.tamada.app.ui.screens.GamesScreen
import ru.tamada.app.ui.screens.GuestsScreen
import ru.tamada.app.ui.screens.LiveHostScreen
import ru.tamada.app.ui.screens.RemoteControlScreen
import ru.tamada.app.ui.screens.SettingsSection
import ru.tamada.app.ui.theme.TamadaTheme

private enum class RootDestination {
    HOME_EVENTS,
    APP_SETTINGS,
    REMOTE_CONTROL,
    EVENT_DETAIL
}

/** In the order of the party itself: what we plan, who comes, what we play, and the evening. */
private enum class TamadaTab(val label: String, val icon: ImageVector) {
    EVENING("Вечер", Icons.Default.Tune),
    GUESTS("Гости", Icons.Default.Group),
    GAMES("Игры", Icons.Default.Casino),
    LIVE("Эфир", Icons.Default.Videocam)
}

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            TamadaTheme {
                val vm: TamadaViewModel = viewModel()
                val state by vm.uiState.collectAsStateWithLifecycle()

                // Saveable: a live party must not end up behind the home screen after a configuration change.
                var rootDest by rememberSaveable {
                    mutableStateOf(if (vm.uiState.value.isLive) RootDestination.EVENT_DETAIL else RootDestination.HOME_EVENTS)
                }
                var tab by rememberSaveable { mutableStateOf(if (vm.uiState.value.isLive) TamadaTab.LIVE else TamadaTab.EVENING) }
                // Outlives a visit to the settings: the tab, its sections and the scroll stay as they were.
                val tabStates = rememberSaveableStateHolder()
                var settingsReturnTo by rememberSaveable { mutableStateOf(RootDestination.HOME_EVENTS) }
                var settingsSection by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
                var confirmLeaveLive by remember { mutableStateOf(false) }

                fun leaveEvent() {
                    if (state.isLive) confirmLeaveLive = true else rootDest = RootDestination.HOME_EVENTS
                }

                fun openEvent() {
                    tab = if (vm.uiState.value.isLive) TamadaTab.LIVE else TamadaTab.EVENING
                    rootDest = RootDestination.EVENT_DETAIL
                }

                fun openSettings(section: SettingsSection? = null) {
                    settingsReturnTo = rootDest
                    settingsSection = section
                    rootDest = RootDestination.APP_SETTINGS
                }

                LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onShown() }
                LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onHidden() }
                // «Рая, скажи Тамаде: начинай вечер» may come while another screen is open.
                LaunchedEffect(state.isLive) {
                    if (state.isLive && rootDest != RootDestination.EVENT_DETAIL) openEvent()
                }

                // Without these the system Back gesture closed the app, party and all.
                BackHandler(enabled = rootDest != RootDestination.HOME_EVENTS) {
                    when (rootDest) {
                        RootDestination.APP_SETTINGS -> rootDest = settingsReturnTo
                        RootDestination.EVENT_DETAIL ->
                            when {
                                state.dimScreenForTripod -> vm.toggleTripodDimScreen()
                                tab != TamadaTab.EVENING -> tab = TamadaTab.EVENING
                                else -> leaveEvent()
                            }
                        else -> rootDest = RootDestination.HOME_EVENTS
                    }
                }

                if (confirmLeaveLive) {
                    AlertDialog(
                        onDismissRequest = { confirmLeaveLive = false },
                        title = { Text("Завершить эфир?") },
                        text = { Text("Тамада замолчит, музыка и пульт отключатся.") },
                        confirmButton = {
                            Button(onClick = {
                                confirmLeaveLive = false
                                vm.stopParty()
                                rootDest = RootDestination.HOME_EVENTS
                            }) { Text("Завершить") }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmLeaveLive = false }) { Text("Остаться") }
                        }
                    )
                }

                state.dictation?.let {
                    DictationDialog(it, onFinish = vm::finishDictation, onCancel = vm::cancelDictation)
                }

                var hasCameraPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                    )
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    hasCameraPermission = grants[Manifest.permission.CAMERA] == true
                }

                val importEventLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        vm.importEventFromUri(uri) { openEvent() }
                    }
                }

                LaunchedEffect(Unit) {
                    val perms = buildList {
                        add(Manifest.permission.CAMERA)
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            add(Manifest.permission.BLUETOOTH_CONNECT)
                            add(Manifest.permission.BLUETOOTH_SCAN)
                            add(Manifest.permission.BLUETOOTH_ADVERTISE)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    permissionLauncher.launch(perms.toTypedArray())
                }

                when (rootDest) {
                    RootDestination.HOME_EVENTS -> {
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = { Text("Тамада") },
                                    actions = {
                                        IconButton(onClick = { openSettings() }) {
                                            Icon(Icons.Default.Settings, contentDescription = "Настройки")
                                        }
                                    }
                                )
                            }
                        ) { innerPadding ->
                            Box(modifier = Modifier.padding(innerPadding)) {
                                EventsHomeScreen(
                                    state = state,
                                    onCreateNewEvent = { title ->
                                        vm.createNewEvent(title)
                                        openEvent()
                                    },
                                    onOpenEvent = { ev ->
                                        vm.selectEvent(ev)
                                        openEvent()
                                    },
                                    onExportEvent = vm::exportEventJson,
                                    onDeleteEvent = vm::deleteEvent,
                                    onImportEventClick = {
                                        importEventLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    },
                                    onOpenRemoteMode = { rootDest = RootDestination.REMOTE_CONTROL },
                                    onStartSoloMode = {
                                        vm.createSoloCompanionEvent()
                                        openEvent()
                                    }
                                )
                            }
                        }
                    }

                    RootDestination.REMOTE_CONTROL -> {
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = { Text("Пульт") },
                                    navigationIcon = {
                                        IconButton(onClick = { rootDest = RootDestination.HOME_EVENTS }) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                                        }
                                    }
                                )
                            }
                        ) { innerPadding ->
                            Box(modifier = Modifier.padding(innerPadding)) {
                                RemoteControlScreen()
                            }
                        }
                    }

                    RootDestination.APP_SETTINGS -> {
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = { Text("Настройки") },
                                    navigationIcon = {
                                        IconButton(onClick = { rootDest = settingsReturnTo }) {
                                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                                        }
                                    }
                                )
                            }
                        ) { innerPadding ->
                            Box(modifier = Modifier.padding(innerPadding)) {
                                AppSettingsScreen(
                                    state = state,
                                    openedOn = settingsSection,
                                    onSelectMusicService = vm::selectCloudMusicService,
                                    onSelectMusicPolicy = vm::selectMusicTimeoutPolicy,
                                    onSelectDanceLimit = vm::selectDanceLimit,
                                    onSelectVoice = vm::selectVoice,
                                    onSelectLlmProvider = vm::selectLlmProvider,
                                    onUpdateLlmBaseUrl = vm::updateLlmBaseUrl,
                                    onUpdateLlmModel = vm::updateLlmModel,
                                    onUpdateLlmApiKey = vm::updateLlmApiKey,
                                    onSelectReasoningEffort = vm::updateReasoningEffort,
                                    onToggleCloudVision = vm::updateCloudVisionEnabled,
                                    onSelectVisionInterval = vm::updateVisionIntervalSeconds,
                                    onFetchModels = vm::fetchAvailableModels,
                                    onTestLlm = vm::testLlmConnection,
                                    onSignInChatGptSub = vm::signInWithChatGptSubscription,
                                    onSignOutChatGptSub = vm::signOutChatGptSubscription,
                                    onUpdateTelegramToken = vm::updateTelegramBotToken,
                                    onVerifyTelegramBot = vm::verifyTelegramBot,
                                    onDiscoverTelegramGuests = vm::discoverTelegramGuests,
                                    onBindTelegramChat = vm::bindTelegramChatToGuest,
                                    onRunBenchmark = vm::runNeuralBenchmark,
                                    onCheckUpdate = vm::checkForAppUpdate,
                                    onInstallUpdate = vm::downloadAndInstallUpdate,
                                    onUpdatePlexUrl = vm::updatePlexServerUrl,
                                    onUpdatePlexToken = vm::updatePlexToken,
                                    onTestPlex = vm::testPlexConnection,
                                    onDownloadSpeech = vm::downloadSpeech,
                                    onCancelSpeechDownload = vm::cancelSpeechDownload,
                                    onDeleteSpeech = vm::deleteSpeech
                                )
                            }
                        }
                    }

                    RootDestination.EVENT_DETAIL -> {
                        // Alone there is nobody to put on the list.
                        val tabs = TamadaTab.entries.filter { it != TamadaTab.GUESTS || !state.plan.isSolo }

                        Scaffold(
                            topBar = {
                                if (!state.dimScreenForTripod) {
                                    TopAppBar(
                                        title = { Text(state.eventTitle.ifBlank { "Праздник" }) },
                                        navigationIcon = {
                                            IconButton(onClick = ::leaveEvent) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription = "Все праздники"
                                                )
                                            }
                                        },
                                        actions = {
                                            IconButton(onClick = { openSettings() }) {
                                                Icon(Icons.Default.Settings, contentDescription = "Настройки")
                                            }
                                        }
                                    )
                                }
                            },
                            bottomBar = {
                                if (!state.dimScreenForTripod) {
                                    NavigationBar {
                                        tabs.forEach { item ->
                                            NavigationBarItem(
                                                selected = tab == item,
                                                onClick = { tab = item },
                                                icon = { Icon(item.icon, contentDescription = null) },
                                                label = { Text(item.label) }
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Box(modifier = Modifier.padding(innerPadding)) {
                                tabStates.SaveableStateProvider("${state.activeEventId}/$tab") {
                                    when (tab) {
                                        TamadaTab.EVENING -> EveningScreen(
                                            state = state,
                                            onUpdateEventTitle = vm::updateEventTitle,
                                            onChangeHours = vm::updateDurationHours,
                                            onUpdateTableMenuText = vm::updateTableMenuText,
                                            onUpdateScenario = vm::updateScenario,
                                            onUpdateSoloProfile = vm::updateSoloProfile,
                                            onDictatedSoloInfo = vm::appendDictatedSoloInfo,
                                            onListen = vm::listenOnDevice,
                                            onGenerateScenario = vm::generateScenarioScript,
                                            onNext = { tab = if (state.plan.isSolo) TamadaTab.GAMES else TamadaTab.GUESTS }
                                        )
                                        TamadaTab.GUESTS -> GuestsScreen(
                                            state = state,
                                            onRecordAndAddGuest = vm::recordAndAddGuest,
                                            onQuickAddGuest = vm::addGuestQuick,
                                            onRemoveGuest = vm::removeGuest,
                                            onCallGuestViaTelegram = vm::callGuestToTableViaTelegram,
                                            onToggleTelegramOnboarding = vm::toggleTelegramOnboarding,
                                            onAddGuestFromDirectory = vm::addGuestFromDirectory,
                                            onToggleGuestPresence = vm::toggleGuestPresence,
                                            onToggleGuestAlcohol = vm::toggleGuestDrinksAlcohol,
                                            onToggleGuestModerator = vm::toggleGuestModerator,
                                            onToggleGuestDj = vm::toggleGuestDj,
                                            onOpenTelegramSettings = { openSettings(SettingsSection.TELEGRAM) },
                                            onNext = { tab = TamadaTab.GAMES }
                                        )
                                        TamadaTab.GAMES -> GamesScreen(
                                            state = state,
                                            onSelectCategory = vm::selectGameCategory,
                                            onNextCard = vm::nextGameCard,
                                            onSpeakCurrentCard = vm::speakActiveGameCard,
                                            onRevealAndSpeakAnswer = vm::revealAndSpeakGameAnswer,
                                            onGenerateAiRound = vm::generateAiGameRound,
                                            onStartDanceBreak = vm::startDanceBreak,
                                            onSendSecretToGuest = vm::sendSecretGameCardToGuest,
                                            onRollDice = vm::rollDice,
                                            onFlipCoin = vm::flipCoin,
                                            onSpokenGameAnswer = { spoken, lang -> vm.submitSpokenGameAnswer(spoken, lang) },
                                            onStartTelegramLottery = vm::startTelegramDiceLottery,
                                            onFinishTelegramLottery = vm::finishTelegramDiceLottery,
                                            onGenerateOfflinePack = { count -> vm.generateOfflineRoundsPack(count) },
                                            onGenerateFlightMegaPack = vm::generateFlightCruiseMegaPack,
                                            onStopOfflinePack = vm::stopOfflinePackGeneration,
                                            onToggleWikipediaFacts = vm::setUseWikipediaFacts,
                                            onImportBook = vm::importKnowledgeBook,
                                            onClearBooks = vm::clearKnowledgeBooks,
                                            onSetCompetitionMode = vm::setGameCompetitionMode,
                                            onSetPlayerCount = vm::setGamePlayerCount,
                                            onCyclePlayerLanguage = vm::cyclePlayerLanguage,
                                            onListen = vm::listenOnDevice,
                                            onResetScoreboard = vm::resetGameScoreboard,
                                            onAnnounceWinner = vm::announceGameFinalResults,
                                            onContestWon = vm::finishContest,
                                            onToggleLanguage = vm::toggleGameLanguage,
                                            onStartBattleship = vm::startNewBattleship,
                                            onFireBattleship = vm::fireBattleshipAt,
                                            onOpenSpeechSettings = { openSettings(SettingsSection.SPEECH) }
                                        )
                                        TamadaTab.LIVE -> LiveHostScreen(
                                            state = state,
                                            hasCameraPermission = hasCameraPermission,
                                            onVisionMetrics = vm::updateVisionMetrics,
                                            onVisionSnapshot = vm::onVisionSnapshot,
                                            onTriggerAction = vm::triggerAction,
                                            onCycleGuestMood = vm::cycleGuestMood,
                                            onToggleSlowMode = {
                                                val next = if (state.plan.pacingMode == PacingMode.SLOWED) {
                                                    PacingMode.NORMAL
                                                } else {
                                                    PacingMode.SLOWED
                                                }
                                                vm.setPacingMode(next)
                                            },
                                            onToggleDimScreen = vm::toggleTripodDimScreen,
                                            onStartParty = vm::startParty,
                                            onStopParty = vm::stopParty,
                                            onInterruptHost = vm::interruptHostNow,
                                            onAskOpenFloor = vm::askOpenFloor,
                                            onConfirmGuestFloor = { guestName -> vm.confirmGuestFloor(guestName) },
                                            onFinishGuestFloor = vm::finishGuestFloorAndThank,
                                            onDeclineGuestFloor = vm::declineGuestFloor,
                                            onCancelFloor = vm::cancelFloor,
                                            onTriggerSfx = vm::triggerSoundEffect,
                                            onToggleMusic = vm::toggleBackgroundMusic,
                                            onStartDanceBreak = vm::startDanceBreak,
                                            onSetZoom = vm::setCameraZoom,
                                            onFlipCamera = vm::flipCamera,
                                            onToggleAutoPhoto = vm::setAutoPhotographerEnabled,
                                            onCapturePhotoNow = vm::capturePhotoMomentNow,
                                            onSendPhotoAlbum = vm::sendPhotoAlbumToTelegram,
                                            onToggleAutoVolume = vm::setAutoVolumeEnabled,
                                            onDistributeMissions = vm::distributeSecretMissions,
                                            onRevealMissions = vm::revealSecretMissions,
                                            onAddQuickReminder = vm::addQuickReminder,
                                            onAddNewYearChimes = vm::addNewYearChimesReminder,
                                            onRemoveReminder = vm::removeReminder,
                                            onAnnounceOscars = vm::announcePartyOscars,
                                            onApproveMusic = { id -> vm.approveMusicRequest(id) },
                                            onRejectMusic = vm::rejectMusicRequest,
                                            onToggleAutoVideo = vm::setAutoRecordToastVideo,
                                            onToastVideoSaved = vm::onToastVideoSaved,
                                            onStartChildPoem = vm::startChildPoemRecording,
                                            onOpenMusicSettings = { openSettings(SettingsSection.MUSIC) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
