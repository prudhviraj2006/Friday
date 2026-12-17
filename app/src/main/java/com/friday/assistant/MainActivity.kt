package com.friday.assistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.friday.assistant.core.state.FridayStateHolder
import com.friday.assistant.core.state.MessageSender
import com.friday.assistant.ui.FridayViewModel
import com.friday.assistant.ui.screens.HomeScreen
import com.friday.assistant.ui.screens.OnboardingScreen
import com.friday.assistant.ui.screens.SettingsScreen
import com.friday.assistant.ui.theme.FridayTheme

private object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val SETTINGS = "settings"
}

class MainActivity : ComponentActivity() {

    private val viewModel: FridayViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            FridayTheme {
                val navController = rememberNavController()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val settingsBanner by viewModel.settingsBanner.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                var isForeground by remember { mutableStateOf(true) }
                var micDeniedBefore by remember { mutableStateOf(false) }

                // Pause orb animations immediately when screen turns off or activity leaves foreground
                DisposableEffect(lifecycleOwner) {
                    val powerManager = getSystemService(PowerManager::class.java)
                    viewModel.setScreenInteractive(powerManager?.isInteractive ?: true)

                    val screenReceiver = object : BroadcastReceiver() {
                        override fun onReceive(context: Context?, intent: Intent?) {
                            when (intent?.action) {
                                Intent.ACTION_SCREEN_OFF -> viewModel.setScreenInteractive(false)
                                Intent.ACTION_SCREEN_ON -> viewModel.setScreenInteractive(true)
                            }
                        }
                    }
                    val filter = IntentFilter().apply {
                        addAction(Intent.ACTION_SCREEN_OFF)
                        addAction(Intent.ACTION_SCREEN_ON)
                    }
                    ContextCompat.registerReceiver(
                        this@MainActivity,
                        screenReceiver,
                        filter,
                        ContextCompat.RECEIVER_NOT_EXPORTED
                    )

                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> {
                                isForeground = true
                                viewModel.setScreenInteractive(powerManager?.isInteractive ?: true)
                                viewModel.refreshPermissionsAndConfig()
                            }
                            Lifecycle.Event.ON_STOP -> {
                                isForeground = false
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)

                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        unregisterReceiver(screenReceiver)
                    }
                }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.refreshPermissionsAndConfig()
                    if (granted) {
                        micDeniedBefore = false
                        viewModel.startWakeServiceIfReady()
                    } else {
                        micDeniedBefore = true
                        FridayStateHolder.appendCard(
                            sender = MessageSender.SYSTEM,
                            text = "Microphone permission was denied. You can enable it anytime in App Settings.",
                            badge = "Permission"
                        )
                    }
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.refreshPermissionsAndConfig()
                    if (!granted) {
                        FridayStateHolder.appendCard(
                            sender = MessageSender.SYSTEM,
                            text = "Notification permission denied. Background Stop notification may stay hidden on Android 13+.",
                            badge = "Permission"
                        )
                    }
                }

                val contactsPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissionsAndConfig()
                }

                val commsPermissionsLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    viewModel.refreshPermissionsAndConfig()
                }

                val ppnPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importPpnFile(uri)
                    }
                }

                val openAppSettings = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null)
                    )
                    startActivity(intent)
                }

                val openAccessibilitySettings = {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }

                val requestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val startDestination = remember {
                    if (viewModel.isOnboardingCompleted()) Routes.HOME else Routes.ONBOARDING
                }

                NavHost(
                    navController = navController,
                    startDestination = startDestination
                ) {
                    composable(Routes.ONBOARDING) {
                        OnboardingScreen(
                            hasMicPermission = uiState.hasMicPermission,
                            hasNotificationPermission = uiState.hasNotificationPermission,
                            hasContactsPermission = uiState.hasContactsPermission,
                            isAccessibilityEnabled = uiState.isAccessibilityEnabled,
                            micDeniedBefore = micDeniedBefore,
                            onRequestMic = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onRequestNotifications = requestNotifications,
                            onRequestContacts = {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            onOpenAccessibilitySettings = openAccessibilitySettings,
                            onOpenAppSettings = openAppSettings,
                            onContinue = {
                                viewModel.completeOnboarding()
                                viewModel.startWakeServiceIfReady()
                                navController.navigate(Routes.HOME) {
                                    popUpTo(Routes.ONBOARDING) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable(Routes.HOME) {
                        val animationsActive = isForeground && uiState.isScreenInteractive
                        HomeScreen(
                            uiState = uiState,
                            animationsActive = animationsActive,
                            onToggleWakeService = {
                                viewModel.toggleWakeService(
                                    onMissingMicPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                )
                            },
                            onMicClick = {
                                viewModel.onMicButtonTapped(
                                    onMissingMicPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                )
                            },
                            onOrbClick = {
                                viewModel.onOrbTapped(
                                    onMissingMicPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                )
                            },
                            onSubmitText = { viewModel.submitTextCommand(it) },
                            onConfirmPending = { viewModel.confirmPendingAction() },
                            onCancelPending = { viewModel.cancelPendingAction() },
                            onOpenSettings = {
                                viewModel.clearSettingsBanner()
                                navController.navigate(Routes.SETTINGS)
                            },
                            onRequestMicPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onRequestNotificationPermission = requestNotifications,
                            onRequestContactsPermission = {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            onOpenAppSettings = openAppSettings
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            uiState = uiState,
                            initialPicovoiceKey = viewModel.keyStore.getPicovoiceAccessKey(),
                            initialAiApiKey = viewModel.keyStore.getAiApiKey(),
                            statusMessage = settingsBanner,
                            onBack = { navController.popBackStack() },
                            onToggleWakeService = {
                                viewModel.toggleWakeService(
                                    onMissingMicPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                )
                            },
                            onSavePicovoiceKey = viewModel::savePicovoiceKey,
                            onImportPpnFile = {
                                ppnPickerLauncher.launch(arrayOf("*/*"))
                            },
                            onClearPpnFile = viewModel::clearPpnFile,
                            onToggleBuiltInFallback = viewModel::setUseBuiltInFallback,
                            onSelectFallbackKeyword = viewModel::setBuiltInFallbackKeyword,
                            onSelectWakeEngineMode = viewModel::setWakeEngineMode,
                            onSensitivityChanged = viewModel::setWakeSensitivity,
                            onSaveAiConfig = viewModel::saveAiConfig,
                            onOpenAccessibilitySettings = openAccessibilitySettings,
                            onRequestContactsAndCallPermissions = {
                                commsPermissionsLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.READ_CONTACTS,
                                        Manifest.permission.CALL_PHONE,
                                        Manifest.permission.SEND_SMS
                                    )
                                )
                            },
                            onReplayOnboarding = {
                                navController.navigate(Routes.ONBOARDING)
                            }
                        )
                    }
                }
            }
        }
    }
}
