package com.friday.assistant.core.state

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared reactive state bridge between Foreground Services, Accessibility Service, and Compose UI.
 */
object FridayStateHolder {

    private val nextId = AtomicLong(10L)
    private val _state = MutableStateFlow(FridayUiState())
    val state: StateFlow<FridayUiState> = _state.asStateFlow()

    private val _wakeEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val wakeEvents: SharedFlow<String> = _wakeEvents.asSharedFlow()

    fun updateWakeStatus(status: WakeServiceStatus) {
        _state.update { current ->
            val updatedOrb = when (status) {
                is WakeServiceStatus.Stopped,
                is WakeServiceStatus.Error,
                is WakeServiceStatus.NeedsSetup,
                WakeServiceStatus.PausedNoMicPermission ->
                    if (current.orbState == OrbState.LISTENING) OrbState.IDLE else current.orbState
                else -> current.orbState
            }
            current.copy(wakeStatus = status, orbState = updatedOrb)
        }
    }

    fun setOrbState(orbState: OrbState) {
        _state.update {
            it.copy(
                orbState = orbState,
                partialTranscript = if (orbState != OrbState.LISTENING) "" else it.partialTranscript
            )
        }
    }

    fun setPartialTranscript(transcript: String) {
        _state.update { it.copy(partialTranscript = transcript) }
    }

    fun setPendingConfirmation(confirmation: PendingConfirmation?) {
        _state.update { it.copy(pendingConfirmation = confirmation) }
    }

    fun setFlashlightOn(enabled: Boolean) {
        _state.update { it.copy(isFlashlightOn = enabled) }
    }

    fun setScreenInteractive(isInteractive: Boolean) {
        _state.update { it.copy(isScreenInteractive = isInteractive) }
    }

    fun refreshConfigFlags(
        hasMicPermission: Boolean,
        hasNotificationPermission: Boolean,
        hasContactsPermission: Boolean,
        hasCallPermission: Boolean,
        hasSmsPermission: Boolean,
        isAccessibilityEnabled: Boolean,
        isBatteryOptimizationIgnored: Boolean,
        wakeEngineMode: String,
        hasPicovoiceKey: Boolean,
        hasHeyFridayModel: Boolean,
        useBuiltInFallback: Boolean,
        builtInFallbackKeyword: String,
        wakeSensitivity: Float,
        hasAiApiKey: Boolean,
        aiProvider: String,
        aiModel: String,
        aiBaseUrl: String
    ) {
        _state.update {
            it.copy(
                hasMicPermission = hasMicPermission,
                hasNotificationPermission = hasNotificationPermission,
                hasContactsPermission = hasContactsPermission,
                hasCallPermission = hasCallPermission,
                hasSmsPermission = hasSmsPermission,
                isAccessibilityEnabled = isAccessibilityEnabled,
                isBatteryOptimizationIgnored = isBatteryOptimizationIgnored,
                wakeEngineMode = wakeEngineMode,
                hasPicovoiceKey = hasPicovoiceKey,
                hasHeyFridayModel = hasHeyFridayModel,
                useBuiltInFallback = useBuiltInFallback,
                builtInFallbackKeyword = builtInFallbackKeyword,
                wakeSensitivity = wakeSensitivity,
                hasAiApiKey = hasAiApiKey,
                aiProvider = aiProvider,
                aiModel = aiModel,
                aiBaseUrl = aiBaseUrl
            )
        }
    }

    fun emitWakeDetected(keywordLabel: String) {
        _state.update { current ->
            current.copy(
                orbState = OrbState.LISTENING,
                wakeDetectionCount = current.wakeDetectionCount + 1
            )
        }
        _wakeEvents.tryEmit(keywordLabel)
    }

    fun appendCard(sender: MessageSender, text: String, badge: String? = null) {
        _state.update { current ->
            val card = ConversationCard(
                id = nextId.incrementAndGet(),
                sender = sender,
                text = text,
                badge = badge
            )
            current.copy(messages = (current.messages + card).takeLast(30))
        }
    }
}
