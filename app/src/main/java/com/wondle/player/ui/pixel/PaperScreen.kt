package com.wondle.player.ui.pixel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** A device screen that shows normal Compose controls, with a row of [count] keys below it. */
@Composable
fun PaperScreen(
    label: String,
    title: String,
    count: Int,
    right: String = "",
    keys: @Composable (List<Area>) -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val grid = LocalGrid.current
    val colors = LocalDevice.current
    val screen = remember(grid) { grid.screenAbove(grid.lastRow) }
    val lcd = lcdOf(screen)
    DeviceScreen(screen, label, paint = { drawHeader(colors, lcd, title, right) }) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Box(
                Modifier.at(grid.unit, Area(lcd.x + 1, lcd.y + HEADER_HEIGHT, lcd.width - 2, lcd.height - HEADER_HEIGHT - 1)),
                content = content,
            )
        }
        keys(remember(grid, count) { grid.keyRow(grid.lastRow, count) })
    }
}
