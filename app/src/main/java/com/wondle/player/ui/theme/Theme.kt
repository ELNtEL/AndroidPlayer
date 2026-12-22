package com.wondle.player.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wondle.player.ui.pixel.DeviceColors
import com.wondle.player.ui.pixel.WHITE
import com.wondle.player.ui.pixel.mix

/**
 * Menus, dialogs and settings use normal Compose controls. They look like the device's screen:
 * its colors, corners cut off at an angle, and letters that all have the same width.
 */
private fun screenColors(c: DeviceColors) = lightColorScheme(
    primary = Color(c.main),
    onPrimary = Color(c.cream),
    primaryContainer = Color(c.lcdInk),
    onPrimaryContainer = Color(c.lcd),
    secondary = Color(c.bezel),
    onSecondary = Color(c.cream),
    secondaryContainer = Color(mix(c.lcd, c.lcdInk, 0.18f)),
    onSecondaryContainer = Color(c.lcdInk),
    background = Color(c.lcd),
    onBackground = Color(c.lcdInk),
    surface = Color(c.lcd),
    onSurface = Color(c.lcdInk),
    onSurfaceVariant = Color(mix(c.lcdInk, c.lcd, 0.12f)),
    surfaceVariant = Color(mix(c.lcd, c.lcdInk, 0.16f)),
    surfaceContainerLowest = Color(mix(c.lcd, WHITE, 0.35f)),
    surfaceContainerLow = Color(mix(c.lcd, WHITE, 0.25f)),
    surfaceContainer = Color(mix(c.lcd, WHITE, 0.25f)),
    surfaceContainerHigh = Color(mix(c.lcd, WHITE, 0.25f)),
    surfaceContainerHighest = Color(mix(c.lcd, WHITE, 0.4f)),
    outline = Color(mix(c.lcdInk, c.lcd, 0.35f)),
    outlineVariant = Color(mix(c.lcd, c.lcdInk, 0.25f)),
    error = Color(0xFF8A1C12),
    inverseSurface = Color(c.lcdInk),
    inverseOnSurface = Color(c.lcd),
    inversePrimary = Color(c.lcd),
)

private val Corners = CutCornerShape(4.dp)
private val ScreenShapes = Shapes(Corners, Corners, Corners, Corners, Corners)

private val ScreenTypography = Typography().run {
    fun TextStyle.typed(weight: FontWeight = FontWeight.Normal) = copy(fontFamily = FontFamily.Monospace, fontWeight = weight)
    copy(
        displayMedium = displayMedium.typed(FontWeight.Bold).copy(fontSize = 34.sp, lineHeight = 38.sp),
        headlineSmall = headlineSmall.typed(FontWeight.Bold).copy(fontSize = 22.sp),
        titleLarge = titleLarge.typed(FontWeight.Bold).copy(fontSize = 20.sp),
        titleMedium = titleMedium.typed(FontWeight.Bold),
        bodyLarge = bodyLarge.typed().copy(fontSize = 15.sp),
        bodyMedium = bodyMedium.typed(),
        bodySmall = bodySmall.typed(),
        labelLarge = labelLarge.typed(FontWeight.Bold),
        labelMedium = labelMedium.typed(FontWeight.Bold),
        labelSmall = labelSmall.typed(FontWeight.Bold),
    )
}

@Composable
fun PlayerTheme(colors: DeviceColors = DeviceColors.default(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = screenColors(colors), shapes = ScreenShapes, typography = ScreenTypography, content = content)
}
