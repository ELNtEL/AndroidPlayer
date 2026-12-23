package com.wondle.player.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wondle.player.ui.formatDuration
import com.wondle.player.ui.library.EntryRow
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.CoverPicture
import com.wondle.player.ui.pixel.DeviceScreen
import com.wondle.player.ui.pixel.HEADER_HEIGHT
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.PixelKey
import com.wondle.player.ui.pixel.QueueLayout
import com.wondle.player.ui.pixel.at
import com.wondle.player.ui.pixel.dottedLine
import com.wondle.player.ui.pixel.drawHeader
import com.wondle.player.ui.pixel.pixelSize
import com.wondle.player.ui.theme.ListText
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun QueueScreen(
    state: PlayerUiState,
    position: () -> Long,
    onPlayAt: (Int) -> Unit,
    onMove: (mediaId: String, toIndex: Int) -> Unit,
    onRemove: (mediaId: String) -> Unit,
    onClearUpcoming: () -> Unit,
    onToggleShuffle: () -> Unit,
    onBack: () -> Unit,
) {
    val current = state.current ?: return
    val grid = LocalGrid.current
    val colors = LocalDevice.current
    val layout = remember(grid) { QueueLayout(grid) }
    // Reordered locally while a finger is down, and sent to the player once on release.
    var items by remember(state.queue) { mutableStateOf(state.queue) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.index)
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        items = items.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    val leftMs = (state.durationMs - rememberPosition(current.mediaId, state.isPlaying, position)).coerceAtLeast(0)
    val left = "-${formatDuration(leftMs)}"

    DeviceScreen(
        layout.screen,
        "QUEUE",
        lightOn = state.isPlaying,
        paint = {
            drawHeader(colors, layout.lcd, "UP NEXT", "${state.index + 1}/${state.queue.size}")
            dottedLine(colors, layout.lcd, layout.list.y - 2)
        },
        lines = null,
    ) {
        // The current song.
        val ink = Color(colors.lcdInk)
        Row(
            Modifier
                .at(grid.unit, Area(layout.lcd.x + 3, layout.lcd.y + HEADER_HEIGHT, layout.lcd.width - 6, layout.list.y - layout.lcd.y - HEADER_HEIGHT - 2))
                .semantics { contentDescription = "Now playing: ${current.title}" },
            Arrangement.spacedBy(10.dp),
            Alignment.CenterVertically,
        ) {
            CoverPicture(current.cover, current.album ?: current.title, Modifier.pixelSize(grid.unit, 24, 24), 72.dp)
            Column(Modifier.weight(1f).clearAndSetSemantics { }) {
                Text(current.title, Modifier.weight(1f, fill = false), ink, style = ListText.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(current.artist ?: "Unknown artist", Modifier.weight(1f), ink, style = ListText.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(left, color = ink, style = ListText.detail, maxLines = 1)
                }
            }
        }
        LazyColumn(Modifier.at(grid.unit, layout.list), state = listState) {
            itemsIndexed(items, key = { _, item -> item.mediaId }) { index, item ->
                ReorderableItem(reorderState, key = item.mediaId) { dragging ->
                    EntryRow(
                        item.title, item.artist ?: "Unknown artist", { onPlayAt(index) },
                        menu = listOf("Remove from queue" to { onRemove(item.mediaId) }),
                        selected = item.mediaId == current.mediaId,
                        cover = item.cover, coverName = item.album ?: item.title,
                        handle = Modifier.draggableHandle(
                            onDragStopped = { onMove(item.mediaId, items.indexOfFirst { it.mediaId == item.mediaId }) },
                        ),
                        lifted = dragging,
                        description = item.title,
                    )
                }
            }
        }
        PixelKey(layout.keys[0], "Back to the player", onBack, text = "BACK")
        PixelKey(
            layout.keys[1], "Clear upcoming songs", onClearUpcoming, text = "CLEAR",
            enabled = state.index + 1 < state.queue.size,
        )
        PixelKey(
            layout.keys[2], "Shuffle", onToggleShuffle, KeyStyle.Cream, text = "SHUFFLE", lit = state.shuffled,
            state = if (state.shuffled) "On" else "Off",
        )
    }
}
