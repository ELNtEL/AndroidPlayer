package com.wondle.player.ui.pixel

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlin.math.ceil

/** The colors taken from the current cover. */
val LocalDevice = compositionLocalOf { DeviceColors.default() }

val LocalGrid = compositionLocalOf { Grid.of(1080, 2400, 90, 60) }

/**
 * Draws big pixels behind the content. The picture is made again when the size changes, or when
 * any Compose state that [draw] reads changes.
 */
@Composable
fun Modifier.pixels(unit: Int, draw: PixelCanvas.() -> Unit): Modifier =
    // Remembered, because a new modifier would draw everything again on every recomposition.
    this then remember(unit, draw) { Modifier.drawPixels(unit, draw) }

private fun Modifier.drawPixels(unit: Int, draw: PixelCanvas.() -> Unit) = drawWithCache {
    fun cells(px: Float) = ceil(px / unit - 0.01f).toInt().coerceAtLeast(1)
    val canvas = PixelCanvas(cells(size.width), cells(size.height)).apply(draw)
    val picture = canvas.pixels
    val image = Bitmap.createBitmap(picture.colors, picture.width, picture.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    onDrawBehind {
        drawImage(
            image,
            dstSize = IntSize(picture.width * unit, picture.height * unit),
            filterQuality = FilterQuality.None, // Keeps the edges hard.
        )
    }
}

/** Puts something at a place on the grid. Its parent must start at the top left of the screen. */
fun Modifier.at(unit: Int, area: Area): Modifier = layout { measurable, _ ->
    val width = area.width * unit
    val height = area.height * unit
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(area.x * unit, area.y * unit) }
}

/** A fixed height in big pixels, and the width that is available. */
fun Modifier.pixelHeight(unit: Int, height: Int): Modifier = layout { measurable, constraints ->
    val px = height * unit
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth, minHeight = px, maxHeight = px))
    layout(placeable.width, px) { placeable.place(0, 0) }
}

/** A fixed size in big pixels. */
fun Modifier.pixelSize(unit: Int, width: Int, height: Int): Modifier = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints.fixed(width * unit, height * unit))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Measures the phone and gives everything inside the same grid and colors. */
@Composable
fun DeviceHost(colors: DeviceColors, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val top = WindowInsets.statusBars.getTop(density)
        val bottom = WindowInsets.navigationBars.getBottom(density)
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val grid = remember(width, height, top, bottom) { Grid.of(width, height, top, bottom) }
        CompositionLocalProvider(LocalGrid provides grid, LocalDevice provides colors, content = content)
    }
}

/**
 * The case with its screen. [paint] draws on the screen, [content] is placed on top of it, and thin
 * lines over everything on the screen make it look like an old display.
 */
@Composable
fun DeviceScreen(
    screen: Area,
    label: String,
    lightOn: Boolean = true,
    paint: PixelCanvas.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val grid = LocalGrid.current
    val colors = LocalDevice.current
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {} // Touches must not reach whatever is behind.
            .pixels(grid.unit) {
                drawCase(colors, grid.grilleY)
                drawScreen(colors, screen, label, lightOn)
                paint()
            },
    ) {
        content()
        Box(Modifier.at(grid.unit, lcdOf(screen)).scanlines(grid.unit))
    }
}

fun Modifier.scanlines(unit: Int): Modifier = drawBehind {
    var y = 0f
    while (y < size.height) {
        drawRect(Color.Black.copy(alpha = 0.07f), Offset(0f, y), Size(size.width, unit.toFloat()))
        y += 2 * unit
    }
}

/** A key that sinks in while it is pressed. With [lit], it stays down. */
@Composable
fun KeyBox(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    style: KeyStyle = KeyStyle.Grey,
    text: String? = null,
    icon: Icon? = null,
    lit: Boolean = false,
    enabled: Boolean = true,
    font: PixelFont = PixelFont.Small,
    state: String? = null,
) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shown = if (lit) KeyStyle.Main else style
    Box(
        modifier
            .semantics {
                contentDescription = label
                if (state != null) stateDescription = state
            }
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .pixels(unit) {
                val down = pressed || lit
                if (icon != null) drawIconKey(colors, icon, shown, down) else drawTextKey(colors, text.orEmpty(), shown, down, font)
            },
    )
}

@Composable
fun PixelKey(
    at: Area,
    label: String,
    onClick: () -> Unit,
    style: KeyStyle = KeyStyle.Grey,
    text: String? = null,
    icon: Icon? = null,
    lit: Boolean = false,
    enabled: Boolean = true,
    font: PixelFont = PixelFont.Small,
    state: String? = null,
) = KeyBox(label, onClick, Modifier.at(LocalGrid.current.unit, at), style, text, icon, lit, enabled, font, state)

/** How far a text that is too long has moved to the left. It waits, runs through once, and waits again. */
@Composable
fun rememberTicker(text: String, font: PixelFont, room: Int, running: Boolean = true): State<Int> =
    produceState(0, text, font, room, running) {
        value = 0
        val width = PixelText.width(text, font)
        if (!running || width <= room) return@produceState
        while (true) {
            delay(2_500)
            while (value < width - room + 4) {
                delay(70)
                value++
            }
            delay(2_000)
            value = 0
        }
    }
