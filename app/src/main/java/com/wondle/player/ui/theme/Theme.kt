package com.wondle.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Dark hi-fi faceplate: warm charcoal, engraved off-white lettering, one amber indicator. */
private val Amber = Color(0xFFFFB454)
private val Ink = Color(0xFFF3EDE4)
private val Muted = Color(0xFFA9A198)

private fun playerColors(trueBlack: Boolean) = darkColorScheme(
    primary = Amber,
    onPrimary = Color(0xFF2B1A00),
    primaryContainer = Color(0xFF4A3415),
    onPrimaryContainer = Color(0xFFFFDDB0),
    secondary = Muted,
    onSecondary = Color(0xFF1C1A17),
    secondaryContainer = Color(0xFF332D25),
    onSecondaryContainer = Amber,
    background = if (trueBlack) Color.Black else Color(0xFF12110F),
    onBackground = Ink,
    surface = if (trueBlack) Color.Black else Color(0xFF12110F),
    onSurface = Ink,
    onSurfaceVariant = Muted,
    surfaceVariant = Color(0xFF2A2723),
    surfaceContainer = if (trueBlack) Color(0xFF0D0C0B) else Color(0xFF1C1A17),
    surfaceContainerHigh = if (trueBlack) Color(0xFF161412) else Color(0xFF25221E),
    surfaceContainerHighest = Color(0xFF332F2A),
    outline = Color(0xFF5A544C),
    outlineVariant = Color(0xFF332F2A),
    error = Color(0xFFFF8A73),
)

private val Condensed = FontFamily(
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Medium),
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Bold),
)

private val PlayerTypography = Typography().run {
    copy(
        displayMedium = TextStyle(
            fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 52.sp,
        ),
        titleLarge = titleLarge.copy(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 24.sp),
        // "tnum" gives every digit the same width, so durations line up.
        labelMedium = labelMedium.copy(fontFeatureSettings = "tnum"),
    )
}

@Composable
fun PlayerTheme(trueBlack: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = playerColors(trueBlack), typography = PlayerTypography, content = content)
}
