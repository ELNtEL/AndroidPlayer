package com.wondle.player.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.wondle.player.R
import com.wondle.player.playback.QueueItem
import com.wondle.player.ui.CoverImage
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class PlayerActions(
    val togglePlay: () -> Unit = {},
    val next: () -> Unit = {},
    val previous: () -> Unit = {},
    val seekTo: (Long) -> Unit = {},
    val toggleShuffle: () -> Unit = {},
    val cycleRepeat: () -> Unit = {},
    val openQueue: () -> Unit = {},
    val openEq: () -> Unit = {},
    val openTimer: () -> Unit = {},
    val close: () -> Unit = {},
)

@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    position: () -> Long,
    actions: PlayerActions,
    eqOn: Boolean = false,
    timerOn: Boolean = false,
) {
    val item = state.current ?: return
    val pulledDown = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val closeDistance = constraints.maxHeight * 0.2f
        val wide = maxWidth > maxHeight
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, pulledDown.value.roundToInt()) }
                // Swipe down to close.
                .draggable(
                    rememberDraggableState { delta ->
                        scope.launch { pulledDown.snapTo((pulledDown.value + delta).coerceAtLeast(0f)) }
                    },
                    Orientation.Vertical,
                    onDragStopped = { velocity ->
                        if (pulledDown.value > closeDistance || (velocity > 2_000 && pulledDown.value > 0)) {
                            actions.close()
                        } else {
                            pulledDown.animateTo(0f)
                        }
                    },
                ),
        ) {
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    BigCover(item, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
                    Controls(state, item, position, actions, eqOn, timerOn, Modifier.weight(1f).statusBarsPadding())
                }
            } else {
                // On tall screens the spare space goes above the controls, keeping them near the thumb.
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    // Fills the width up to the top edge, but leaves room for controls on short screens.
                    BigCover(
                        item,
                        Modifier.weight(1f, fill = false).fillMaxWidth().aspectRatio(1f).align(Alignment.CenterHorizontally),
                    )
                    Controls(state, item, position, actions, eqOn, timerOn, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun BigCover(item: QueueItem, modifier: Modifier) {
    val background = MaterialTheme.colorScheme.background
    Box(modifier) {
        CoverImage(
            item.cover,
            item.album ?: item.title,
            Modifier.fillMaxSize(),
            shape = RectangleShape,
            letterStyle = MaterialTheme.typography.displayMedium.copy(fontSize = 160.sp),
        )
        // Keeps the status bar readable on bright covers and melts the art into the panel below.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.45f),
                    0.18f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1f to background,
                ),
            ),
        )
    }
}

@Composable
private fun Controls(
    state: PlayerUiState,
    item: QueueItem,
    position: () -> Long,
    actions: PlayerActions,
    eqOn: Boolean,
    timerOn: Boolean,
    modifier: Modifier,
) {
    Column(
        modifier.navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(
            item.title,
            style = MaterialTheme.typography.displayMedium.copy(fontSize = 34.sp, lineHeight = 38.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(item.artist ?: "Unknown artist", item.album).joinToString("  ·  "),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        SeekBar(
            rememberPosition(item.mediaId, state.isPlaying, position), state.durationMs, actions.seekTo,
        )
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeButton(R.drawable.ic_shuffle, "Shuffle", if (state.shuffled) "On" else "Off", state.shuffled, actions.toggleShuffle)
            IconButton(actions.previous, Modifier.size(60.dp)) {
                Icon(painterResource(R.drawable.ic_previous), "Previous", Modifier.size(38.dp))
            }
            FilledIconButton(actions.togglePlay, Modifier.size(80.dp), shape = CircleShape) {
                Icon(
                    painterResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                    if (state.isPlaying) "Pause" else "Play",
                    Modifier.size(42.dp),
                )
            }
            IconButton(actions.next, Modifier.size(60.dp)) {
                Icon(painterResource(R.drawable.ic_next), "Next", Modifier.size(38.dp))
            }
            val one = state.repeatMode == Player.REPEAT_MODE_ONE
            ModeButton(
                if (one) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                "Repeat",
                when (state.repeatMode) {
                    Player.REPEAT_MODE_ONE -> "One song"
                    Player.REPEAT_MODE_ALL -> "Whole queue"
                    else -> "Off"
                },
                state.repeatMode != Player.REPEAT_MODE_OFF,
                actions.cycleRepeat,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeButton(R.drawable.ic_collapse, "Close player", "", false, actions.close)
            TextButton(actions.openEq, Modifier.height(48.dp)) {
                Icon(painterResource(R.drawable.ic_equalizer), null, Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(if (eqOn) "EQ on" else "EQ off", maxLines = 1)
            }
            ModeButton(R.drawable.ic_timer, "Sleep timer", if (timerOn) "On" else "Off", timerOn, actions.openTimer)
            TextButton(actions.openQueue, Modifier.height(48.dp)) {
                Icon(painterResource(R.drawable.ic_queue), "Queue", Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text("${state.index + 1}/${state.queue.size}", maxLines = 1)
            }
        }
    }
}

@Composable
private fun ModeButton(icon: Int, label: String, status: String, active: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp).semantics { stateDescription = status }) {
        Icon(
            painterResource(icon),
            label,
            Modifier.size(26.dp),
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
