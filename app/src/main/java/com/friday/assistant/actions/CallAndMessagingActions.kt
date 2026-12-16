package com.friday.assistant.actions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.friday.assistant.core.state.PendingConfirmation
import java.net.URLEncoder

/**
 * Executes confirmed calls, SMS drafts/sends, and WhatsApp drafts.
 * Every method here is invoked ONLY after explicit user confirmation.
 */
object CallAndMessagingActions {

    fun executeConfirmed(context: Context, action: PendingConfirmation): ActionOutcome {
        return when (action) {
            is PendingConfirmation.CallContact -> placeCall(context, action.contactName, action.phoneNumber)
            is PendingConfirmation.SendSms -> sendOrDraftSms(context, action.recipientName, action.phoneNumber, action.messageBody)
            is PendingConfirmation.SendWhatsApp -> openWhatsAppDraft(context, action.recipientName, action.phoneNumber, action.messageBody)
        }
    }

    private fun placeCall(context: Context, name: String, phoneNumber: String): ActionOutcome {
        val hasCallPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val action = if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(phoneNumber)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            if (hasCallPermission) {
                ActionOutcome(true, "Calling $name.")
            } else {
                ActionOutcome(true, "Opened the dialer for $name because call permission wasn't granted.")
            }
        } catch (e: Exception) {
            ActionOutcome(false, "Unable to place call: ${e.message ?: "no phone app available"}.")
        }
    }

    private fun sendOrDraftSms(
        context: Context,
        recipientName: String,
        phoneNumber: String,
        body: String
    ): ActionOutcome {
        val hasSmsPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

        if (hasSmsPermission) {
            return try {
                val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                if (smsManager != null) {
                    val parts = smsManager.divideMessage(body)
                    if (parts.size > 1) {
                        smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
                    } else {
                        smsManager.sendTextMessage(phoneNumber, null, body, null, null)
                    }
                    ActionOutcome(true, "SMS sent to $recipientName.")
                } else {
                    launchSmsComposer(context, recipientName, phoneNumber, body)
                }
            } catch (_: Exception) {
                launchSmsComposer(context, recipientName, phoneNumber, body)
            }
        }

        return launchSmsComposer(context, recipientName, phoneNumber, body)
    }

    private fun launchSmsComposer(
        context: Context,
        recipientName: String,
        phoneNumber: String,
        body: String
    ): ActionOutcome {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(phoneNumber)}")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            ActionOutcome(true, "Opened SMS draft to $recipientName.")
        } catch (e: Exception) {
            ActionOutcome(false, "No SMS app available: ${e.message ?: "cannot compose message"}.")
        }
    }

    private fun openWhatsAppDraft(
        context: Context,
        recipientName: String,
        phoneNumber: String,
        body: String
    ): ActionOutcome {
        val cleanedDigits = phoneNumber.filter { it.isDigit() }
        if (cleanedDigits.isEmpty()) {
            return ActionOutcome(false, "Cannot open WhatsApp: invalid phone number for $recipientName.")
        }

        val encodedText = URLEncoder.encode(body, "UTF-8")
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$cleanedDigits&text=$encodedText")
        val pm = context.packageManager

        val packageName = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        } ?: return ActionOutcome(false, "WhatsApp is not installed on this phone.")

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            ActionOutcome(true, "Opened WhatsApp draft for $recipientName.")
        } catch (e: Exception) {
            ActionOutcome(false, "Could not open WhatsApp: ${e.message ?: "unknown error"}.")
        }
    }
}
