package com.friday.assistant.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.assistant.core.haptics.FridayHaptics
import com.friday.assistant.core.state.ConversationCard
import com.friday.assistant.core.state.FridayUiState
import com.friday.assistant.core.state.MessageSender
import com.friday.assistant.core.state.OrbState
import com.friday.assistant.core.state.PendingConfirmation
import com.friday.assistant.core.state.WakeServiceStatus
import com.friday.assistant.ui.components.FridayOrb
import com.friday.assistant.ui.components.FrostedGlassCard
import com.friday.assistant.ui.theme.FridayBlack
import com.friday.assistant.ui.theme.FridayBlue
import com.friday.assistant.ui.theme.FridayCyan
import com.friday.assistant.ui.theme.FridayError
import com.friday.assistant.ui.theme.FridayGlassBorder
import com.friday.assistant.ui.theme.FridayGlassFill
import com.friday.assistant.ui.theme.FridayLavender
import com.friday.assistant.ui.theme.FridaySuccess
import com.friday.assistant.ui.theme.FridayTextPrimary
import com.friday.assistant.ui.theme.FridayTextSecondary
import com.friday.assistant.ui.theme.FridayViolet
import com.friday.assistant.ui.theme.FridayWarning

@Composable
fun HomeScreen(
    uiState: FridayUiState,
    animationsActive: Boolean,
    onToggleWakeService: () -> Unit,
    onMicClick: () -> Unit,
    onOrbClick: () -> Unit,
    onSubmitText: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var showTypeBar by remember { mutableStateOf(false) }
    var typedInput by remember { mutableStateOf("") }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FridayBlack)
    ) {
        // Subtle top ambient gradient glow
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(340.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            FridayBlue.copy(alpha = 0.18f),
                            FridayViolet.copy(alpha = 0.11f),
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
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: Wake Word Foreground Service status pill + Settings button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WakeStatusPill(
                    status = uiState.wakeStatus,
                    onClick = {
                        FridayHaptics.tick(context)
                        if (uiState.wakeStatus is WakeServiceStatus.NeedsSetup) {
                            onOpenSettings()
                        } else {
                            onToggleWakeService()
                        }
                    },
                    modifier = Modifier.weight(1f, fill = false)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uiState.isFlashlightOn) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(FridayBlue.copy(alpha = 0.25f))
                                .border(1.dp, FridayCyan, CircleShape)
                                .clickable(role = Role.Button) {
                                    FridayHaptics.tick(context)
                                    onSubmitText("turn off flashlight")
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FlashlightOn,
                                contentDescription = "Turn off flashlight",
                                tint = FridayCyan
                            )
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(FridayGlassFill)
                            .border(1.dp, FridayGlassBorder, CircleShape)
                            .clickable(role = Role.Button) {
                                FridayHaptics.tick(context)
                                onOpenSettings()
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Open Settings",
                            tint = FridayTextPrimary
                        )
                    }
                }
            }

            // Centerpiece Glowing Orb + State Label
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                FridayOrb(
                    orbState = uiState.orbState,
                    animationsActive = animationsActive,
                    onClick = {
                        FridayHaptics.tick(context)
                        onOrbClick()
                    }
                )
                AnimatedContent(
                    targetState = uiState.orbState,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "orb_label"
                ) { state ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = FridayTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val subtitle = if (state == OrbState.LISTENING && uiState.partialTranscript.isNotBlank()) {
                            "\"${uiState.partialTranscript}\""
                        } else {
                            state.subtitle
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state == OrbState.LISTENING && uiState.partialTranscript.isNotBlank()) {
                                FridayCyan
                            } else {
                                FridayTextSecondary
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Graceful Permission / Setup Banner
            SetupOrPermissionBanner(
                uiState = uiState,
                onRequestMic = onRequestMicPermission,
                onRequestNotifications = onRequestNotificationPermission,
                onRequestContacts = onRequestContactsPermission,
                onOpenSettings = onOpenSettings,
                onOpenAppSettings = onOpenAppSettings
            )

            // Frosted Glass Conversation Cards
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = true)
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(uiState.messages, key = { it.id }) { card ->
                    ConversationCardItem(card = card)
                }
            }

            // Mandatory Safety Confirmation Card (Call / SMS / WhatsApp)
            AnimatedVisibility(visible = uiState.pendingConfirmation != null) {
                uiState.pendingConfirmation?.let { pending ->
                    PendingConfirmationCard(
                        pending = pending,
                        onConfirm = onConfirmPending,
                        onCancel = onCancelPending
                    )
                }
            }

            // Optional Keyboard Command Bar
            AnimatedVisibility(visible = showTypeBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = typedInput,
                        onValueChange = { typedInput = it },
                        placeholder = { Text("Type a command or question…") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (typedInput.isNotBlank()) {
                                    onSubmitText(typedInput)
                                    typedInput = ""
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FridayBlue,
                            unfocusedBorderColor = FridayGlassBorder,
                            focusedTextColor = FridayTextPrimary,
                            unfocusedTextColor = FridayTextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (typedInput.isNotBlank()) {
                                FridayHaptics.tick(context)
                                onSubmitText(typedInput)
                                typedInput = ""
                            }
                        },
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(FridayBlue)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send command",
                            tint = Color.White
                        )
                    }
                }
            }

            // Bottom Quick Hint Chips + Backup 72dp Mic Dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickHintChip("Open YouTube") { onSubmitText("Open YouTube") }
                    QuickHintChip("Timer 5 min") { onSubmitText("Set a timer for 5 minutes") }
                    QuickHintChip("Flashlight") { onSubmitText("Toggle flashlight") }
                    QuickHintChip("Scroll down") { onSubmitText("Scroll down") }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (showTypeBar) FridayBlue.copy(alpha = 0.28f) else FridayGlassFill)
                            .border(1.dp, FridayGlassBorder, RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button) {
                                FridayHaptics.tick(context)
                                showTypeBar = !showTypeBar
                            }
                            .padding(horizontal = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = null,
                                tint = FridayTextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Type",
                                style = MaterialTheme.typography.labelMedium,
                                color = FridayTextPrimary
                            )
                        }
                    }

                    val isListening = uiState.orbState == OrbState.LISTENING
                    val isSpeaking = uiState.orbState == OrbState.SPEAKING
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = if (isListening || isSpeaking) {
                                        listOf(FridayViolet, FridayError)
                                    } else {
                                        listOf(FridayCyan, FridayBlue, FridayViolet)
                                    }
                                )
                            )
                            .clickable(role = Role.Button) {
                                FridayHaptics.tick(context)
                                onMicClick()
                            }
                    ) {
                        Icon(
                            imageVector = when {
                                !uiState.hasMicPermission -> Icons.Rounded.MicOff
                                isListening || isSpeaking -> Icons.Rounded.Stop
                                else -> Icons.Rounded.Mic
                            },
                            contentDescription = when {
                                isListening -> "Stop listening"
                                isSpeaking -> "Stop speaking"
                                else -> "Tap to speak"
                            },
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(FridayGlassFill)
                            .border(1.dp, FridayGlassBorder, RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button) {
                                FridayHaptics.tick(context)
                                onToggleWakeService()
                            }
                            .padding(horizontal = 14.dp)
                    ) {
                        val isRunning = uiState.wakeStatus is WakeServiceStatus.Listening ||
                            uiState.wakeStatus is WakeServiceStatus.Starting
                        Text(
                            text = if (isRunning) "Stop Wake" else "Start Wake",
                            style = MaterialTheme.typography.labelMedium,
                            color = FridayTextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingConfirmationCard(
    pending: PendingConfirmation,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    FrostedGlassCard(
        highlighted = true,
        contentPadding = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Confirm Action",
                    style = MaterialTheme.typography.labelMedium,
                    color = FridayLavender
                )
                Text(
                    text = pending.badge,
                    fontSize = 11.sp,
                    color = FridayCyan,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(FridayBlue.copy(alpha = 0.25f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Text(
                text = pending.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = FridayTextPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(containerColor = FridayBlue),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Text(pending.confirmLabel, color = Color.White)
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.height(46.dp)
                ) {
                    Text("Cancel", color = FridayTextPrimary)
                }
            }
        }
    }
}

@Composable
private fun WakeStatusPill(
    status: WakeServiceStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (dotColor, title, subtitle) = when (status) {
        is WakeServiceStatus.Listening -> Triple(
            FridaySuccess,
            "\"${status.wakePhraseLabel}\"",
            "Listening in background"
        )
        WakeServiceStatus.Starting -> Triple(
            FridayCyan,
            "Wake Word",
            "Starting service…"
        )
        WakeServiceStatus.Stopped -> Triple(
            FridayTextSecondary,
            "Wake Word Paused",
            "Tap to start background listener"
        )
        WakeServiceStatus.PausedNoMicPermission -> Triple(
            FridayError,
            "Mic Required",
            "Tap to grant microphone access"
        )
        is WakeServiceStatus.NeedsSetup -> Triple(
            FridayWarning,
            "Wake Setup Needed",
            "Tap to configure key / .ppn"
        )
        is WakeServiceStatus.Error -> Triple(
            FridayError,
            "Wake Word Error",
            "Tap to retry"
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(FridayGlassFill)
            .border(1.dp, FridayGlassBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = FridayTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = FridayTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SetupOrPermissionBanner(
    uiState: FridayUiState,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestContacts: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val lastSystemCard = uiState.messages.lastOrNull()?.takeIf { it.badge == "Permission" }
    when {
        !uiState.hasMicPermission -> {
            FrostedGlassCard(highlighted = true, contentPadding = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Microphone permission is needed for \"Hey Friday\" and voice commands.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FridayTextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRequestMic,
                            colors = ButtonDefaults.buttonColors(containerColor = FridayBlue),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Text("Grant Mic", color = Color.White)
                        }
                        OutlinedButton(
                            onClick = onOpenAppSettings,
                            modifier = Modifier.height(44.dp)
                        ) {
                            Text("App Settings", color = FridayTextPrimary)
                        }
                    }
                }
            }
        }
        !uiState.hasNotificationPermission -> {
            FrostedGlassCard(highlighted = true, contentPadding = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Allow notifications so Friday can display the background Stop button.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FridayTextPrimary
                    )
                    Button(
                        onClick = onRequestNotifications,
                        colors = ButtonDefaults.buttonColors(containerColor = FridayBlue),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text("Allow Notifications", color = Color.White)
                    }
                }
            }
        }
        lastSystemCard != null && !uiState.hasContactsPermission -> {
            FrostedGlassCard(highlighted = true, contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Contacts needed to look up names.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FridayTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onRequestContacts,
                        colors = ButtonDefaults.buttonColors(containerColor = FridayBlue),
                        modifier = Modifier.height(42.dp)
                    ) {
                        Text("Grant", color = Color.White)
                    }
                }
            }
        }
        uiState.wakeStatus is WakeServiceStatus.NeedsSetup -> {
            FrostedGlassCard(highlighted = true, contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.wakeStatus.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = FridayTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onOpenSettings,
                        colors = ButtonDefaults.buttonColors(containerColor = FridayViolet),
                        modifier = Modifier.height(42.dp)
                    ) {
                        Text("Setup", color = Color.White)
                    }
                }
            }
        }
        uiState.wakeStatus is WakeServiceStatus.Error -> {
            FrostedGlassCard(highlighted = false, contentPadding = 12.dp) {
                Text(
                    text = uiState.wakeStatus.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = FridayError
                )
            }
        }
    }
}

@Composable
private fun ConversationCardItem(card: ConversationCard) {
    val isUser = card.sender == MessageSender.USER
    val horizontalPadding = if (isUser) PaddingValues(start = 28.dp) else PaddingValues(end = 12.dp)

    FrostedGlassCard(
        highlighted = !isUser,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontalPadding),
        contentPadding = 14.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (card.sender) {
                        MessageSender.USER -> "You"
                        MessageSender.FRIDAY -> "Friday"
                        MessageSender.SYSTEM -> "System"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isUser) FridayCyan else FridayLavender
                )
                if (!card.badge.isNullOrBlank()) {
                    Text(
                        text = card.badge,
                        fontSize = 11.sp,
                        color = FridayCyan,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(FridayBlue.copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = card.text,
                style = MaterialTheme.typography.bodyMedium,
                color = FridayTextPrimary
            )
        }
    }
}

@Composable
private fun QuickHintChip(label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(FridayGlassFill)
            .border(1.dp, FridayGlassBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = FridayTextSecondary
        )
    }
}
