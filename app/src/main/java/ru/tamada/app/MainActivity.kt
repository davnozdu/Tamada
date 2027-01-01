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
import androidx.compose.material.icons.filled.AutoAwesome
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ru.tamada.app.domain.PacingMode
import ru.tamada.app.ui.TamadaViewModel
import ru.tamada.app.ui.screens.AppSettingsScreen
import ru.tamada.app.ui.screens.DictationDialog
import ru.tamada.app.ui.screens.EventsHomeScreen
import ru.tamada.app.ui.screens.GamesScreen
import ru.tamada.app.ui.screens.GuestCheckInScreen
import ru.tamada.app.ui.screens.LiveHostScreen
import ru.tamada.app.ui.screens.RemoteControlScreen
import ru.tamada.app.ui.screens.ScenarioScreen
import ru.tamada.app.ui.screens.SetupScreen
import ru.tamada.app.ui.theme.TamadaTheme

private enum class RootDestination {
    HOME_EVENTS,
    APP_SETTINGS,
    REMOTE_CONTROL,
    EVENT_DETAIL
}

private enum class TamadaTab(val route: String, val label: String, val icon: ImageVector) {
    SCENARIO("scenario", "Сценарий", Icons.Default.AutoAwesome),
    PLAN("setup", "План", Icons.Default.Tune),
    GUESTS("guests", "Гости", Icons.Default.Group),
    GAMES("games", "Игры", Icons.Default.Casino),
    LIVE("live", "Эфир", Icons.Default.Videocam)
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
                var settingsReturnTo by rememberSaveable { mutableStateOf(RootDestination.HOME_EVENTS) }
                var confirmLeaveLive by remember { mutableStateOf(false) }

                fun leaveEvent() {
                    if (state.isLive) confirmLeaveLive = true else rootDest = RootDestination.HOME_EVENTS
                }

                // Without these the system Back gesture closed the app, party and all.
                BackHandler(enabled = rootDest != RootDestination.HOME_EVENTS) {
                    when (rootDest) {
                        RootDestination.APP_SETTINGS -> rootDest = settingsReturnTo
                        RootDestination.EVENT_DETAIL ->
                            if (state.dimScreenForTripod) vm.toggleTripodDimScreen() else leaveEvent()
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
                        vm.importEventFromUri(uri) { rootDest = RootDestination.EVENT_DETAIL }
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
                                        IconButton(onClick = {
                                            settingsReturnTo = RootDestination.HOME_EVENTS
                                            rootDest = RootDestination.APP_SETTINGS
                                        }) {
                                            Icon(Icons.Default.Settings, contentDescription = "Настройки программы")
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
                                        rootDest = RootDestination.EVENT_DETAIL
                                    },
                                    onOpenEvent = { ev ->
                                        vm.selectEvent(ev)
                                        rootDest = RootDestination.EVENT_DETAIL
                                    },
                                    onExportEvent = vm::exportEventJson,
                                    onDeleteEvent = vm::deleteEvent,
                                    onImportEventClick = {
                                        importEventLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    },
                                    onOpenRemoteMode = { rootDest = RootDestination.REMOTE_CONTROL },
                                    onStartSoloMode = {
                                        vm.createSoloCompanionEvent()
                                        rootDest = RootDestination.EVENT_DETAIL
                                    }
                                )
                            }
                        }
                    }

                    RootDestination.REMOTE_CONTROL -> {
                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    title = { Text("Пульт управления") },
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
                                    title = { Text("Настройки программы") },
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
                                    onReconnectIpc = vm::reconnectIpc,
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
                                    speechModelMegabytes = vm.speechModelMegabytes,
                                    onDownloadSpeechModel = vm::downloadSpeechModel,
                                    onCancelSpeechModel = vm::cancelSpeechModelDownload,
                                    onDeleteSpeechModel = vm::deleteSpeechModel
                                )
                            }
                        }
                    }

                    RootDestination.EVENT_DETAIL -> {
                        val navController = rememberNavController()
                        val backStackEntry by navController.currentBackStackEntryAsState()
                        val currentRoute = backStackEntry?.destination?.route ?: TamadaTab.SCENARIO.route

                        fun navigateToTab(route: String) {
                            navController.navigate(route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }

                        Scaffold(
                            topBar = {
                                if (!state.dimScreenForTripod) {
                                    TopAppBar(
                                        title = { Text(state.eventTitle.ifBlank { "Мероприятие" }) },
                                        navigationIcon = {
                                            IconButton(onClick = ::leaveEvent) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription = "Все мероприятия"
                                                )
                                            }
                                        },
                                        actions = {
                                            IconButton(onClick = {
                                                settingsReturnTo = RootDestination.EVENT_DETAIL
                                                rootDest = RootDestination.APP_SETTINGS
                                            }) {
                                                Icon(Icons.Default.Settings, contentDescription = "Настройки программы")
                                            }
                                        }
                                    )
                                }
                            },
                            bottomBar = {
                                if (!state.dimScreenForTripod) {
                                    NavigationBar {
                                        TamadaTab.entries.forEach { tab ->
                                            NavigationBarItem(
                                                selected = currentRoute == tab.route,
                                                onClick = { navigateToTab(tab.route) },
                                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                                label = { Text(tab.label) }
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            NavHost(
                                navController = navController,
                                startDestination = TamadaTab.SCENARIO.route,
                                modifier = Modifier.padding(innerPadding)
                            ) {
                                composable(TamadaTab.SCENARIO.route) {
                                    ScenarioScreen(
                                        state = state,
                                        onUpdateScenario = vm::updateScenario,
                                        onUpdateSoloProfile = vm::updateSoloProfile,
                                        onDictatedSoloInfo = vm::appendDictatedSoloInfo,
                                        onListen = vm::listenOnDevice,
                                        onGenerateScenario = vm::generateScenarioScript
                                    )
                                }
                                composable(TamadaTab.PLAN.route) {
                                    SetupScreen(
                                        state = state,
                                        onUpdateEventTitle = vm::updateEventTitle,
                                        onExportEvent = vm::exportActiveEventJson,
                                        onSelectMode = vm::updatePartyMode,
                                        onChangeHours = vm::updateDurationHours,
                                        onUpdateTableMenuText = vm::updateTableMenuText,
                                        onNextToGuests = { navigateToTab(TamadaTab.GUESTS.route) }
                                    )
                                }
                                composable(TamadaTab.GUESTS.route) {
                                    GuestCheckInScreen(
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
                                        onStartLive = {
                                            vm.startParty()
                                            navigateToTab(TamadaTab.LIVE.route)
                                        }
                                    )
                                }
                                composable(TamadaTab.GAMES.route) {
                                    GamesScreen(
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
                                        onToggleLanguage = vm::toggleGameLanguage,
                                        onStartBattleship = vm::startNewBattleship,
                                        onFireBattleship = vm::fireBattleshipAt
                                    )
                                }
                                composable(TamadaTab.LIVE.route) {
                                    LiveHostScreen(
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
                                        onCycleDanceLimit = vm::cycleDanceLimitMinutes,
                                        onToggleAutoVideo = vm::setAutoRecordToastVideo,
                                        onToastVideoSaved = vm::onToastVideoSaved,
                                        onStartChildPoem = vm::startChildPoemRecording,
                                        onCycleCloudMusic = vm::cycleCloudMusicService,
                                        onCycleMusicTimeout = vm::cycleMusicTimeoutPolicy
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
