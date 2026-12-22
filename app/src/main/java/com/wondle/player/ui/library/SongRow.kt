package com.wondle.player.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.wondle.player.data.cover
import com.wondle.player.data.db.Track
import com.wondle.player.ui.CoverImage
import com.wondle.player.ui.formatDuration

/** What can be done with songs, from any list. */
class SongActions(
    val play: (tracks: List<Track>, index: Int) -> Unit = { _, _ -> },
    val shuffle: (List<Track>) -> Unit = {},
    val playNext: (List<Track>) -> Unit = {},
    val addToQueue: (List<Track>) -> Unit = {},
    val addToPlaylist: (List<Track>) -> Unit = {},
    val openAlbum: (Long) -> Unit = {},
    val openArtist: (String?) -> Unit = {},
)

@Composable
fun SongRow(
    track: Track,
    isCurrent: Boolean,
    actions: SongActions,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {
        CoverImage(track.cover, track.album ?: track.title, Modifier.size(50.dp))
    },
    extraMenu: List<Pair<String, () -> Unit>> = emptyList(),
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Play", onClick = onPlay)
            .padding(start = 20.dp, end = 22.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (track.looksDamaged) {
                    "May be damaged"
                } else {
                    listOfNotNull(track.artist ?: "Unknown artist", track.album).joinToString("  ·  ")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (track.looksDamaged) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (track.durationMs > 0) formatDuration(track.durationMs) else "–:––",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OverflowMenu(
            "More options for ${track.title}",
            extraMenu + listOf(
                "Play next" to { actions.playNext(listOf(track)) },
                "Add to queue" to { actions.addToQueue(listOf(track)) },
                "Add to playlist…" to { actions.addToPlaylist(listOf(track)) },
                "Go to album" to { actions.openAlbum(track.albumId) },
                "Go to artist" to { actions.openArtist(track.artist) },
            ),
        )
    }
}

@Composable
fun OverflowMenu(description: String, entries: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.size(width = 36.dp, height = 48.dp)) {
            Icon(
                painterResource(R.drawable.ic_more), description, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(open, { open = false }) {
            entries.forEach { (label, action) -> DropdownMenuItem({ Text(label) }, { open = false; action() }) }
        }
    }
}
