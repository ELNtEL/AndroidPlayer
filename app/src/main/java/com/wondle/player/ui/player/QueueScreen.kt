package com.wondle.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wondle.player.R
import com.wondle.player.playback.QueueItem
import com.wondle.player.ui.countOf
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun QueueScreen(
    state: PlayerUiState,
    onPlayAt: (Int) -> Unit,
    onMove: (mediaId: String, toIndex: Int) -> Unit,
    onRemove: (mediaId: String) -> Unit,
    onClearUpcoming: () -> Unit,
    onBack: () -> Unit,
) {
    // Reordered locally while a finger is down, and sent to the player once on release.
    var items by remember(state.queue) { mutableStateOf(state.queue) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (state.index - 1).coerceAtLeast(0))
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        items = items.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    val upcoming = (state.queue.size - state.index - 1).coerceAtLeast(0)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column {
            Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 16.dp)) {
                Text("Queue", style = MaterialTheme.typography.displayMedium)
                Text(
                    if (upcoming == 0) "Last song" else "${countOf(upcoming, "song")} to go",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
                itemsIndexed(items, key = { _, item -> item.mediaId }) { index, item ->
                    ReorderableItem(reorderState, key = item.mediaId) { dragging ->
                        QueueRow(
                            item = item,
                            isCurrent = item.mediaId == state.current?.mediaId,
                            dragging = dragging,
                            handle = Modifier.draggableHandle(
                                onDragStopped = {
                                    onMove(item.mediaId, items.indexOfFirst { it.mediaId == item.mediaId })
                                },
                            ),
                            onClick = { onPlayAt(index) },
                            onRemove = { onRemove(item.mediaId) },
                        )
                    }
                }
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    TextButton(onBack, Modifier.height(48.dp)) {
                        Icon(painterResource(R.drawable.ic_back), null, Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Now playing")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClearUpcoming, Modifier.height(48.dp), enabled = upcoming > 0) {
                        Text("Clear upcoming")
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    isCurrent: Boolean,
    dragging: Boolean,
    handle: Modifier,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (dragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background,
            )
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton({}, handle.size(48.dp)) {
            Icon(
                painterResource(R.drawable.ic_drag), "Drag to reorder", Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.artist ?: "Unknown artist",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onRemove, Modifier.size(48.dp)) {
            Icon(
                painterResource(R.drawable.ic_close), "Remove from queue", Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
