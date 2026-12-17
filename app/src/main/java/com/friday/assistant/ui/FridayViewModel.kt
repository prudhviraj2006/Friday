package com.friday.assistant.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.friday.assistant.accessibility.FridayAccessibilityService
import com.friday.assistant.core.AssistantCoordinator
import com.friday.assistant.core.security.EncryptedKeyStore
import com.friday.assistant.core.state.FridayStateHolder
import com.friday.assistant.core.state.FridayUiState
import com.friday.assistant.core.state.OrbState
import com.friday.assistant.core.state.WakeServiceStatus
import com.friday.assistant.wakeword.WakeWordServiceController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FridayViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val coordinator = AssistantCoordinator.getInstance(appContext)
    val keyStore: EncryptedKeyStore = coordinator.keyStore

    val uiState: StateFlow<FridayUiState> = FridayStateHolder.state

    private val _settingsBanner = MutableStateFlow<String?>(null)
    val settingsBanner: StateFlow<String?> = _settingsBanner.asStateFlow()

    init {
        refreshPermissionsAndConfig()
    }

    fun isOnboardingCompleted(): Boolean = keyStore.isOnboardingCompleted()

    fun completeOnboarding() {
        keyStore.setOnboardingCompleted(true)
    }

    fun refreshPermissionsAndConfig() {
        val hasMic = hasPermission(Manifest.permission.RECORD_AUDIO)
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val hasContacts = hasPermission(Manifest.permission.READ_CONTACTS)
        val hasCall = hasPermission(Manifest.permission.CALL_PHONE)
        val hasSms = hasPermission(Manifest.permission.SEND_SMS)
        val hasAccessibility = FridayAccessibilityService.isServiceEnabled(appContext)
        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val batteryIgnored = powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: false

        val hasAssetPpn = runCatching {
            appContext.assets.open(EncryptedKeyStore.ASSET_PPN_PATH).use { true }
        }.getOrDefault(false)
        val hasCustomModel = keyStore.getImportedCustomWakeWordFile() != null || hasAssetPpn

        FridayStateHolder.refreshConfigFlags(
            hasMicPermission = hasMic,
            hasNotificationPermission = hasNotif,
            hasContactsPermission = hasContacts,
            hasCallPermission = hasCall,
            hasSmsPermission = hasSms,
            isAccessibilityEnabled = hasAccessibility,
            isBatteryOptimizationIgnored = batteryIgnored,
            wakeEngineMode = keyStore.getWakeEngineMode(),
            hasPicovoiceKey = keyStore.getPicovoiceAccessKey().isNotBlank(),
            hasHeyFridayModel = hasCustomModel,
            useBuiltInFallback = keyStore.isUseBuiltInFallback(),
            builtInFallbackKeyword = keyStore.getBuiltInFallbackKeyword(),
            wakeSensitivity = keyStore.getWakeSensitivity(),
            hasAiApiKey = keyStore.getAiApiKey().isNotBlank(),
            aiProvider = keyStore.getAiProvider(),
            aiModel = keyStore.getAiModel(),
            aiBaseUrl = keyStore.getAiBaseUrl()
        )
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun toggleWakeService(onMissingMicPermission: () -> Unit) {
        refreshPermissionsAndConfig()
        val current = uiState.value
        val running = current.wakeStatus is WakeServiceStatus.Listening ||
            current.wakeStatus is WakeServiceStatus.Starting

        if (running) {
            WakeWordServiceController.stop(appContext)
            return
        }

        if (!current.hasMicPermission) {
            FridayStateHolder.updateWakeStatus(WakeServiceStatus.PausedNoMicPermission)
            onMissingMicPermission()
            return
        }

        WakeWordServiceController.start(appContext)
    }

    fun startWakeServiceIfReady() {
        refreshPermissionsAndConfig()
        val current = uiState.value
        val alreadyRunning = current.wakeStatus is WakeServiceStatus.Listening ||
            current.wakeStatus is WakeServiceStatus.Starting
        val porcupineReady = current.hasPicovoiceKey &&
            (current.hasHeyFridayModel || current.useBuiltInFallback)
        val engineReady = current.wakeEngineMode != EncryptedKeyStore.ENGINE_PORCUPINE || porcupineReady
        if (!alreadyRunning && current.hasMicPermission && engineReady) {
            WakeWordServiceController.start(appContext)
        }
    }

    fun onMicButtonTapped(onMissingMicPermission: () -> Unit) {
        refreshPermissionsAndConfig()
        if (!uiState.value.hasMicPermission) {
            FridayStateHolder.appendCard(
                sender = com.friday.assistant.core.state.MessageSender.SYSTEM,
                text = "Microphone permission is required before listening.",
                badge = "Permission"
            )
            onMissingMicPermission()
            return
        }

        when (uiState.value.orbState) {
            OrbState.LISTENING -> coordinator.stopVoiceCapture()
            OrbState.SPEAKING -> coordinator.interruptSpeaking()
            else -> {
                val wasWakeActive = WakeWordServiceController.isServiceActive()
                if (wasWakeActive) {
                    WakeWordServiceController.pauseForManualSpeech(appContext)
                }
                coordinator.startVoiceTurn(
                    wakeLabel = null,
                    initialDelayMs = if (wasWakeActive) 180L else 0L,
                    onCycleFinished = {
                        if (wasWakeActive) {
                            WakeWordServiceController.resumeAfterManualSpeech(appContext)
                        }
                    }
                )
            }
        }
    }

    fun onOrbTapped(onMissingMicPermission: () -> Unit) {
        when (uiState.value.orbState) {
            OrbState.SPEAKING -> coordinator.interruptSpeaking()
            OrbState.LISTENING -> coordinator.stopVoiceCapture()
            else -> onMicButtonTapped(onMissingMicPermission)
        }
    }

    fun setWakeEngineMode(mode: String) {
        keyStore.setWakeEngineMode(mode)
        refreshPermissionsAndConfig()
        _settingsBanner.value = if (mode == EncryptedKeyStore.ENGINE_PORCUPINE) {
            "Wake engine set to Picovoice Porcupine."
        } else {
            "Wake engine set to Built-in Offline \"Hey Friday\"."
        }
        WakeWordServiceController.restartIfActive(appContext)
    }

    fun submitTextCommand(text: String) {
        coordinator.submitTextCommand(text)
    }

    fun confirmPendingAction() {
        coordinator.confirmPendingAction()
    }

    fun cancelPendingAction() {
        coordinator.cancelPendingAction()
    }

    fun setScreenInteractive(interactive: Boolean) {
        FridayStateHolder.setScreenInteractive(interactive)
    }

    fun savePicovoiceKey(key: String) {
        keyStore.savePicovoiceAccessKey(key)
        refreshPermissionsAndConfig()
        _settingsBanner.value = if (key.isBlank()) {
            "Picovoice AccessKey cleared."
        } else {
            "Picovoice AccessKey encrypted and saved."
        }
        WakeWordServiceController.restartIfActive(appContext)
    }

    fun importPpnFile(uri: Uri) {
        keyStore.importCustomWakeWordFile(uri)
            .onSuccess {
                refreshPermissionsAndConfig()
                _settingsBanner.value = "Imported custom \"Hey Friday\" wake word file."
                WakeWordServiceController.restartIfActive(appContext)
            }
            .onFailure { err ->
                _settingsBanner.value = "Could not import .ppn file: ${err.message}"
            }
    }

    fun clearPpnFile() {
        keyStore.clearImportedCustomWakeWordFile()
        refreshPermissionsAndConfig()
        _settingsBanner.value = "Cleared imported .ppn file."
        WakeWordServiceController.restartIfActive(appContext)
    }

    fun setUseBuiltInFallback(enabled: Boolean) {
        keyStore.setUseBuiltInFallback(enabled)
        refreshPermissionsAndConfig()
        WakeWordServiceController.restartIfActive(appContext)
    }

    fun setBuiltInFallbackKeyword(keyword: String) {
        keyStore.setBuiltInFallbackKeyword(keyword)
        refreshPermissionsAndConfig()
        WakeWordServiceController.restartIfActive(appContext)
    }

    fun setWakeSensitivity(value: Float) {
        keyStore.setWakeSensitivity(value)
        refreshPermissionsAndConfig()
        WakeWordServiceController.restartIfActive(appContext)
    }

    fun saveAiConfig(providerId: String, model: String, baseUrl: String, apiKey: String) {
        keyStore.setAiProvider(providerId)
        keyStore.setAiModel(model)
        keyStore.setAiBaseUrl(baseUrl)
        keyStore.saveAiApiKey(apiKey)
        refreshPermissionsAndConfig()
        _settingsBanner.value = if (apiKey.isBlank()) {
            "AI settings saved (API key cleared)."
        } else {
            "AI settings and encrypted API key saved."
        }
    }

    fun clearSettingsBanner() {
        _settingsBanner.value = null
    }
}
