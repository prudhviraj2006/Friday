package com.friday.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.friday.assistant.ui.theme.FridayAccentBorder
import com.friday.assistant.ui.theme.FridayBlue
import com.friday.assistant.ui.theme.FridayGlassBorder
import com.friday.assistant.ui.theme.FridayGlassFill
import com.friday.assistant.ui.theme.FridayViolet

@Composable
fun FrostedGlassCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    cornerRadius: Dp = 20.dp,
    contentPadding: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val backgroundModifier = if (highlighted) {
        Modifier.background(
            Brush.linearGradient(
                colors = listOf(
                    FridayBlue.copy(alpha = 0.16f),
                    FridayViolet.copy(alpha = 0.16f)
                )
            )
        )
    } else {
        Modifier.background(FridayGlassFill)
    }

    val borderColor: Color = if (highlighted) FridayAccentBorder else FridayGlassBorder

    Box(
        modifier = modifier
            .clip(shape)
            .then(backgroundModifier)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .padding(contentPadding),
        content = content
    )
}
