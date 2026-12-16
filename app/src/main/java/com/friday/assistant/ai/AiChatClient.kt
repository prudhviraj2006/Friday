package com.friday.assistant.ai

import com.friday.assistant.core.security.EncryptedKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

enum class AiProvider(val id: String, val displayName: String, val defaultModel: String) {
    GEMINI("GEMINI", "Google Gemini", "gemini-2.5-flash"),
    OPENAI("OPENAI", "OpenAI / Compatible", "gpt-4o-mini"),
    ANTHROPIC("ANTHROPIC", "Anthropic Claude", "claude-3-5-haiku-latest");

    companion object {
        fun fromId(id: String): AiProvider =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GEMINI
    }
}

sealed interface AiReplyResult {
    data class Success(val replyText: String) : AiReplyResult
    data class Failure(val errorMessage: String) : AiReplyResult
}

/**
 * Sends conversational prompts using the user's encrypted API key stored via Android Keystore.
 */
class AiChatClient(private val keyStore: EncryptedKeyStore) {

    suspend fun ask(
        userPrompt: String,
        recentHistory: List<Pair<String, String>> = emptyList()
    ): AiReplyResult = withContext(Dispatchers.IO) {
        val apiKey = keyStore.getAiApiKey()
        if (apiKey.isBlank()) {
            return@withContext AiReplyResult.Failure(
                "No AI API key configured. Open Settings and add your API key to chat with Friday."
            )
        }

        val provider = AiProvider.fromId(keyStore.getAiProvider())
        val model = keyStore.getAiModel().ifBlank { provider.defaultModel }
        val customBaseUrl = keyStore.getAiBaseUrl().trim().trimEnd('/')

        val systemInstruction =
            "You are Friday, a helpful personal Android voice assistant. " +
                "Keep answers clear, accurate, and concise (2-4 sentences unless more detail is requested) " +
                "so they sound natural when spoken aloud."

        try {
            when (provider) {
                AiProvider.GEMINI -> callGemini(apiKey, model, customBaseUrl, systemInstruction, recentHistory, userPrompt)
                AiProvider.OPENAI -> callOpenAi(apiKey, model, customBaseUrl, systemInstruction, recentHistory, userPrompt)
                AiProvider.ANTHROPIC -> callAnthropic(apiKey, model, customBaseUrl, systemInstruction, recentHistory, userPrompt)
            }
        } catch (e: Exception) {
            AiReplyResult.Failure("AI request failed: ${e.message ?: "check your network connection"}")
        }
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        baseUrl: String,
        systemPrompt: String,
        history: List<Pair<String, String>>,
        prompt: String
    ): AiReplyResult {
        val rootUrl = baseUrl.ifBlank { "https://generativelanguage.googleapis.com" }
        val endpoint = "$rootUrl/v1beta/models/$model:generateContent"

        val contents = JSONArray()
        history.takeLast(6).forEach { (role, text) ->
            val geminiRole = if (role == "assistant") "model" else "user"
            contents.put(
                JSONObject().apply {
                    put("role", geminiRole)
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }
            )
        }
        contents.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }
        )

        val body = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            put("contents", contents)
        }

        val response = postJson(
            urlString = endpoint,
            headers = mapOf("x-goog-api-key" to apiKey),
            body = body.toString()
        )
        return response.fold(
            onSuccess = { jsonText ->
                val root = JSONObject(jsonText)
                val text = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    AiReplyResult.Success(text)
                } else {
                    AiReplyResult.Failure("AI returned an empty response.")
                }
            },
            onFailure = { AiReplyResult.Failure(it.message ?: "Gemini request failed.") }
        )
    }

    private fun callOpenAi(
        apiKey: String,
        model: String,
        baseUrl: String,
        systemPrompt: String,
        history: List<Pair<String, String>>,
        prompt: String
    ): AiReplyResult {
        val rootUrl = baseUrl.ifBlank { "https://api.openai.com" }
        val endpoint = if (rootUrl.endsWith("/v1")) "$rootUrl/chat/completions" else "$rootUrl/v1/chat/completions"

        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            history.takeLast(6).forEach { (role, text) ->
                put(JSONObject().put("role", role).put("content", text))
            }
            put(JSONObject().put("role", "user").put("content", prompt))
        }

        val body = JSONObject().apply {
            put("model", model)
            put("messages", messages)
        }

        val response = postJson(
            urlString = endpoint,
            headers = mapOf("Authorization" to "Bearer $apiKey"),
            body = body.toString()
        )
        return response.fold(
            onSuccess = { jsonText ->
                val root = JSONObject(jsonText)
                val text = root.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    AiReplyResult.Success(text)
                } else {
                    AiReplyResult.Failure("AI returned an empty response.")
                }
            },
            onFailure = { AiReplyResult.Failure(it.message ?: "OpenAI request failed.") }
        )
    }

    private fun callAnthropic(
        apiKey: String,
        model: String,
        baseUrl: String,
        systemPrompt: String,
        history: List<Pair<String, String>>,
        prompt: String
    ): AiReplyResult {
        val rootUrl = baseUrl.ifBlank { "https://api.anthropic.com" }
        val endpoint = "$rootUrl/v1/messages"

        val messages = JSONArray().apply {
            history.takeLast(6).forEach { (role, text) ->
                put(JSONObject().put("role", role).put("content", text))
            }
            put(JSONObject().put("role", "user").put("content", prompt))
        }

        val body = JSONObject().apply {
            put("model", model)
            put("max_tokens", 512)
            put("system", systemPrompt)
            put("messages", messages)
        }

        val response = postJson(
            urlString = endpoint,
            headers = mapOf(
                "x-api-key" to apiKey,
                "anthropic-version" to "2023-06-01"
            ),
            body = body.toString()
        )
        return response.fold(
            onSuccess = { jsonText ->
                val root = JSONObject(jsonText)
                val text = root.optJSONArray("content")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    AiReplyResult.Success(text)
                } else {
                    AiReplyResult.Failure("AI returned an empty response.")
                }
            },
            onFailure = { AiReplyResult.Failure(it.message ?: "Anthropic request failed.") }
        )
    }

    private fun postJson(
        urlString: String,
        headers: Map<String, String>,
        body: String
    ): Result<String> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val payload = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()

            if (code in 200..299) {
                Result.success(payload)
            } else {
                val friendly = when (code) {
                    401, 403 -> "Invalid or unauthorized API key (HTTP $code). Check Settings."
                    429 -> "AI provider rate limit exceeded (HTTP 429). Try again shortly."
                    else -> extractErrorDetail(payload) ?: "AI provider returned HTTP $code."
                }
                Result.failure(IllegalStateException(friendly))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun extractErrorDetail(payload: String): String? {
        if (payload.isBlank()) return null
        return try {
            val obj = JSONObject(payload)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}
