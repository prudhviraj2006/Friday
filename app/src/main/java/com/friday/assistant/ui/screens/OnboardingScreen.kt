package com.friday.assistant.ui.screens

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.friday.assistant.R
import com.friday.assistant.ui.components.FrostedGlassCard
import com.friday.assistant.ui.theme.FridayBlack
import com.friday.assistant.ui.theme.FridayBlue
import com.friday.assistant.ui.theme.FridayCyan
import com.friday.assistant.ui.theme.FridaySuccess
import com.friday.assistant.ui.theme.FridayTextPrimary
import com.friday.assistant.ui.theme.FridayTextSecondary
import com.friday.assistant.ui.theme.FridayViolet

@Composable
fun OnboardingScreen(
    hasMicPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasContactsPermission: Boolean,
    isAccessibilityEnabled: Boolean,
    micDeniedBefore: Boolean,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestContacts: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onContinue: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FridayBlack)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(320.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            FridayBlue.copy(alpha = 0.22f),
                            FridayViolet.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.friday_logo),
                    contentDescription = "Friday Logo",
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Text(
                    text = "Welcome to Friday",
                    style = MaterialTheme.typography.headlineSmall,
                    color = FridayTextPrimary
                )
            }
            Text(
                text = "Your personal voice assistant. Review why each permission is requested—you can grant only what you want.",
                style = MaterialTheme.typography.bodyMedium,
                color = FridayTextSecondary
            )

            PermissionExplainerCard(
                icon = Icons.Rounded.Mic,
                title = "Microphone Access",
                description = "Required for \"Hey Friday\" wake word and voice commands.",
                granted = hasMicPermission,
                buttonLabel = if (micDeniedBefore) "Retry Mic Permission" else "Allow Microphone",
                onAction = onRequestMic
            )

            if (micDeniedBefore && !hasMicPermission) {
                TextButton(onClick = onOpenAppSettings) {
                    Text(
                        text = "Permission blocked? Open Android App Settings",
                        color = FridayCyan
                    )
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionExplainerCard(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Foreground Notification",
                    description = "Displays the visible notification with a Stop button while wake word is listening.",
                    granted = hasNotificationPermission,
                    buttonLabel = "Allow Notifications",
                    onAction = onRequestNotifications
                )
            }

            PermissionExplainerCard(
                icon = Icons.Rounded.Contacts,
                title = "Contacts (Optional)",
                description = "Used to look up names when you ask Friday to call or draft SMS / WhatsApp. Always asks before dialing or sending.",
                granted = hasContactsPermission,
                buttonLabel = "Allow Contacts",
                onAction = onRequestContacts
            )

            PermissionExplainerCard(
                icon = Icons.Rounded.AccessibilityNew,
                title = "Accessibility Control (Optional)",
                description = "Lets Friday tap, scroll, type, go back, or go home in other apps strictly when you give a command.",
                granted = isAccessibilityEnabled,
                buttonLabel = "Open Accessibility Settings",
                onAction = onOpenAccessibilitySettings
            )

            FrostedGlassCard(highlighted = false) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = FridayCyan
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Safety & Privacy Commitments",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "• API & wake-word keys are encrypted with Android Keystore.\n" +
                                "• Calls, messages, deletions, and payments always require confirmation.\n" +
                                "• Friday never stores your PIN or bypasses your lock screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FridayTextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = onContinue,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = FridayBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = if (hasMicPermission) "Enter Friday" else "Continue (Setup Later)",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }

            if (!hasMicPermission) {
                OutlinedButton(
                    onClick = onRequestMic,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text("Grant Microphone First", color = FridayTextPrimary)
                }
            }
        }
    }
}

@Composable
private fun PermissionExplainerCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    onAction: () -> Unit
) {
    FrostedGlassCard(highlighted = !granted) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (granted) FridaySuccess else FridayCyan
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (granted) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Granted",
                        tint = FridaySuccess
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = FridayTextSecondary
            )
            if (!granted) {
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = FridayBlue),
                    modifier = Modifier.height(46.dp)
                ) {
                    Text(buttonLabel, color = Color.White)
                }
            }
        }
    }
}
