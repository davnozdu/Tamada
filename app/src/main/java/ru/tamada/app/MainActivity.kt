package ru.tamada.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import ru.tamada.app.ui.screens.GamesScreen
import ru.tamada.app.ui.screens.GuestCheckInScreen
import ru.tamada.app.ui.screens.LiveHostScreen
import ru.tamada.app.ui.screens.ScenarioScreen
import ru.tamada.app.ui.screens.SetupScreen
import ru.tamada.app.ui.theme.TamadaTheme

private enum class TamadaTab(val route: String, val label: String, val icon: ImageVector) {
    SCENARIO("scenario", "Сценарий", Icons.Default.AutoAwesome),
    PLAN("setup", "План", Icons.Default.Settings),
    GUESTS("guests", "Гости", Icons.Default.Group),
    GAMES("games", "Игры", Icons.Default.Casino),
    LIVE("live", "Эфир", Icons.Default.Videocam)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            TamadaTheme {
                val navController = rememberNavController()
                val vm: TamadaViewModel = viewModel()
                val state by vm.uiState.collectAsStateWithLifecycle()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route ?: TamadaTab.SCENARIO.route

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
                    if (uri != null) vm.importEventFromUri(uri)
                }

                LaunchedEffect(Unit) {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                    )
                }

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
                                onGenerateScenario = vm::generateScenarioScript
                            )
                        }
                        composable(TamadaTab.PLAN.route) {
                            SetupScreen(
                                state = state,
                                onUpdateEventTitle = vm::updateEventTitle,
                                onCreateNewEvent = vm::createNewEvent,
                                onSelectEvent = vm::selectEvent,
                                onExportEvent = vm::exportActiveEventJson,
                                onImportEventClick = {
                                    importEventLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onSelectMode = vm::updatePartyMode,
                                onChangeHours = vm::updateDurationHours,
                                onUpdateBottles = vm::updateDrinkBottles,
                                onUpdateTableMenuText = vm::updateTableMenuText,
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
                                onCheckUpdate = vm::checkForAppUpdate,
                                onInstallUpdate = vm::downloadAndInstallUpdate,
                                onRunBenchmark = vm::runNeuralBenchmark,
                                onUpdateTelegramToken = vm::updateTelegramBotToken,
                                onVerifyTelegramBot = vm::verifyTelegramBot,
                                onDiscoverTelegramGuests = vm::discoverTelegramGuests,
                                onBindTelegramChat = vm::bindTelegramChatToGuest,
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
                                onSendSecretToGuest = vm::sendSecretGameCardToGuest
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
                                onConfirmGuestFloor = vm::confirmGuestFloor,
                                onFinishGuestFloor = vm::finishGuestFloorAndThank,
                                onTriggerSfx = vm::triggerSoundEffect,
                                onToggleMusic = vm::toggleBackgroundMusic
                            )
                        }
                    }
                }
            }
        }
    }
}
