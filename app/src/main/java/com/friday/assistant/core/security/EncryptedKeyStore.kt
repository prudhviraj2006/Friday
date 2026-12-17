package com.friday.assistant.core.security

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores sensitive keys (Picovoice AccessKey and AI API key) encrypted at rest
 * using hardware-backed Android KeyStore AES-256-GCM keys, alongside non-sensitive settings.
 */
class EncryptedKeyStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun savePicovoiceAccessKey(key: String) {
        saveEncrypted(KEY_PICOVOICE_ACCESS, key.trim())
    }

    fun getPicovoiceAccessKey(): String = readEncrypted(KEY_PICOVOICE_ACCESS)

    fun saveAiApiKey(key: String) {
        saveEncrypted(KEY_AI_API, key.trim())
    }

    fun getAiApiKey(): String = readEncrypted(KEY_AI_API)

    fun setAiProvider(providerId: String) {
        prefs.edit().putString(KEY_AI_PROVIDER, providerId).apply()
    }

    fun getAiProvider(): String =
        prefs.getString(KEY_AI_PROVIDER, DEFAULT_AI_PROVIDER) ?: DEFAULT_AI_PROVIDER

    fun setAiModel(model: String) {
        prefs.edit().putString(KEY_AI_MODEL, model.trim()).apply()
    }

    fun getAiModel(): String = prefs.getString(KEY_AI_MODEL, "") ?: ""

    fun setAiBaseUrl(baseUrl: String) {
        prefs.edit().putString(KEY_AI_BASE_URL, baseUrl.trim()).apply()
    }

    fun getAiBaseUrl(): String = prefs.getString(KEY_AI_BASE_URL, "") ?: ""

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, completed).apply()
    }

    fun isOnboardingCompleted(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)

    fun setWakeSensitivity(sensitivity: Float) {
        prefs.edit().putFloat(KEY_WAKE_SENSITIVITY, sensitivity.coerceIn(0.1f, 1.0f)).apply()
    }

    fun getWakeSensitivity(): Float = prefs.getFloat(KEY_WAKE_SENSITIVITY, 0.65f)

    fun setBuiltInFallbackKeyword(name: String) {
        prefs.edit().putString(KEY_BUILTIN_FALLBACK, name).apply()
    }

    fun getBuiltInFallbackKeyword(): String =
        prefs.getString(KEY_BUILTIN_FALLBACK, DEFAULT_FALLBACK_KEYWORD) ?: DEFAULT_FALLBACK_KEYWORD

    fun setUseBuiltInFallback(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_USE_BUILTIN_FALLBACK, enabled).apply()
    }

    fun isUseBuiltInFallback(): Boolean = prefs.getBoolean(KEY_USE_BUILTIN_FALLBACK, false)

    fun setWakeEngineMode(mode: String) {
        prefs.edit().putString(KEY_WAKE_ENGINE_MODE, mode).apply()
    }

    fun getWakeEngineMode(): String =
        prefs.getString(KEY_WAKE_ENGINE_MODE, ENGINE_SHERPA) ?: ENGINE_SHERPA

    /**
     * Copies a user-selected .ppn file into app-private internal storage so the foreground
     * service can read it reliably without persisted SAF URI permission edge cases.
     */
    fun importCustomWakeWordFile(uri: Uri): Result<File> = runCatching {
        val dir = File(appContext.filesDir, WAKEWORD_DIR).apply { mkdirs() }
        val target = File(dir, CUSTOM_PPN_FILENAME)
        val input = appContext.contentResolver.openInputStream(uri)
            ?: error("Could not read selected wake word file.")
        input.use { src ->
            target.outputStream().use { dst ->
                src.copyTo(dst)
            }
        }
        require(target.length() > 0L) { "Selected .ppn file is empty." }
        target
    }

    fun getImportedCustomWakeWordFile(): File? {
        val file = File(File(appContext.filesDir, WAKEWORD_DIR), CUSTOM_PPN_FILENAME)
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun clearImportedCustomWakeWordFile() {
        getImportedCustomWakeWordFile()?.delete()
    }

    private fun saveEncrypted(prefKey: String, plaintext: String) {
        if (plaintext.isEmpty()) {
            prefs.edit().remove(prefKey).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
        }
        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        prefs.edit().putString(prefKey, encoded).apply()
    }

    private fun readEncrypted(prefKey: String): String {
        val encoded = prefs.getString(prefKey, null) ?: return ""
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return ""
            val ivSize = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivSize) return ""
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val encrypted = combined.copyOfRange(1 + ivSize, combined.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            // Gracefully recover if KeyStore key was invalidated after OS reset.
            prefs.edit().remove(prefKey).apply()
            ""
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "friday_aes_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "friday_secure_prefs"

        private const val KEY_PICOVOICE_ACCESS = "enc_picovoice_access"
        private const val KEY_AI_API = "enc_ai_api"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_AI_MODEL = "ai_model"
        private const val KEY_AI_BASE_URL = "ai_base_url"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_WAKE_SENSITIVITY = "wake_sensitivity"
        private const val KEY_BUILTIN_FALLBACK = "builtin_fallback"
        private const val KEY_USE_BUILTIN_FALLBACK = "use_builtin_fallback"
        private const val KEY_WAKE_ENGINE_MODE = "wake_engine_mode"

        private const val WAKEWORD_DIR = "wakeword"
        const val CUSTOM_PPN_FILENAME = "hey_friday.ppn"
        const val ASSET_PPN_PATH = "hey_friday.ppn"
        const val DEFAULT_FALLBACK_KEYWORD = "JARVIS"
        const val DEFAULT_AI_PROVIDER = "GEMINI"
        const val ENGINE_SHERPA = "SHERPA"
        const val ENGINE_PORCUPINE = "PORCUPINE"
    }
}
