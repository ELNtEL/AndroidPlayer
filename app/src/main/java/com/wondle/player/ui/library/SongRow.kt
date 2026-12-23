package com.wondle.player.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wondle.player.data.Cover
import com.wondle.player.data.cover
import com.wondle.player.data.db.Track
import com.wondle.player.ui.formatDuration
import com.wondle.player.ui.pixel.CoverPicture
import com.wondle.player.ui.pixel.Icon
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.mix
import com.wondle.player.ui.pixel.pixelSize
import com.wondle.player.ui.pixel.pixels
import com.wondle.player.ui.theme.ListText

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

/**
 * One entry in a list. Holding it opens its [menu]. Names get as many lines as they need.
 * With [wide], it has the shape of a video, a sharp picture, and [right] in its corner.
 */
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
    wide: Boolean = false,
    description: String = "$title, $subtitle",
) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val front = Color(if (selected) colors.lcd else colors.lcdInk)
    val quiet = Color(if (selected) mix(colors.lcd, colors.lcdInk, 0.12f) else mix(colors.lcdInk, colors.lcd, 0.16f))
    val back = if (selected) Color(colors.lcdInk) else if (lifted) Color(colors.lcdDim) else Color.Transparent
    var open by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxWidth()
            .background(back)
            .semantics { contentDescription = description }
            .combinedClickable(
                onLongClickLabel = if (menu.isEmpty()) null else "More options",
                onLongClick = if (menu.isEmpty()) null else ({ open = true }),
                onClick = onClick,
            ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clearAndSetSemantics { } // The words above say it all.
                .padding(start = 8.dp, top = 6.dp, end = with(LocalDensity.current) { ((if (handle != null) 15 else 8) * unit).toDp() }, bottom = 6.dp),
            Arrangement.spacedBy(10.dp),
            if (wide) Alignment.Top else Alignment.CenterVertically,
        ) {
            when {
                wide -> Box(Modifier.size(104.dp, 58.5.dp)) {
                    CoverPicture(cover, coverName, Modifier.fillMaxSize(), 104.dp, sharp = true)
                    if (right.isNotEmpty()) {
                        Text(
                            right,
                            Modifier.align(Alignment.BottomEnd).padding(3.dp).background(Color(colors.lcdInk)).padding(horizontal = 4.dp),
                            Color(colors.lcd), style = ListText.small,
                        )
                    }
                }
                cover != null -> CoverPicture(cover, coverName, Modifier.size(48.dp))
                icon != null -> Box(Modifier.size(48.dp), Alignment.Center) {
                    Box(Modifier.pixelSize(unit, icon.width, icon.height).pixels(unit) { icon(icon, 0, 0, front.toArgb()) })
                }
                number != null -> Box(Modifier.width(30.dp), Alignment.Center) {
                    Text(number, color = quiet, style = ListText.title, maxLines = 1)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = front, style = ListText.title, maxLines = 5, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = quiet, style = ListText.detail, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (right.isNotEmpty() && !wide) Text(right, color = quiet, style = ListText.detail, maxLines = 1)
        }
        if (handle != null) {
            Box(
                handle
                    .align(Alignment.CenterEnd)
                    .pixelSize(unit, 16, 17)
                    .semantics { contentDescription = "Drag to move $title" },
                Alignment.Center,
            ) {
                Box(Modifier.pixelSize(unit, Icon.Drag.width, Icon.Drag.height).pixels(unit) { icon(Icon.Drag, 0, 0, front.toArgb()) })
            }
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
