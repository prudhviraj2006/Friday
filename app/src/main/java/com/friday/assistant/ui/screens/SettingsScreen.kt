package com.friday.assistant.ui.screens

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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.friday.assistant.ai.AiProvider
import com.friday.assistant.core.security.EncryptedKeyStore
import com.friday.assistant.core.state.FridayUiState
import com.friday.assistant.core.state.WakeServiceStatus
import com.friday.assistant.ui.components.FrostedGlassCard
import com.friday.assistant.ui.theme.FridayBlack
import com.friday.assistant.ui.theme.FridayBlue
import com.friday.assistant.ui.theme.FridayCyan
import com.friday.assistant.ui.theme.FridayGlassBorder
import com.friday.assistant.ui.theme.FridaySuccess
import com.friday.assistant.ui.theme.FridayTextPrimary
import com.friday.assistant.ui.theme.FridayTextSecondary
import com.friday.assistant.ui.theme.FridayViolet
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    uiState: FridayUiState,
    initialPicovoiceKey: String,
    initialAiApiKey: String,
    statusMessage: String?,
    onBack: () -> Unit,
    onToggleWakeService: () -> Unit,
    onSavePicovoiceKey: (String) -> Unit,
    onImportPpnFile: () -> Unit,
    onClearPpnFile: () -> Unit,
    onToggleBuiltInFallback: (Boolean) -> Unit,
    onSelectFallbackKeyword: (String) -> Unit,
    onSelectWakeEngineMode: (String) -> Unit,
    onSensitivityChanged: (Float) -> Unit,
    onSaveAiConfig: (providerId: String, model: String, baseUrl: String, apiKey: String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestContactsAndCallPermissions: () -> Unit,
    onReplayOnboarding: () -> Unit
) {
    var picovoiceKey by remember(initialPicovoiceKey) { mutableStateOf(initialPicovoiceKey) }
    var showPicovoiceKey by remember { mutableStateOf(false) }

    var selectedProvider by remember(uiState.aiProvider) { mutableStateOf(uiState.aiProvider) }
    var aiModel by remember(uiState.aiModel) { mutableStateOf(uiState.aiModel) }
    var aiBaseUrl by remember(uiState.aiBaseUrl) { mutableStateOf(uiState.aiBaseUrl) }
    var aiApiKey by remember(initialAiApiKey) { mutableStateOf(initialAiApiKey) }
    var showAiKey by remember { mutableStateOf(false) }

    var sensitivity by remember(uiState.wakeSensitivity) {
        mutableFloatStateOf(uiState.wakeSensitivity)
    }

    val isWakeRunning = uiState.wakeStatus is WakeServiceStatus.Listening ||
        uiState.wakeStatus is WakeServiceStatus.Starting

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FridayBlack)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(260.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            FridayViolet.copy(alpha = 0.16f),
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = FridayTextPrimary
                    )
                }
                Text(
                    text = "Friday Settings",
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                FrostedGlassCard(highlighted = true, contentPadding = 12.dp) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = FridayCyan
                    )
                }
            }

            // Wake Word Service Controls
            FrostedGlassCard(highlighted = isWakeRunning) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "\"Hey Friday\" Foreground Service",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = when (val s = uiState.wakeStatus) {
                                    is WakeServiceStatus.Listening -> "Active (${s.wakePhraseLabel})"
                                    WakeServiceStatus.Starting -> "Starting…"
                                    WakeServiceStatus.Stopped -> "Stopped"
                                    WakeServiceStatus.PausedNoMicPermission -> "Needs Mic permission"
                                    is WakeServiceStatus.NeedsSetup -> s.reason
                                    is WakeServiceStatus.Error -> s.message
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isWakeRunning) FridaySuccess else FridayTextSecondary
                            )
                        }
                        Switch(
                            checked = isWakeRunning,
                            onCheckedChange = { onToggleWakeService() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = FridayBlue
                            )
                        )
                    }

                    Text(
                        text = "Sensitivity: ${(sensitivity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = FridayTextPrimary
                    )
                    Slider(
                        value = sensitivity,
                        onValueChange = { sensitivity = it },
                        onValueChangeFinished = { onSensitivityChanged(sensitivity) },
                        valueRange = 0.2f..0.95f,
                        colors = SliderDefaults.colors(
                            thumbColor = FridayCyan,
                            activeTrackColor = FridayBlue
                        )
                    )
                }
            }

            // Wake Word Engine Selector (Built-in Offline Sherpa vs Picovoice Porcupine)
            FrostedGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Wake Word Engine",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val isSherpa = uiState.wakeEngineMode != EncryptedKeyStore.ENGINE_PORCUPINE
                        OutlinedButton(
                            onClick = { onSelectWakeEngineMode(EncryptedKeyStore.ENGINE_SHERPA) },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSherpa) FridayBlue.copy(alpha = 0.28f) else Color.Transparent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Text("Offline \"Hey Friday\"", color = FridayTextPrimary)
                        }
                        OutlinedButton(
                            onClick = { onSelectWakeEngineMode(EncryptedKeyStore.ENGINE_PORCUPINE) },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (!isSherpa) FridayBlue.copy(alpha = 0.28f) else Color.Transparent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Text("Porcupine (.ppn)", color = FridayTextPrimary)
                        }
                    }

                    if (uiState.wakeEngineMode != EncryptedKeyStore.ENGINE_PORCUPINE) {
                        Text(
                            text = "Uses bundled on-device Sherpa-ONNX keyword spotter for \"Hey Friday\". Works 100% offline with no API key required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FridaySuccess
                        )
                    } else {
                        Text(
                            text = "Encrypted with Android Keystore. Get a free AccessKey and train \"Hey Friday\" (.ppn) on console.picovoice.ai.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FridayTextSecondary
                        )

                        OutlinedTextField(
                        value = picovoiceKey,
                        onValueChange = { picovoiceKey = it },
                        label = { Text("Picovoice AccessKey") },
                        singleLine = true,
                        visualTransformation = if (showPicovoiceKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showPicovoiceKey = !showPicovoiceKey }) {
                                Icon(
                                    imageVector = if (showPicovoiceKey) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = "Toggle key visibility",
                                    tint = FridayTextSecondary
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FridayBlue,
                            unfocusedBorderColor = FridayGlassBorder,
                            focusedTextColor = FridayTextPrimary,
                            unfocusedTextColor = FridayTextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { onSavePicovoiceKey(picovoiceKey) },
                        colors = ButtonDefaults.buttonColors(containerColor = FridayBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text("Save Encrypted AccessKey", color = Color.White)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onImportPpnFile,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Text(
                                text = if (uiState.hasHeyFridayModel) "Replace .ppn" else "Import hey_friday.ppn",
                                color = FridayCyan
                            )
                        }
                        if (uiState.hasHeyFridayModel) {
                            OutlinedButton(
                                onClick = onClearPpnFile,
                                modifier = Modifier.height(46.dp)
                            ) {
                                Text("Clear", color = FridayTextSecondary)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Use built-in test keyword if .ppn missing",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Test foreground wake word with \"Jarvis\" or \"Computer\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = FridayTextSecondary
                            )
                        }
                        Switch(
                            checked = uiState.useBuiltInFallback,
                            onCheckedChange = onToggleBuiltInFallback
                        )
                    }

                    if (uiState.useBuiltInFallback && !uiState.hasHeyFridayModel) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("JARVIS", "COMPUTER").forEach { kw ->
                                val selected = uiState.builtInFallbackKeyword == kw
                                    OutlinedButton(
                                        onClick = { onSelectFallbackKeyword(kw) },
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (selected) FridayBlue.copy(alpha = 0.25f) else Color.Transparent
                                        ),
                                        modifier = Modifier.height(42.dp)
                                    ) {
                                        Text(kw.lowercase().replaceFirstChar { it.uppercase() }, color = FridayTextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // AI Chat Configuration (Encrypted API key)
            FrostedGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "AI Chat (Encrypted API Key)",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiProvider.entries.forEach { provider ->
                            val selected = selectedProvider == provider.id
                            OutlinedButton(
                                onClick = { selectedProvider = provider.id },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (selected) FridayViolet.copy(alpha = 0.3f) else Color.Transparent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                            ) {
                                Text(
                                    text = when (provider) {
                                        AiProvider.GEMINI -> "Gemini"
                                        AiProvider.OPENAI -> "OpenAI"
                                        AiProvider.ANTHROPIC -> "Claude"
                                    },
                                    color = FridayTextPrimary
                                )
                            }
                        }
                    }

                    val activeProvider = AiProvider.fromId(selectedProvider)

                    OutlinedTextField(
                        value = aiApiKey,
                        onValueChange = { aiApiKey = it },
                        label = { Text("${activeProvider.displayName} API Key") },
                        singleLine = true,
                        visualTransformation = if (showAiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showAiKey = !showAiKey }) {
                                Icon(
                                    imageVector = if (showAiKey) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = "Toggle AI key visibility",
                                    tint = FridayTextSecondary
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FridayViolet,
                            unfocusedBorderColor = FridayGlassBorder,
                            focusedTextColor = FridayTextPrimary,
                            unfocusedTextColor = FridayTextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = aiModel,
                        onValueChange = { aiModel = it },
                        label = { Text("Model (default: ${activeProvider.defaultModel})") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FridayViolet,
                            unfocusedBorderColor = FridayGlassBorder,
                            focusedTextColor = FridayTextPrimary,
                            unfocusedTextColor = FridayTextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = aiBaseUrl,
                        onValueChange = { aiBaseUrl = it },
                        label = { Text("Custom Base URL (optional)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FridayViolet,
                            unfocusedBorderColor = FridayGlassBorder,
                            focusedTextColor = FridayTextPrimary,
                            unfocusedTextColor = FridayTextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { onSaveAiConfig(selectedProvider, aiModel, aiBaseUrl, aiApiKey) },
                        colors = ButtonDefaults.buttonColors(containerColor = FridayViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text("Save Encrypted AI Settings", color = Color.White)
                    }
                }
            }

            // Accessibility Service & Contacts/Call/SMS Permissions
            FrostedGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "App Control & Phone Permissions",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (uiState.isAccessibilityEnabled) {
                            "Accessibility Service: Enabled (acts only on your commands)"
                        } else {
                            "Accessibility Service: Disabled"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.isAccessibilityEnabled) FridaySuccess else FridayTextSecondary
                    )
                    Button(
                        onClick = onOpenAccessibilitySettings,
                        colors = ButtonDefaults.buttonColors(containerColor = FridayBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text("Open Accessibility Settings", color = Color.White)
                    }

                    Text(
                        text = "Contacts: ${if (uiState.hasContactsPermission) "Granted" else "Not granted"} • " +
                            "Call: ${if (uiState.hasCallPermission) "Granted" else "Dialer fallback"} • " +
                            "SMS: ${if (uiState.hasSmsPermission) "Direct" else "Composer fallback"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = FridayTextSecondary
                    )
                    OutlinedButton(
                        onClick = onRequestContactsAndCallPermissions,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text("Grant Contacts / Call / SMS", color = FridayCyan)
                    }
                }
            }

            OutlinedButton(
                onClick = onReplayOnboarding,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Review Permission Onboarding", color = FridayTextPrimary)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
