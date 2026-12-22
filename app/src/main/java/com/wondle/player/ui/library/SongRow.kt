package com.wondle.player.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wondle.player.data.Cover
import com.wondle.player.data.cover
import com.wondle.player.data.db.Track
import com.wondle.player.ui.formatDuration
import com.wondle.player.ui.pixel.Icon
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.ROW_COVER
import com.wondle.player.ui.pixel.ROW_HEIGHT
import com.wondle.player.ui.pixel.drawRow
import com.wondle.player.ui.pixel.pixelHeight
import com.wondle.player.ui.pixel.pixelSize
import com.wondle.player.ui.pixel.pixels
import com.wondle.player.ui.pixel.rememberSmallCover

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

typealias MenuEntries = List<Pair<String, () -> Unit>>

@Composable
fun EntryMenu(open: Boolean, onDismiss: () -> Unit, entries: MenuEntries) {
    DropdownMenu(open, onDismiss) {
        entries.forEach { (label, action) ->
            DropdownMenuItem({ Text(label) }, {
                onDismiss()
                action()
            })
        }
    }
}

/** One line in a list. Holding it opens its [menu]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EntryRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menu: MenuEntries = emptyList(),
    right: String = "",
    selected: Boolean = false,
    cover: Cover? = null,
    coverName: String = title,
    icon: Icon? = null,
    number: String? = null,
    handle: Modifier? = null,
    lifted: Boolean = false,
) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val picture = rememberSmallCover(cover, coverName, ROW_COVER)
    val hasHandle = handle != null
    var open by remember { mutableStateOf(false) }
    Box(
        modifier
            .pixelHeight(unit, ROW_HEIGHT)
            .semantics { contentDescription = "$title, $subtitle" }
            .combinedClickable(
                onLongClickLabel = if (menu.isEmpty()) null else "More options",
                onLongClick = if (menu.isEmpty()) null else ({ open = true }),
                onClick = onClick,
            )
            .pixels(unit) {
                drawRow(colors, title, subtitle, right, selected, picture, icon, number, hasHandle, lifted)
            },
    ) {
        if (handle != null) {
            Box(
                handle
                    .align(Alignment.CenterEnd)
                    .pixelSize(unit, 20, ROW_HEIGHT)
                    .semantics { contentDescription = "Drag to move $title" },
            )
        }
        EntryMenu(open, { open = false }, menu)
    }
}

@Composable
fun SongRow(
    track: Track,
    isCurrent: Boolean,
    actions: SongActions,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    number: String? = null, // Shown instead of the cover
    handle: Modifier? = null,
    lifted: Boolean = false,
    extraMenu: MenuEntries = emptyList(),
) {
    EntryRow(
        track.title,
        if (track.looksDamaged) "May be damaged" else track.artist ?: "Unknown artist",
        onPlay,
        modifier,
        menu = extraMenu + listOf(
            "Play next" to { actions.playNext(listOf(track)) },
            "Add to queue" to { actions.addToQueue(listOf(track)) },
            "Add to playlist…" to { actions.addToPlaylist(listOf(track)) },
            "Go to album" to { actions.openAlbum(track.albumId) },
            "Go to artist" to { actions.openArtist(track.artist) },
        ),
        right = if (track.durationMs > 0) formatDuration(track.durationMs) else "-:--",
        selected = isCurrent,
        cover = if (number == null) track.cover else null,
        coverName = track.album ?: track.title,
        number = number,
        handle = handle,
        lifted = lifted,
    )
}
