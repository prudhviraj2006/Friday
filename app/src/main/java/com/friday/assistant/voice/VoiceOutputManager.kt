package com.friday.assistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles spoken replies using Android TextToSpeech with English output and audio focus.
 */
class VoiceOutputManager(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)

    @Volatile
    private var isReady = false

    @Volatile
    private var initFailed = false

    private var pendingText: String? = null
    private var pendingOnStart: (() -> Unit)? = null
    private var pendingOnDone: (() -> Unit)? = null

    private val callbacks = ConcurrentHashMap<String, Pair<() -> Unit, () -> Unit>>()
    private var focusRequest: AudioFocusRequest? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            isReady = false
            initFailed = true
            pendingOnDone?.invoke()
            clearPending()
            return
        }

        val engine = tts ?: return
        val langResult = engine.setLanguage(Locale.US)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
        }
        engine.setSpeechRate(1.03f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                callbacks[utteranceId]?.first?.invoke()
            }

            override fun onDone(utteranceId: String?) {
                abandonFocus()
                callbacks.remove(utteranceId)?.second?.invoke()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                abandonFocus()
                callbacks.remove(utteranceId)?.second?.invoke()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                abandonFocus()
                callbacks.remove(utteranceId)?.second?.invoke()
            }
        })

        isReady = true
        val queued = pendingText
        if (queued != null) {
            val startCb = pendingOnStart ?: {}
            val doneCb = pendingOnDone ?: {}
            clearPending()
            speak(queued, startCb, doneCb)
        }
    }

    fun speak(
        text: String,
        onStart: () -> Unit = {},
        onDone: () -> Unit = {}
    ) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) {
            onDone()
            return
        }

        if (initFailed || tts == null) {
            onDone()
            return
        }

        if (!isReady) {
            pendingText = cleaned
            pendingOnStart = onStart
            pendingOnDone = onDone
            return
        }

        requestFocus()
        val utteranceId = UUID.randomUUID().toString()
        callbacks[utteranceId] = onStart to onDone
        val result = tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            callbacks.remove(utteranceId)
            abandonFocus()
            onDone()
        }
    }

    fun stop() {
        clearPending()
        callbacks.values.forEach { it.second.invoke() }
        callbacks.clear()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        abandonFocus()
    }

    fun shutdown() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }

    private fun clearPending() {
        pendingText = null
        pendingOnStart = null
        pendingOnDone = null
    }

    private fun requestFocus() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .build()
            focusRequest = req
            manager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
        }
    }

    private fun abandonFocus() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { manager.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(null)
        }
    }
}
