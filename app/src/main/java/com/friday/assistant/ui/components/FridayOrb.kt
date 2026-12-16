package com.friday.assistant.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.friday.assistant.core.state.OrbState
import com.friday.assistant.ui.theme.FridayBlue
import com.friday.assistant.ui.theme.FridayCyan
import com.friday.assistant.ui.theme.FridayLavender
import com.friday.assistant.ui.theme.FridayViolet

/**
 * Centerpiece glowing orb with 4 distinct states (Idle, Listening, Thinking, Speaking).
 * All infinite animations pause automatically when [animationsActive] is false (e.g. screen off).
 */
@Composable
fun FridayOrb(
    orbState: OrbState,
    animationsActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale: Float
    val rotation: Float
    val pulseProgress: Float

    if (animationsActive) {
        val transition = rememberInfiniteTransition(label = "friday_orb")

        val idleScale by transition.animateFloat(
            initialValue = 0.97f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "idle_scale"
        )
        val listenScale by transition.animateFloat(
            initialValue = 0.98f,
            targetValue = 1.13f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "listen_scale"
        )
        val speakScale by transition.animateFloat(
            initialValue = 0.95f,
            targetValue = 1.10f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 380, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "speak_scale"
        )
        val spinAngle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (orbState == OrbState.THINKING) 1800 else 9000,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "spin_angle"
        )
        val ringAnim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ring_pulse"
        )

        scale = when (orbState) {
            OrbState.IDLE -> idleScale
            OrbState.LISTENING -> listenScale
            OrbState.THINKING -> 1.02f
            OrbState.SPEAKING -> speakScale
        }
        rotation = spinAngle
        pulseProgress = ringAnim
    } else {
        scale = 1f
        rotation = 0f
        pulseProgress = 0f
    }

    val auraAlpha by animateFloatAsState(
        targetValue = when (orbState) {
            OrbState.IDLE -> 0.42f
            OrbState.LISTENING -> 0.85f
            OrbState.THINKING -> 0.70f
            OrbState.SPEAKING -> 0.78f
        },
        label = "aura_alpha"
    )

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(196.dp)
            .semantics {
                contentDescription = "Friday orb, state ${orbState.title}"
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        // Ambient radial aura + active wave rings
        Canvas(modifier = Modifier.size(196.dp)) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        FridayCyan.copy(alpha = auraAlpha * 0.48f),
                        FridayBlue.copy(alpha = auraAlpha * 0.34f),
                        FridayViolet.copy(alpha = auraAlpha * 0.20f),
                        Color.Transparent
                    )
                ),
                radius = size.minDimension / 2f
            )

            if (animationsActive && (orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING)) {
                val ringRadius = (size.minDimension * 0.30f) + (size.minDimension * 0.19f * pulseProgress)
                val ringColor = if (orbState == OrbState.LISTENING) FridayCyan else FridayLavender
                drawCircle(
                    color = ringColor.copy(alpha = (1f - pulseProgress) * 0.55f),
                    radius = ringRadius,
                    style = Stroke(width = 3.dp.toPx())
                )
            }

            // Sweeping gradient core
            rotate(degrees = rotation) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            FridayCyan,
                            FridayBlue,
                            FridayViolet,
                            FridayLavender,
                            FridayCyan
                        )
                    ),
                    radius = (size.minDimension * 0.28f) * scale
                )
            }
        }

        // Inner frosted glass lens
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(94.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.36f),
                            Color(0xFF0F172A).copy(alpha = 0.62f),
                            Color(0xFF05060A).copy(alpha = 0.88f)
                        )
                    )
                )
                .border(
                    width = 1.2.dp,
                    color = Color.White.copy(alpha = 0.28f),
                    shape = CircleShape
                )
        ) {
            val coreDotColor = when (orbState) {
                OrbState.IDLE -> Color.White.copy(alpha = 0.72f)
                OrbState.LISTENING -> FridayCyan
                OrbState.THINKING -> FridayLavender
                OrbState.SPEAKING -> FridayBlue
            }
            Box(
                modifier = Modifier
                    .size(if (orbState == OrbState.IDLE) 18.dp else 24.dp)
                    .clip(CircleShape)
                    .background(coreDotColor.copy(alpha = 0.9f))
            )
        }
    }
}
