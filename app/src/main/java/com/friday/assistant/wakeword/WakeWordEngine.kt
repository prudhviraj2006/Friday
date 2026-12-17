package com.friday.assistant.wakeword

import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineException
import ai.picovoice.porcupine.PorcupineManager
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.friday.assistant.core.security.EncryptedKeyStore
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlin.concurrent.thread
import kotlin.math.max

sealed interface WakeStartResult {
    data class Started(val activeKeywordLabel: String) : WakeStartResult
    data class NeedsSetup(val reason: String) : WakeStartResult
    data class Error(val message: String) : WakeStartResult
}

interface WakeWordEngine {
    fun start(onDetected: (keywordLabel: String) -> Unit): WakeStartResult
    fun stop()
}

/**
 * Fully offline, zero-key on-device "Hey Friday" keyword spotter powered by Sherpa-ONNX.
 */
class SherpaWakeWordEngine(
    private val context: Context,
    private val keyStore: EncryptedKeyStore
) : WakeWordEngine {

    @Volatile
    private var running = false
    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null

    @SuppressLint("MissingPermission")
    override fun start(onDetected: (keywordLabel: String) -> Unit): WakeStartResult {
        stop()

        val sensitivity = keyStore.getWakeSensitivity().coerceIn(0.2f, 0.95f)
        // Map sensitivity (0.2..0.95) -> threshold (0.60..0.08): higher sensitivity = lower threshold
        val threshold = (0.75f - (sensitivity * 0.65f)).coerceIn(0.08f, 0.60f)

        val kwsSpotter = try {
            val transducer = OnlineTransducerModelConfig().apply {
                encoder = "kws/encoder.int8.onnx"
                decoder = "kws/decoder.onnx"
                joiner = "kws/joiner.int8.onnx"
            }
            val modelConfig = OnlineModelConfig().apply {
                this.transducer = transducer
                tokens = "kws/tokens.txt"
                numThreads = 2
                modelType = "zipformer2"
                provider = "cpu"
                debug = false
            }
            val featConfig = FeatureConfig().apply {
                sampleRate = SAMPLE_RATE
                featureDim = 80
            }
            val config = KeywordSpotterConfig().apply {
                this.featConfig = featConfig
                this.modelConfig = modelConfig
                maxActivePaths = 4
                keywordsFile = "kws/keywords.txt"
                keywordsScore = 1.5f
                keywordsThreshold = threshold
                numTrailingBlanks = 1
            }
            KeywordSpotter(context.applicationContext.assets, config)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to initialize Sherpa KeywordSpotter", e)
            return WakeStartResult.Error(
                "Offline wake word model failed to load: ${e.message ?: "unknown error"}"
            )
        }

        val minBufBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufBytes <= 0) {
            kwsSpotter.release()
            return WakeStartResult.Error("Device microphone does not support 16kHz PCM audio.")
        }

        val bufferBytes = max(minBufBytes * 2, SAMPLE_RATE / 5 * 2)
        val recorder = createAudioRecord(bufferBytes)
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            kwsSpotter.release()
            return WakeStartResult.Error(
                "Could not open microphone for wake word (another app may be using it)."
            )
        }

        val kwsStream = try {
            kwsSpotter.createStream("")
        } catch (e: Throwable) {
            recorder.release()
            kwsSpotter.release()
            return WakeStartResult.Error("Could not create wake word stream: ${e.message}")
        }

        spotter = kwsSpotter
        stream = kwsStream
        audioRecord = recorder
        running = true

        try {
            recorder.startRecording()
        } catch (e: SecurityException) {
            stop()
            return WakeStartResult.Error("Microphone permission denied: ${e.message}")
        } catch (e: Exception) {
            stop()
            return WakeStartResult.Error("Failed to start microphone recording: ${e.message}")
        }

        workerThread = thread(start = true, name = "FridaySherpaKws") {
            val shortBuf = ShortArray(CHUNK_SAMPLES)
            val floatBuf = FloatArray(CHUNK_SAMPLES)
            try {
                while (running) {
                    val readCount = recorder.read(shortBuf, 0, shortBuf.size)
                    if (readCount <= 0) {
                        if (readCount < 0) {
                            Log.w(TAG, "AudioRecord.read returned error $readCount")
                        }
                        continue
                    }

                    for (i in 0 until readCount) {
                        floatBuf[i] = shortBuf[i] / 32768.0f
                    }
                    val samples = if (readCount == floatBuf.size) floatBuf else floatBuf.copyOf(readCount)
                    kwsStream.acceptWaveform(samples, SAMPLE_RATE)

                    while (running && kwsSpotter.isReady(kwsStream)) {
                        kwsSpotter.decode(kwsStream)
                        val result = kwsSpotter.getResult(kwsStream)
                        if (result.keyword.isNotBlank()) {
                            Log.i(TAG, "Sherpa detected wake keyword: ${result.keyword}")
                            kwsSpotter.reset(kwsStream)
                            running = false
                            releaseAudioAndNative()
                            onDetected("Hey Friday")
                            return@thread
                        }
                    }
                }
            } catch (t: Throwable) {
                if (running) {
                    Log.e(TAG, "Sherpa wake word loop crashed", t)
                }
            }
        }

        return WakeStartResult.Started("Hey Friday")
    }

    override fun stop() {
        running = false
        val threadToJoin = workerThread
        workerThread = null
        releaseAudioAndNative()
        if (threadToJoin != null && threadToJoin !== Thread.currentThread()) {
            try {
                threadToJoin.join(400L)
            } catch (_: InterruptedException) {
            }
        }
    }

    @Synchronized
    private fun releaseAudioAndNative() {
        val rec = audioRecord
        audioRecord = null
        if (rec != null) {
            try {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            } catch (_: Exception) {
            }
            try {
                rec.release()
            } catch (_: Exception) {
            }
        }

        val st = stream
        stream = null
        try {
            st?.release()
        } catch (_: Exception) {
        }

        val sp = spotter
        spotter = null
        try {
            sp?.release()
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            try {
                val ar = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
                if (ar.state == AudioRecord.STATE_INITIALIZED) return ar
                ar.release()
            } catch (_: Exception) {
            }
        }
        return null
    }

    companion object {
        private const val TAG = "SherpaWakeWord"
        private const val SAMPLE_RATE = 16000
        private const val CHUNK_SAMPLES = 1600 // 100ms
    }
}

class PorcupineWakeWordEngine(
    private val context: Context,
    private val keyStore: EncryptedKeyStore
) : WakeWordEngine {

    private var porcupineManager: PorcupineManager? = null

    override fun start(onDetected: (keywordLabel: String) -> Unit): WakeStartResult {
        stop()

        val accessKey = keyStore.getPicovoiceAccessKey()
        if (accessKey.isBlank()) {
            return WakeStartResult.NeedsSetup(
                "Porcupine mode needs a Picovoice AccessKey in Settings, or switch to Built-in Offline \"Hey Friday\"."
            )
        }

        val sensitivity = keyStore.getWakeSensitivity()
        val importedPpn = keyStore.getImportedCustomWakeWordFile()
        val hasAssetPpn = hasAssetFile(EncryptedKeyStore.ASSET_PPN_PATH)

        val keywordLabel: String
        val builder = PorcupineManager.Builder()
            .setAccessKey(accessKey)
            .setSensitivity(sensitivity)

        when {
            importedPpn != null -> {
                builder.setKeywordPath(importedPpn.absolutePath)
                keywordLabel = "Hey Friday"
            }
            hasAssetPpn -> {
                builder.setKeywordPath(EncryptedKeyStore.ASSET_PPN_PATH)
                keywordLabel = "Hey Friday"
            }
            keyStore.isUseBuiltInFallback() -> {
                val builtIn = parseBuiltInKeyword(keyStore.getBuiltInFallbackKeyword())
                builder.setKeyword(builtIn)
                keywordLabel = builtIn.name.lowercase().replaceFirstChar { it.uppercase() }
            }
            else -> {
                return WakeStartResult.NeedsSetup(
                    "Import your \"Hey Friday\" .ppn file in Settings (or switch to Built-in Offline mode)."
                )
            }
        }

        return try {
            val manager = builder.build(context.applicationContext) { keywordIndex ->
                if (keywordIndex >= 0) {
                    onDetected(keywordLabel)
                }
            }
            manager.start()
            porcupineManager = manager
            WakeStartResult.Started(keywordLabel)
        } catch (e: PorcupineException) {
            val msg = e.message?.takeIf { it.isNotBlank() }
                ?: "Wake word engine failed to start. Verify your AccessKey and .ppn file."
            if (msg.contains("AccessKey", ignoreCase = true) ||
                msg.contains("activation", ignoreCase = true)
            ) {
                WakeStartResult.NeedsSetup("Invalid or expired Picovoice AccessKey: $msg")
            } else {
                WakeStartResult.Error(msg)
            }
        } catch (e: SecurityException) {
            WakeStartResult.Error("Microphone permission denied: ${e.message ?: "check permissions"}")
        } catch (e: Exception) {
            WakeStartResult.Error(e.message ?: "Unexpected error starting wake word listener.")
        }
    }

    override fun stop() {
        val manager = porcupineManager ?: return
        porcupineManager = null
        try {
            manager.stop()
        } catch (_: Exception) {
        }
        try {
            manager.delete()
        } catch (_: Exception) {
        }
    }

    private fun hasAssetFile(assetPath: String): Boolean {
        return try {
            context.assets.open(assetPath).use { true }
        } catch (_: Exception) {
            false
        }
    }

    private fun parseBuiltInKeyword(name: String): Porcupine.BuiltInKeyword {
        return runCatching { Porcupine.BuiltInKeyword.valueOf(name.uppercase()) }
            .getOrDefault(Porcupine.BuiltInKeyword.JARVIS)
    }
}
