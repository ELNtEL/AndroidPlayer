package com.wondle.player.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wondle.player.R
import com.wondle.player.ui.CoverImage

@Composable
fun MiniPlayer(
    state: PlayerUiState,
    position: () -> Long,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
) {
    val item = state.current ?: return
    val positionMs = rememberPosition(item.mediaId, state.isPlaying, position)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                val fraction =
                    if (state.durationMs > 0) (positionMs / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(MaterialTheme.colorScheme.primary))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "Open player", onClick = onOpen)
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverImage(item.cover, item.album ?: item.title, Modifier.size(44.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodyLarge,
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
                PlayPauseIcon(state.isPlaying, onTogglePlay)
                IconButton(onNext, Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_next), "Next", Modifier.size(26.dp))
                }
            }
        }
    }
}

@Composable
private fun PlayPauseIcon(isPlaying: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp)) {
        Icon(
            painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
            if (isPlaying) "Pause" else "Play",
            Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}
