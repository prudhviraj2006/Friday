package com.friday.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val FridayBlack = Color(0xFF05060A)
val FridayDeepSurface = Color(0xFF0D111C)
val FridayCyan = Color(0xFF00D2FF)
val FridayBlue = Color(0xFF3B82F6)
val FridayViolet = Color(0xFF8B5CF6)
val FridayLavender = Color(0xFFC084FC)
val FridayTextPrimary = Color(0xFFF8FAFC)
val FridayTextSecondary = Color(0xFF94A3B8)
val FridayGlassFill = Color(0x12FFFFFF)
val FridayGlassBorder = Color(0x24FFFFFF)
val FridayAccentFill = Color(0x223B82F6)
val FridayAccentBorder = Color(0x5560A5FA)
val FridaySuccess = Color(0xFF34D399)
val FridayWarning = Color(0xFFFBBF24)
val FridayError = Color(0xFFF87171)

private val FridayColorScheme = darkColorScheme(
    primary = FridayBlue,
    onPrimary = Color.White,
    secondary = FridayViolet,
    onSecondary = Color.White,
    tertiary = FridayCyan,
    background = FridayBlack,
    onBackground = FridayTextPrimary,
    surface = FridayDeepSurface,
    onSurface = FridayTextPrimary,
    surfaceVariant = Color(0xFF151B2B),
    onSurfaceVariant = FridayTextSecondary,
    error = FridayError,
    onError = FridayBlack
)

private val FridayTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        color = FridayTextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        color = FridayTextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = FridayTextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = FridayTextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = FridayTextPrimary
    )
)

@Composable
fun FridayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FridayColorScheme,
        typography = FridayTypography,
        content = content
    )
}
