package com.wondle.player.ui.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wondle.player.playback.QueueItem
import com.wondle.player.ui.formatDuration
import com.wondle.player.ui.library.EntryMenu
import com.wondle.player.ui.pixel.DeviceScreen
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.PixelKey
import com.wondle.player.ui.pixel.QueueLayout
import com.wondle.player.ui.pixel.ROW_COVER
import com.wondle.player.ui.pixel.ROW_HEIGHT
import com.wondle.player.ui.pixel.at
import com.wondle.player.ui.pixel.drawHeader
import com.wondle.player.ui.pixel.drawQueueTop
import com.wondle.player.ui.pixel.drawRow
import com.wondle.player.ui.pixel.pixelHeight
import com.wondle.player.ui.pixel.pixelSize
import com.wondle.player.ui.pixel.pixels
import com.wondle.player.ui.pixel.rememberSmallCover
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private const val TOP_COVER = 22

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
    val cover = rememberSmallCover(current.cover, current.album ?: current.title, TOP_COVER)
    val leftMs = (state.durationMs - rememberPosition(current.mediaId, state.isPlaying, position)).coerceAtLeast(0)
    val left = "-${formatDuration(leftMs)}"

    DeviceScreen(
        layout.screen,
        "QUEUE",
        lightOn = state.isPlaying,
        paint = {
            drawHeader(colors, layout.lcd, "UP NEXT", "${state.index + 1}/${state.queue.size}")
            drawQueueTop(colors, layout.lcd, cover, current.title, current.artist ?: "UNKNOWN ARTIST", left)
        },
    ) {
        LazyColumn(Modifier.at(grid.unit, layout.list), state = listState) {
            itemsIndexed(items, key = { _, item -> item.mediaId }) { index, item ->
                ReorderableItem(reorderState, key = item.mediaId) { dragging ->
                    QueueRow(
                        item,
                        isCurrent = item.mediaId == current.mediaId,
                        lifted = dragging,
                        handle = Modifier.draggableHandle(
                            onDragStopped = { onMove(item.mediaId, items.indexOfFirst { it.mediaId == item.mediaId }) },
                        ),
                        onClick = { onPlayAt(index) },
                        onRemove = { onRemove(item.mediaId) },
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    item: QueueItem,
    isCurrent: Boolean,
    lifted: Boolean,
    handle: Modifier,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val cover = rememberSmallCover(item.cover, item.album ?: item.title, ROW_COVER)
    var menu by remember { mutableStateOf(false) }
    Box(
        Modifier
            .pixelHeight(unit, ROW_HEIGHT)
            .semantics { contentDescription = item.title }
            .combinedClickable(onLongClickLabel = "More options", onLongClick = { menu = true }, onClick = onClick)
            .pixels(unit) {
                drawRow(
                    colors, item.title, item.artist ?: "UNKNOWN ARTIST",
                    selected = isCurrent, cover = cover, handle = true, lifted = lifted, barWidth = 1,
                )
            },
    ) {
        Box(
            handle
                .align(Alignment.CenterEnd)
                .pixelSize(unit, 16, ROW_HEIGHT)
                .semantics { contentDescription = "Drag to move ${item.title}" },
        )
        EntryMenu(menu, { menu = false }, listOf("Remove from queue" to onRemove))
    }
}
