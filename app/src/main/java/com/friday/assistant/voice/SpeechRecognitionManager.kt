package com.friday.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Wraps Android's SpeechRecognizer on the main thread with clean callbacks and
 * human-readable error messages.
 */
class SpeechRecognitionManager(private val context: Context) {

    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var isActive = false

    fun startListening(
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError("Speech recognition service is not available on this device. Install or enable the Google app.")
            return
        }

        stopListening()

        val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
        recognizer = sr
        isActive = true

        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    onPartialResult(text)
                }
            }

            override fun onResults(results: Bundle?) {
                isActive = false
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                cleanup()
                if (spoken.isNotEmpty()) {
                    onFinalResult(spoken)
                } else {
                    onError("I didn't catch that. Try speaking again.")
                }
            }

            override fun onError(error: Int) {
                if (!isActive) return
                isActive = false
                cleanup()
                onError(mapErrorMessage(error))
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        try {
            sr.startListening(intent)
        } catch (e: Exception) {
            isActive = false
            cleanup()
            onError(e.message ?: "Failed to start speech recognizer.")
        }
    }

    fun stopListening() {
        isActive = false
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
        }
        cleanup()
    }

    fun destroy() {
        isActive = false
        cleanup()
    }

    private fun cleanup() {
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    private fun mapErrorMessage(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Another app may be using the mic."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer cancelled."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition. Check your connection."
        SpeechRecognizer.ERROR_NO_MATCH -> "I didn't hear a clear command. Tap the mic or say \"Hey Friday\" again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Please try again."
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition server error. Please try again."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
        else -> "Speech recognition error (code $code)."
    }
}
