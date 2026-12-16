package com.friday.assistant.core.router

import android.content.Context
import com.friday.assistant.accessibility.FridayAccessibilityService
import com.friday.assistant.actions.AppLauncher
import com.friday.assistant.actions.CallAndMessagingActions
import com.friday.assistant.actions.ContactLookupResult
import com.friday.assistant.actions.ContactsLookup
import com.friday.assistant.actions.DeviceActions
import com.friday.assistant.ai.AiChatClient
import com.friday.assistant.ai.AiReplyResult
import com.friday.assistant.core.security.EncryptedKeyStore
import com.friday.assistant.core.state.FridayStateHolder
import com.friday.assistant.core.state.PendingConfirmation

data class CommandResult(
    val replyText: String,
    val badge: String,
    val pendingConfirmation: PendingConfirmation? = null,
    val needsContactsPermission: Boolean = false
)

/**
 * Routes spoken/typed English commands to device actions, safety-gated confirmations,
 * Accessibility Service controls, or the encrypted AI chat client.
 */
class CommandRouter(
    private val context: Context,
    private val deviceActions: DeviceActions,
    private val keyStore: EncryptedKeyStore
) {
    private val aiClient = AiChatClient(keyStore)
    private val chatHistory = ArrayDeque<Pair<String, String>>()

    suspend fun handleCommand(rawInput: String): CommandResult {
        val text = rawInput.trim()
        val lower = text.lowercase()

        // 1. Handle active confirmation card first
        val pending = FridayStateHolder.state.value.pendingConfirmation
        if (pending != null) {
            when {
                isAffirmative(lower) -> {
                    FridayStateHolder.setPendingConfirmation(null)
                    val outcome = CallAndMessagingActions.executeConfirmed(context, pending)
                    return CommandResult(outcome.spokenReply, pending.badge)
                }
                isNegative(lower) -> {
                    FridayStateHolder.setPendingConfirmation(null)
                    return CommandResult("Cancelled ${pending.badge.lowercase()}.", "Cancelled")
                }
            }
        }

        // 2. Hard safety guard against autonomous destructive or financial commands
        if (containsBlockedDeleteOrPayIntent(lower)) {
            return CommandResult(
                replyText = "For your safety, Friday never deletes files/messages or makes payments automatically. Please confirm and complete that directly in the app.",
                badge = "Safety Guard"
            )
        }

        // 3. Accessibility Service commands (act in other apps ONLY on explicit command)
        parseAccessibilityCommand(text, lower)?.let { return it }

        // 4. Flashlight
        if (lower.contains("flashlight") || lower.contains("torch")) {
            val target = when {
                lower.contains("turn on") || lower.contains("enable") || lower.endsWith(" on") -> true
                lower.contains("turn off") || lower.contains("disable") || lower.endsWith(" off") -> false
                else -> null
            }
            val outcome = deviceActions.setFlashlight(target)
            return CommandResult(outcome.spokenReply, "Flashlight")
        }

        // 5. Timers
        parseTimerSeconds(lower)?.let { seconds ->
            val outcome = deviceActions.setTimer(seconds)
            return CommandResult(outcome.spokenReply, "Timer")
        }

        // 6. Alarms
        parseAlarmTime(lower)?.let { (hour, minute) ->
            val outcome = deviceActions.setAlarm(hour, minute)
            return CommandResult(outcome.spokenReply, "Alarm")
        }

        // 7. Draft WhatsApp (must confirm before opening/sending)
        parseWhatsAppDraft(text)?.let { (recipientQuery, body) ->
            return buildMessageConfirmation(recipientQuery, body, isWhatsApp = true)
        }

        // 8. Draft SMS (must confirm before sending)
        parseSmsDraft(text)?.let { (recipientQuery, body) ->
            return buildMessageConfirmation(recipientQuery, body, isWhatsApp = false)
        }

        // 9. Call Contact (must confirm before calling)
        parseCallTarget(text)?.let { contactQuery ->
            return buildCallConfirmation(contactQuery)
        }

        // 10. Open installed app by name
        parseOpenAppTarget(text)?.let { appName ->
            val result = AppLauncher.openAppByName(context, appName)
            return CommandResult(result.message, "App Launcher")
        }

        // 11. AI Chat fallback (Feature 7)
        return when (val aiResult = aiClient.ask(text, chatHistory.toList())) {
            is AiReplyResult.Success -> {
                addHistory("user", text)
                addHistory("assistant", aiResult.replyText)
                CommandResult(aiResult.replyText, "Friday AI")
            }
            is AiReplyResult.Failure -> {
                CommandResult(aiResult.errorMessage, "AI Setup")
            }
        }
    }

    private fun parseAccessibilityCommand(raw: String, lower: String): CommandResult? {
        val isNavCommand = lower == "go back" || lower == "back" ||
            lower == "go home" || lower == "home screen" ||
            lower.startsWith("scroll ") ||
            lower.startsWith("tap ") || lower.startsWith("click ") || lower.startsWith("press ") ||
            lower.startsWith("type ")

        if (!isNavCommand) return null

        val service = FridayAccessibilityService.instance
            ?: return CommandResult(
                replyText = "Friday Accessibility Service is off. Enable it in Settings to control other apps.",
                badge = "Accessibility"
            )

        val outcome = when {
            lower == "go back" || lower == "back" -> service.goBack()
            lower == "go home" || lower == "home screen" -> service.goHome()
            lower.startsWith("scroll down") -> service.scroll(down = true)
            lower.startsWith("scroll up") -> service.scroll(down = false)
            lower.startsWith("tap ") -> service.tapByText(raw.substring(4))
            lower.startsWith("click ") -> service.tapByText(raw.substring(6))
            lower.startsWith("press ") -> service.tapByText(raw.substring(6))
            lower.startsWith("type ") -> service.typeText(raw.substring(5))
            else -> return null
        }
        return CommandResult(outcome.spokenReply, "App Control")
    }

    private fun buildCallConfirmation(query: String): CommandResult {
        return when (val lookup = ContactsLookup.findByNameOrNumber(context, query)) {
            ContactLookupResult.MissingPermission -> CommandResult(
                replyText = "Contacts permission is needed to find \"$query\". Tap Grant Contacts or speak the phone number.",
                badge = "Permission",
                needsContactsPermission = true
            )
            ContactLookupResult.NotFound -> CommandResult(
                replyText = "I couldn't find \"$query\" in your contacts.",
                badge = "Contacts"
            )
            is ContactLookupResult.Found -> {
                val pending = PendingConfirmation.CallContact(
                    contactName = lookup.match.displayName,
                    phoneNumber = lookup.match.phoneNumber
                )
                val altHint = if (lookup.alternateNames.isNotEmpty()) {
                    " (Other matches: ${lookup.alternateNames.joinToString(", ")})"
                } else {
                    ""
                }
                CommandResult(
                    replyText = "Ready to call ${lookup.match.displayName} at ${lookup.match.phoneNumber}$altHint. Should I call?",
                    badge = "Confirm Call",
                    pendingConfirmation = pending
                )
            }
        }
    }

    private fun buildMessageConfirmation(
        recipientQuery: String,
        body: String,
        isWhatsApp: Boolean
    ): CommandResult {
        val cleanBody = body.trim().ifBlank {
            return CommandResult(
                replyText = "What message would you like to send to $recipientQuery?",
                badge = if (isWhatsApp) "WhatsApp" else "SMS"
            )
        }
        return when (val lookup = ContactsLookup.findByNameOrNumber(context, recipientQuery)) {
            ContactLookupResult.MissingPermission -> CommandResult(
                replyText = "Contacts permission is needed to find \"$recipientQuery\". Tap Grant Contacts or use a phone number.",
                badge = "Permission",
                needsContactsPermission = true
            )
            ContactLookupResult.NotFound -> CommandResult(
                replyText = "I couldn't find \"$recipientQuery\" in your contacts.",
                badge = "Contacts"
            )
            is ContactLookupResult.Found -> {
                val pending = if (isWhatsApp) {
                    PendingConfirmation.SendWhatsApp(
                        recipientName = lookup.match.displayName,
                        phoneNumber = lookup.match.phoneNumber,
                        messageBody = cleanBody
                    )
                } else {
                    PendingConfirmation.SendSms(
                        recipientName = lookup.match.displayName,
                        phoneNumber = lookup.match.phoneNumber,
                        messageBody = cleanBody
                    )
                }
                val channel = if (isWhatsApp) "WhatsApp" else "SMS"
                CommandResult(
                    replyText = "Drafted $channel to ${lookup.match.displayName}: \"$cleanBody\". Confirm to proceed?",
                    badge = pending.badge,
                    pendingConfirmation = pending
                )
            }
        }
    }

    private fun parseOpenAppTarget(raw: String): String? {
        val regex = Regex("^(?:open|launch|start)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?$", RegexOption.IGNORE_CASE)
        return regex.find(raw)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun parseCallTarget(raw: String): String? {
        val regex = Regex("^(?:call|phone|dial|ring)\\s+(.+)$", RegexOption.IGNORE_CASE)
        return regex.find(raw)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun parseWhatsAppDraft(raw: String): Pair<String, String>? {
        val patterns = listOf(
            Regex("^(?:send\\s+(?:a\\s+)?)?whatsapp\\s+(?:message\\s+)?(?:to\\s+)?([^:,]+?)(?:\\s+(?:saying|that|:|message)\\s+|\\s+)(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(?:message|text)\\s+([^:,]+?)\\s+on\\s+whatsapp\\s+(?:saying\\s+)?(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in patterns) {
            val match = pattern.find(raw) ?: continue
            val name = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            if (name.isNotEmpty() && body.isNotEmpty()) return name to body
        }
        return null
    }

    private fun parseSmsDraft(raw: String): Pair<String, String>? {
        val patterns = listOf(
            Regex("^(?:send\\s+(?:an\\s+)?(?:sms|text)(?:\\s+message)?\\s+to)\\s+([^:,]+?)(?:\\s+(?:saying|that|:)\\s+|\\s+)(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(?:text|sms)\\s+([^:,]+?)(?:\\s+(?:saying|that|:)\\s+|\\s+)(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in patterns) {
            val match = pattern.find(raw) ?: continue
            val name = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            if (name.isNotEmpty() && body.isNotEmpty()) return name to body
        }
        return null
    }

    private fun parseTimerSeconds(lower: String): Int? {
        if (!lower.contains("timer")) return null
        val regex = Regex("(\\d+)\\s*(hour|hours|hr|hrs|minute|minutes|min|mins|second|seconds|sec|secs)")
        var totalSeconds = 0
        regex.findAll(lower).forEach { match ->
            val value = match.groupValues[1].toIntOrNull() ?: return@forEach
            val unit = match.groupValues[2]
            totalSeconds += when {
                unit.startsWith("h") -> value * 3600
                unit.startsWith("m") -> value * 60
                else -> value
            }
        }
        return totalSeconds.takeIf { it > 0 }
    }

    private fun parseAlarmTime(lower: String): Pair<Int, Int>? {
        if (!lower.contains("alarm") && !lower.contains("wake me")) return null
        val regex = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?")
        val match = regex.find(lower) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val meridiem = match.groupValues[3].replace(".", "").lowercase()

        if (minute !in 0..59) return null
        if (meridiem == "pm" && hour in 1..11) {
            hour += 12
        } else if (meridiem == "am" && hour == 12) {
            hour = 0
        }
        if (hour !in 0..23) return null
        return hour to minute
    }

    private fun containsBlockedDeleteOrPayIntent(lower: String): Boolean {
        val blockedPrefixes = listOf(
            "delete ", "erase ", "wipe ", "remove all ",
            "pay ", "send money", "transfer money", "buy ", "purchase ", "checkout"
        )
        return blockedPrefixes.any { lower.startsWith(it) || lower.contains(" $it") }
    }

    private fun isAffirmative(lower: String): Boolean =
        lower in setOf("yes", "yeah", "yep", "confirm", "send", "send it", "call", "do it", "go ahead", "ok", "okay")

    private fun isNegative(lower: String): Boolean =
        lower in setOf("no", "nope", "cancel", "stop", "don't", "never mind", "nevermind")

    private fun addHistory(role: String, content: String) {
        chatHistory.addLast(role to content)
        while (chatHistory.size > 8) {
            chatHistory.removeFirst()
        }
    }
}
