package com.wondle.player.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wondle.player.ui.pixel.Align
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.CoverPicture
import com.wondle.player.ui.pixel.DeviceScreen
import com.wondle.player.ui.pixel.HEADER_HEIGHT
import com.wondle.player.ui.pixel.Icon
import com.wondle.player.ui.pixel.KEY_HEIGHT
import com.wondle.player.ui.pixel.KeyBox
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.LibraryLayout
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.PixelFont
import com.wondle.player.ui.pixel.PixelKey
import com.wondle.player.ui.pixel.PixelText
import com.wondle.player.ui.pixel.at
import com.wondle.player.ui.pixel.drawCorners
import com.wondle.player.ui.pixel.drawFrameEnd
import com.wondle.player.ui.pixel.drawHeader
import com.wondle.player.ui.pixel.drawMiniPlayer
import com.wondle.player.ui.pixel.fillCase
import com.wondle.player.ui.pixel.pixelHeight
import com.wondle.player.ui.pixel.pixelSize
import com.wondle.player.ui.pixel.pixels
import com.wondle.player.ui.player.PlayerUiState
import com.wondle.player.ui.player.rememberPosition
import com.wondle.player.ui.theme.ListText
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String, val icon: Icon) {
    Songs("Songs", Icon.Songs),
    Albums("Albums", Icon.Albums),
    Artists("Artists", Icon.Artists),
    Folders("Folders", Icon.Folders),
    Playlists("Playlists", Icon.Playlists),
}

/** What surrounds every list: the keys below the screen and the small player. */
class LibraryKeys(
    val tab: LibraryTab? = LibraryTab.Songs, // Null on the two search screens
    val onTab: (LibraryTab) -> Unit = {},
    val onSearch: () -> Unit = {},
    val onYouTube: () -> Unit = {},
    val youTube: Boolean = false, // On the YouTube screen
    val playing: PlayerUiState = PlayerUiState(),
    val position: () -> Long = { 0 },
    val onOpenPlayer: () -> Unit = {},
    val onTogglePlay: () -> Unit = {},
)

private const val FRAME_END = 8

/**
 * The [right] end of the header opens the [menu], or does [onHeaderEnd] if there is one. A [field]
 * gets the space below the header. Both move away with the keys while a list scrolls down.
 */
@Composable
fun LibraryFrame(
    keys: LibraryKeys,
    title: String,
    right: String = "",
    menu: MenuEntries = emptyList(),
    onHeaderEnd: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    field: (@Composable BoxScope.(Area) -> Unit)? = null,
    content: @Composable BoxScope.(ListSpace) -> Unit,
) {
    val grid = LocalGrid.current
    val unit = grid.unit
    val colors = LocalDevice.current
    val playing = keys.playing.current != null
    val layout = remember(grid, playing) { LibraryLayout(grid, playing) }
    val lcd = layout.lcd
    val hasBack = onBack != null

    val headerHeight = HEADER_HEIGHT + if (field == null) 0 else FIELD_HEIGHT
    val keysDistance = layout.tallScreen.bottom - layout.screen.bottom
    val scope = rememberCoroutineScope()
    val bars = remember(scope) { HidingBars(scope) }
    bars.distance = maxOf(headerHeight, keysDistance) * unit.toFloat()

    // While typing, the keyboard covers more than the keys do.
    val keyboard = if (field == null) 0 else WindowInsets.ime.getBottom(LocalDensity.current) / unit
    val end = minOf(lcd.bottom - keysDistance, if (keyboard > 0) grid.rows - keyboard - 2 else lcd.bottom)
    val top = lcd.y + headerHeight
    val area = Area(lcd.x, top, lcd.width, (end - top).coerceAtLeast(20))

    DeviceScreen(layout.tallScreen, null, lines = null) {
        content(remember(lcd, area, bars) { ListSpace(lcd, area, bars) })

        // The header, cut off where the screen begins.
        Box(Modifier.at(unit, Area(lcd.x, lcd.y, lcd.width, headerHeight)).clipToBounds()) {
            Box(
                Modifier
                    .at(unit, Area(0, 0, lcd.width, headerHeight))
                    .graphicsLayer { translationY = -minOf(bars.hidden, headerHeight * unit.toFloat()) }
                    .pointerInput(Unit) {} // Touches must not reach the list behind it.
                    .pixels(unit) {
                        rect(0, 0, width, height, colors.lcd)
                        drawHeader(colors, Area(0, 0, width, HEADER_HEIGHT), title, right, hasBack)
                    },
            ) { field?.invoke(this, Area(0, HEADER_HEIGHT, lcd.width, FIELD_HEIGHT)) }
        }
        // Its touch areas are taller than the header itself, which is thin.
        Box(
            Modifier
                .at(unit, Area(lcd.x, lcd.y - 4, lcd.width, HEADER_HEIGHT + 4))
                .graphicsLayer { translationY = -minOf(bars.hidden, headerHeight * unit.toFloat()) },
        ) {
            if (onBack != null) {
                Box(
                    Modifier
                        .at(unit, Area(0, 0, lcd.width / 2, HEADER_HEIGHT + 4))
                        .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onBack)
                        .semantics { contentDescription = "Back" },
                )
            }
            if (menu.isNotEmpty() || onHeaderEnd != null) {
                var open by remember { mutableStateOf(false) }
                Box(
                    Modifier
                        .at(unit, Area(lcd.width / 2, 0, lcd.width / 2, HEADER_HEIGHT + 4))
                        .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) {
                            if (onHeaderEnd != null) onHeaderEnd() else open = true
                        }
                        .semantics { contentDescription = if (onHeaderEnd != null) right else "List options" },
                ) { EntryMenu(open, { open = false }, menu) }
            }
        }
        Box(Modifier.at(unit, Area(lcd.x, lcd.y, lcd.width, 2)).pixels(unit) { drawCorners(colors) })

        // The end of the screen's frame moves with the keys, so the screen grows as they leave.
        val panel = Area(layout.screen.x, layout.screen.bottom - FRAME_END, layout.screen.width, FRAME_END + keysDistance)
        Box(Modifier.at(unit, panel).clipToBounds()) {
            Box(
                Modifier
                    .at(unit, Area(0, 0, panel.width, panel.height))
                    .graphicsLayer { translationY = minOf(bars.hidden, keysDistance * unit.toFloat()) }
                    .pixels(unit) {
                        fillCase(colors, panel.x, panel.y)
                        drawFrameEnd(colors, layout.screen, FRAME_END)
                    },
            ) {
                fun place(i: Int) = layout.strip[i].let { Area(it.x - panel.x, it.y - panel.y, it.width, it.height) }
                LibraryTab.entries.forEachIndexed { i, tab ->
                    val selected = tab == keys.tab
                    PixelKey(
                        place(i), tab.label, { keys.onTab(tab) }, icon = tab.icon, lit = selected,
                        state = if (selected) "Selected" else null,
                    )
                }
                PixelKey(place(5), "Find", keys.onSearch, KeyStyle.Cream, icon = Icon.Find, lit = keys.tab == null && !keys.youTube)
                PixelKey(place(6), "YouTube", keys.onYouTube, KeyStyle.Cream, icon = Icon.Add, lit = keys.youTube)
            }
        }
        if (playing) MiniPlayer(layout, keys)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniPlayer(layout: LibraryLayout, keys: LibraryKeys) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val state = keys.playing
    val item = state.current ?: return
    val position = rememberPosition(item.mediaId, state.isPlaying, keys.position)
    // Rounded to what the 14 blocks can show, so it is only drawn again when a block changes.
    val fraction = if (state.durationMs > 0) (position * 14f / state.durationMs).roundToInt() / 14f else 0f
    Box(
        Modifier
            .at(unit, layout.mini)
            .semantics { contentDescription = "Playing: ${item.title}, ${item.artist ?: "unknown artist"}" }
            .clickable(
                remember { MutableInteractionSource() }, null, onClickLabel = "Open player", role = Role.Button,
                onClick = keys.onOpenPlayer,
            )
            .pixels(unit) { drawMiniPlayer(colors, fraction) },
    ) {
        CoverPicture(item.cover, item.album ?: item.title, Modifier.at(unit, Area(8, 7, 10, 10)), 30.dp)
        // As tall as the space for it, whatever size of text the phone is set to.
        val size = with(LocalDensity.current) { (6 * unit).toSp() }
        Box(Modifier.at(unit, Area(21, 6, layout.mini.width - 29, 7)).clearAndSetSemantics { }, Alignment.CenterStart) {
            Text(
                if (state.isLoading) "Tuning in" else item.title,
                Modifier.basicMarquee(iterations = 2), Color(colors.lcdInk),
                style = ListText.title.copy(fontSize = size, lineHeight = size), maxLines = 1,
            )
        }
    }
    PixelKey(
        layout.miniKey, if (state.isPlaying) "Pause" else "Play", keys.onTogglePlay, KeyStyle.Main,
        icon = if (state.isPlaying) Icon.Pause else Icon.BigPlay,
    )
}

/** A few words in the middle of an empty screen, with keys for what to do about it. */
@Composable
fun BoxScope.EmptyMessage(at: Area, title: String, detail: String, keys: MenuEntries = emptyList()) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val titleLines = remember(title, at) { PixelText.wrap(title, PixelFont.Big, at.width - 12) }
    val lines = remember(detail, at) { PixelText.wrap(detail, PixelFont.Small, at.width - 12) }
    Column(Modifier.at(unit, at), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(
            Modifier
                .pixelHeight(unit, titleLines.size * 10 + lines.size * 8 + 8)
                .semantics { contentDescription = "$title. $detail" }
                .pixels(unit) {
                    titleLines.forEachIndexed { i, line ->
                        text(line, width / 2, i * 10, colors.lcdInk, PixelFont.Big, Align.Center)
                    }
                    lines.forEachIndexed { i, line ->
                        text(line, width / 2, titleLines.size * 10 + 3 + i * 8, colors.lcdInk, align = Align.Center)
                    }
                },
        )
        keys.forEachIndexed { i, (label, action) ->
            KeyBox(label, action, Modifier.pixelSize(unit, 80, KEY_HEIGHT), if (i == 0) KeyStyle.Main else KeyStyle.Cream, label)
            Box(Modifier.pixelSize(unit, 1, 3))
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    Box(
        Modifier
            .pixelHeight(unit, 13)
            .semantics { contentDescription = text }
            .pixels(unit) {
                text(text, 4, 5, colors.lcdInk)
                val from = 8 + PixelText.width(text, PixelFont.Small)
                for (x in from until width - 8 step 2) set(x, 7, colors.lcdInk)
            },
    )
}

/** Shows where you are in a long list. Drag it to move quickly; [label] names the place you are at. */
@Composable
fun BoxScope.FastScroller(at: Area, list: LazyListState, itemCount: Int, label: (Int) -> String?) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val scope = rememberCoroutineScope()
    val count by rememberUpdatedState(itemCount)
    var dragging by remember { mutableStateOf(false) }
    val visible by remember(list) { derivedStateOf { list.layoutInfo.visibleItemsInfo.size } }
    if (itemCount <= visible || visible == 0) return
    val thumb = (at.height * visible / itemCount).coerceIn(10, at.height)
    val y by remember(list, at, thumb) {
        derivedStateOf {
            val last = (count - visible).coerceAtLeast(1)
            (list.firstVisibleItemIndex.coerceAtMost(last) * (at.height - thumb) / last)
        }
    }
    Box(
        Modifier
            .at(unit, Area(at.right - 7, at.y, 7, at.height))
            .pointerInput(at, thumb) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun move(px: Float) {
                        val room = (size.height - thumb * unit).coerceAtLeast(1)
                        val fraction = ((px - thumb * unit / 2) / room).coerceIn(0f, 1f)
                        scope.launch { list.scrollToItem((fraction * (count - visible).coerceAtLeast(0)).roundToInt()) }
                    }
                    dragging = true
                    try {
                        move(down.position.y)
                        drag(down.id) {
                            it.consume()
                            move(it.position.y)
                        }
                    } finally {
                        dragging = false
                    }
                }
            }
            .pixels(unit) {
                for (row in 1 until height step 2) set(4, row, colors.lcdInk)
                rect(3, y, 3, thumb, colors.lcdInk)
            },
    )
    if (dragging) {
        val letter = label(list.firstVisibleItemIndex)
        if (letter != null) {
            val width = PixelText.width(letter, PixelFont.Big) + 10
            Box(
                Modifier
                    .at(unit, Area(at.right - 12 - width, at.y + y.coerceAtMost(at.height - 17), width, 17))
                    .pixels(unit) {
                        box(0, 0, this.width, height, colors.lcdInk, 2)
                        text(letter, 5, 5, colors.lcd, PixelFont.Big)
                    },
            )
        }
    }
}
