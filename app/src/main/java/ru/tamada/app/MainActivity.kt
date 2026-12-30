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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ru.tamada.app.domain.PacingMode
import ru.tamada.app.ui.TamadaViewModel
import ru.tamada.app.ui.screens.GuestCheckInScreen
import ru.tamada.app.ui.screens.LiveHostScreen
import ru.tamada.app.ui.screens.SetupScreen
import ru.tamada.app.ui.theme.TamadaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            TamadaTheme {
                val navController = rememberNavController()
                val vm: TamadaViewModel = viewModel()
                val state by vm.uiState.collectAsStateWithLifecycle()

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

                LaunchedEffect(Unit) {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                    )
                }

                Scaffold { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = "setup",
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable("setup") {
                            SetupScreen(
                                state = state,
                                onSelectMode = vm::updatePartyMode,
                                onChangeHours = vm::updateDurationHours,
                                onUpdateBottles = vm::updateDrinkBottles,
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
                                onNextToGuests = { navController.navigate("guests") }
                            )
                        }
                        composable("guests") {
                            GuestCheckInScreen(
                                state = state,
                                onRecordAndAddGuest = vm::recordAndAddGuest,
                                onQuickAddGuest = vm::addGuestQuick,
                                onStartLive = {
                                    vm.startParty()
                                    navController.navigate("live")
                                }
                            )
                        }
                        composable("live") {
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
                                onStopParty = {
                                    vm.stopParty()
                                    navController.popBackStack("setup", inclusive = false)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
