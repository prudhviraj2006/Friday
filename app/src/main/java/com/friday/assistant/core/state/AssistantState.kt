package com.friday.assistant.core.state

enum class OrbState(val title: String, val subtitle: String) {
    IDLE("Ready", "Say \"Hey Friday\" or tap mic"),
    LISTENING("Listening...", "Speak your command clearly"),
    THINKING("Thinking...", "Understanding intent & checking safety"),
    SPEAKING("Speaking", "Tap orb to interrupt reply")
}

sealed interface WakeServiceStatus {
    data object Stopped : WakeServiceStatus
    data object Starting : WakeServiceStatus
    data class Listening(val wakePhraseLabel: String) : WakeServiceStatus
    data object PausedNoMicPermission : WakeServiceStatus
    data class NeedsSetup(val reason: String) : WakeServiceStatus
    data class Error(val message: String) : WakeServiceStatus
}

enum class MessageSender {
    USER,
    FRIDAY,
    SYSTEM
}

sealed interface PendingConfirmation {
    val badge: String
    val summary: String
    val confirmLabel: String

    data class CallContact(
        val contactName: String,
        val phoneNumber: String
    ) : PendingConfirmation {
        override val badge: String = "Call"
        override val summary: String = "Call $contactName ($phoneNumber)?"
        override val confirmLabel: String = "Confirm & Call"
    }

    data class SendSms(
        val recipientName: String,
        val phoneNumber: String,
        val messageBody: String
    ) : PendingConfirmation {
        override val badge: String = "SMS Draft"
        override val summary: String = "Send SMS to $recipientName ($phoneNumber): \"$messageBody\""
        override val confirmLabel: String = "Confirm & Send"
    }

    data class SendWhatsApp(
        val recipientName: String,
        val phoneNumber: String,
        val messageBody: String
    ) : PendingConfirmation {
        override val badge: String = "WhatsApp Draft"
        override val summary: String = "Draft WhatsApp to $recipientName: \"$messageBody\""
        override val confirmLabel: String = "Confirm & Open"
    }
}

data class ConversationCard(
    val id: Long,
    val sender: MessageSender,
    val text: String,
    val badge: String? = null
)

data class FridayUiState(
    val orbState: OrbState = OrbState.IDLE,
    val wakeStatus: WakeServiceStatus = WakeServiceStatus.Stopped,
    val wakeDetectionCount: Int = 0,
    val hasMicPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val hasContactsPermission: Boolean = false,
    val hasCallPermission: Boolean = false,
    val hasSmsPermission: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isBatteryOptimizationIgnored: Boolean = false,
    val isFlashlightOn: Boolean = false,
    val wakeEngineMode: String = "SHERPA",
    val hasPicovoiceKey: Boolean = false,
    val hasHeyFridayModel: Boolean = false,
    val useBuiltInFallback: Boolean = false,
    val builtInFallbackKeyword: String = "JARVIS",
    val wakeSensitivity: Float = 0.65f,
    val hasAiApiKey: Boolean = false,
    val aiProvider: String = "GEMINI",
    val aiModel: String = "",
    val aiBaseUrl: String = "",
    val isScreenInteractive: Boolean = true,
    val partialTranscript: String = "",
    val pendingConfirmation: PendingConfirmation? = null,
    val messages: List<ConversationCard> = listOf(
        ConversationCard(
            id = 1L,
            sender = MessageSender.FRIDAY,
            text = "Hello! Say \"Hey Friday\" or tap the mic to get started.",
            badge = "Ready"
        )
    )
)
