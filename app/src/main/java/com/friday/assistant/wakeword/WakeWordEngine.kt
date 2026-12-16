package com.friday.assistant.wakeword

import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineException
import ai.picovoice.porcupine.PorcupineManager
import android.content.Context
import com.friday.assistant.core.security.EncryptedKeyStore

sealed interface WakeStartResult {
    data class Started(val activeKeywordLabel: String) : WakeStartResult
    data class NeedsSetup(val reason: String) : WakeStartResult
    data class Error(val message: String) : WakeStartResult
}

interface WakeWordEngine {
    fun start(onDetected: (keywordLabel: String) -> Unit): WakeStartResult
    fun stop()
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
                "Add your free Picovoice AccessKey in Settings to enable \"Hey Friday\"."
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
                    "Import your \"Hey Friday\" .ppn file in Settings (or enable the built-in test wake word)."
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
