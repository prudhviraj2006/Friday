package com.friday.assistant.core

import android.content.Context
import com.friday.assistant.actions.CallAndMessagingActions
import com.friday.assistant.actions.DeviceActions
import com.friday.assistant.core.haptics.FridayHaptics
import com.friday.assistant.core.router.CommandRouter
import com.friday.assistant.core.security.EncryptedKeyStore
import com.friday.assistant.core.state.FridayStateHolder
import com.friday.assistant.core.state.MessageSender
import com.friday.assistant.core.state.OrbState
import com.friday.assistant.voice.SpeechRecognitionManager
import com.friday.assistant.voice.VoiceOutputManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coordinates wake-word handoff, SpeechRecognizer, CommandRouter, confirmation gates,
 * and TextToSpeech replies across both the Foreground Service and MainActivity.
 */
class AssistantCoordinator private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val keyStore = EncryptedKeyStore(appContext)
    val deviceActions = DeviceActions(appContext).apply { registerTorchObserver() }
    private val speechRecognizer = SpeechRecognitionManager(appContext)
    private val voiceOutput = VoiceOutputManager(appContext)
    private val commandRouter = CommandRouter(appContext, deviceActions, keyStore)

    private var onListeningCycleFinished: (() -> Unit)? = null
    private var ttsWatchdogJob: Job? = null

    fun startVoiceTurn(
        wakeLabel: String? = null,
        initialDelayMs: Long = 0L,
        onCycleFinished: () -> Unit = {}
    ) {
        mainScope.launch {
            ttsWatchdogJob?.cancel()
            onListeningCycleFinished = onCycleFinished
            voiceOutput.stop()

            if (wakeLabel != null) {
                FridayStateHolder.appendCard(
                    sender = MessageSender.SYSTEM,
                    text = "Heard \"$wakeLabel\"",
                    badge = "Wake"
                )
            }

            FridayStateHolder.setOrbState(OrbState.LISTENING)
            FridayStateHolder.setPartialTranscript("")

            if (initialDelayMs > 0L) {
                delay(initialDelayMs)
            }

            speechRecognizer.startListening(
                onPartialResult = { partial ->
                    FridayStateHolder.setPartialTranscript(partial)
                },
                onFinalResult = { finalText ->
                    processUtterance(finalText, speakReply = true)
                },
                onError = { errorMsg ->
                    FridayStateHolder.setOrbState(OrbState.IDLE)
                    FridayStateHolder.appendCard(
                        sender = MessageSender.SYSTEM,
                        text = errorMsg,
                        badge = "Mic"
                    )
                    finishCycle()
                }
            )
        }
    }

    fun stopVoiceCapture() {
        mainScope.launch {
            speechRecognizer.stopListening()
            FridayStateHolder.setOrbState(OrbState.IDLE)
            finishCycle()
        }
    }

    fun submitTextCommand(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        mainScope.launch {
            voiceOutput.stop()
            processUtterance(cleaned, speakReply = true)
        }
    }

    fun interruptSpeaking() {
        mainScope.launch {
            voiceOutput.stop()
            FridayStateHolder.setOrbState(OrbState.IDLE)
            finishCycle()
        }
    }

    fun confirmPendingAction() {
        val pending = FridayStateHolder.state.value.pendingConfirmation ?: return
        FridayHaptics.tick(appContext)
        FridayStateHolder.setPendingConfirmation(null)
        val outcome = CallAndMessagingActions.executeConfirmed(appContext, pending)
        FridayStateHolder.appendCard(
            sender = MessageSender.FRIDAY,
            text = outcome.spokenReply,
            badge = pending.badge
        )
        speakReply(outcome.spokenReply)
    }

    fun cancelPendingAction() {
        val pending = FridayStateHolder.state.value.pendingConfirmation ?: return
        FridayHaptics.tick(appContext)
        FridayStateHolder.setPendingConfirmation(null)
        val msg = "Cancelled ${pending.badge.lowercase()}."
        FridayStateHolder.appendCard(
            sender = MessageSender.FRIDAY,
            text = msg,
            badge = "Cancelled"
        )
        speakReply(msg)
    }

    private fun processUtterance(utterance: String, speakReply: Boolean) {
        FridayStateHolder.appendCard(MessageSender.USER, utterance)
        FridayStateHolder.setOrbState(OrbState.THINKING)

        mainScope.launch {
            val result = commandRouter.handleCommand(utterance)
            FridayStateHolder.setPendingConfirmation(result.pendingConfirmation)
            FridayStateHolder.appendCard(
                sender = MessageSender.FRIDAY,
                text = result.replyText,
                badge = result.badge
            )

            if (speakReply) {
                speakReply(result.replyText)
            } else {
                FridayStateHolder.setOrbState(OrbState.IDLE)
                finishCycle()
            }
        }
    }

    private fun speakReply(text: String) {
        ttsWatchdogJob?.cancel()
        ttsWatchdogJob = mainScope.launch {
            delay(15_000L)
            if (FridayStateHolder.state.value.orbState == OrbState.SPEAKING ||
                FridayStateHolder.state.value.orbState == OrbState.THINKING
            ) {
                FridayStateHolder.setOrbState(OrbState.IDLE)
                finishCycle()
            }
        }
        voiceOutput.speak(
            text = text,
            onStart = {
                mainScope.launch {
                    FridayStateHolder.setOrbState(OrbState.SPEAKING)
                }
            },
            onDone = {
                mainScope.launch {
                    ttsWatchdogJob?.cancel()
                    if (FridayStateHolder.state.value.orbState == OrbState.SPEAKING ||
                        FridayStateHolder.state.value.orbState == OrbState.THINKING
                    ) {
                        FridayStateHolder.setOrbState(OrbState.IDLE)
                    }
                    finishCycle()
                }
            }
        )
    }

    private fun finishCycle() {
        val cb = onListeningCycleFinished
        onListeningCycleFinished = null
        cb?.invoke()
    }

    companion object {
        @Volatile
        private var instance: AssistantCoordinator? = null

        fun getInstance(context: Context): AssistantCoordinator {
            return instance ?: synchronized(this) {
                instance ?: AssistantCoordinator(context).also { instance = it }
            }
        }
    }
}
