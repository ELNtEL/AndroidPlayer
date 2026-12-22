package com.wondle.player.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.wondle.player.data.Album
import com.wondle.player.data.Artist
import com.wondle.player.data.SearchResults
import com.wondle.player.data.cover
import com.wondle.player.data.db.PlaylistSummary
import com.wondle.player.data.db.PlaylistTrack
import com.wondle.player.data.db.Track
import com.wondle.player.ui.countOf
import com.wondle.player.ui.formatDuration
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.Icon
import com.wondle.player.ui.pixel.KEY_HEIGHT
import com.wondle.player.ui.pixel.KeyBox
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.PixelFont
import com.wondle.player.ui.pixel.TILE_COVER
import com.wondle.player.ui.pixel.WHITE
import com.wondle.player.ui.pixel.at
import com.wondle.player.ui.pixel.mix
import com.wondle.player.ui.pixel.pixelHeight
import com.wondle.player.ui.pixel.pixelSize
import com.wondle.player.ui.pixel.pixels
import com.wondle.player.ui.pixel.rememberSmallCover
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

fun summary(tracks: List<Track>): String =
    "${countOf(tracks.size, "song")}, ${formatDuration(tracks.sumOf { it.durationMs })}"

/** What can be done with a whole album, artist or folder. */
fun groupMenu(tracks: List<Track>, actions: SongActions): MenuEntries = listOf(
    "Play" to { actions.play(tracks, 0) },
    "Shuffle" to { actions.shuffle(tracks) },
    "Play next" to { actions.playNext(tracks) },
    "Add to queue" to { actions.addToQueue(tracks) },
    "Add to playlist…" to { actions.addToPlaylist(tracks) },
)

/** What these songs are, and keys to play them. It scrolls away with the list. */
@Composable
private fun GroupTop(title: String, lines: List<String>, tracks: List<Track>, actions: SongActions, withCover: Boolean) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val cover = if (withCover) rememberSmallCover(tracks.firstOrNull()?.cover, title, TILE_COVER) else null
    val textHeight = if (withCover) TILE_COVER + 6 else 10 + lines.size * 8
    Box(
        Modifier
            .pixelHeight(unit, textHeight)
            .semantics { contentDescription = (listOf(title) + lines).joinToString() }
            .pixels(unit) {
                val x = if (withCover) TILE_COVER + 8 else 4
                if (withCover) rect(3, 2, TILE_COVER + 2, TILE_COVER + 2, colors.lcdInk)
                if (cover != null) image(cover, 4, 3)
                text(title, x, 3, colors.lcdInk, PixelFont.Big, maxWidth = width - x - 9)
                lines.forEachIndexed { i, line -> text(line, x, 13 + i * 7, colors.lcdInk, maxWidth = width - x - 9) }
            },
    )
    if (tracks.isEmpty()) return
    Row(Modifier.pixelHeight(unit, KEY_HEIGHT + 4)) {
        Box(Modifier.pixelSize(unit, 4, 1))
        KeyBox("Play all", { actions.play(tracks, 0) }, Modifier.pixelSize(unit, 32, KEY_HEIGHT), KeyStyle.Main, "PLAY")
        Box(Modifier.pixelSize(unit, 2, 1))
        KeyBox("Shuffle", { actions.shuffle(tracks) }, Modifier.pixelSize(unit, 38, KEY_HEIGHT), KeyStyle.Cream, "SHUFFLE")
        Box(Modifier.pixelSize(unit, 2, 1))
        var open by remember { mutableStateOf(false) }
        Box(Modifier.pixelSize(unit, 22, KEY_HEIGHT)) {
            KeyBox("More options", { open = true }, Modifier.pixelSize(unit, 22, KEY_HEIGHT), icon = Icon.More)
            EntryMenu(open, { open = false }, groupMenu(tracks, actions).drop(2))
        }
    }
}

@Composable
fun AlbumScreen(keys: LibraryKeys, album: Album, playingTrackId: Long?, actions: SongActions, onBack: () -> Unit) {
    val title = album.title ?: "Unknown album"
    LibraryFrame(keys, "Album", onBack = onBack) { list ->
        val listState = rememberLazyListState()
        LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
            item(key = "top") {
                Column {
                    GroupTop(
                        title,
                        listOfNotNull(album.artist ?: "Unknown artist", album.year.takeIf { it > 0 }?.toString()) + summary(album.tracks),
                        album.tracks, actions, withCover = true,
                    )
                }
            }
            itemsIndexed(album.tracks, { _, track -> track.id }) { i, track ->
                SongRow(
                    track, track.id == playingTrackId, actions, { actions.play(album.tracks, i) },
                    number = if (track.trackNumber > 0) "${track.trackNumber}" else "-",
                )
            }
        }
        FastScroller(list, listState, album.tracks.size + 1) { null }
    }
}

@Composable
fun ArtistScreen(
    keys: LibraryKeys, artist: Artist, albums: List<Album>, playingTrackId: Long?, actions: SongActions, onBack: () -> Unit,
) {
    LibraryFrame(keys, "Artist", onBack = onBack) { list ->
        val listState = rememberLazyListState()
        LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
            item(key = "top") {
                Column { GroupTop(artist.name ?: "Unknown artist", listOf(summary(artist.tracks)), artist.tracks, actions, false) }
            }
            items(albums, key = { "album${it.id}" }) { AlbumRow(it, actions) }
            item(key = "songs") { SectionTitle("Songs") }
            itemsIndexed(artist.tracks, { _, track -> track.id }) { i, track ->
                SongRow(track, track.id == playingTrackId, actions, { actions.play(artist.tracks, i) })
            }
        }
        FastScroller(list, listState, albums.size + artist.tracks.size + 2) { null }
    }
}

@Composable
fun FolderScreen(
    keys: LibraryKeys, name: String, tracks: List<Track>, playingTrackId: Long?, actions: SongActions, onBack: () -> Unit,
) {
    LibraryFrame(keys, "Folder", onBack = onBack) { list ->
        val listState = rememberLazyListState()
        LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
            item(key = "top") { Column { GroupTop(name, listOf(summary(tracks)), tracks, actions, false) } }
            itemsIndexed(tracks, { _, track -> track.id }) { i, track ->
                SongRow(track, track.id == playingTrackId, actions, { actions.play(tracks, i) })
            }
        }
        FastScroller(list, listState, tracks.size + 1) { null }
    }
}

@Composable
fun PlaylistScreen(
    keys: LibraryKeys,
    name: String,
    tracks: List<PlaylistTrack>,
    playingTrackId: Long?,
    actions: SongActions,
    onRemove: (itemId: Long) -> Unit,
    onMove: (itemId: Long, afterItemId: Long?) -> Unit,
    onBack: () -> Unit,
) {
    var items by remember(tracks) { mutableStateOf(tracks) }
    val songs = remember(items) { items.map { it.track } }
    LibraryFrame(keys, "Playlist", onBack = onBack) { list ->
        val listState = rememberLazyListState()
        val reorderState = rememberReorderableLazyListState(listState) { from, to ->
            // The top takes the first place in the list.
            if (from.index > 0 && to.index > 0) items = items.toMutableList().apply { add(to.index - 1, removeAt(from.index - 1)) }
        }
        LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
            item(key = "top") {
                val lines = if (songs.isEmpty()) listOf("Hold a song in the", "library to add it") else listOf(summary(songs))
                Column { GroupTop(name, lines, songs, actions, false) }
            }
            itemsIndexed(items, { _, item -> item.itemId }) { i, item ->
                ReorderableItem(reorderState, key = item.itemId) { dragging ->
                    SongRow(
                        item.track, item.track.id == playingTrackId, actions, { actions.play(songs, i) },
                        handle = Modifier.draggableHandle(
                            onDragStopped = {
                                val at = items.indexOfFirst { it.itemId == item.itemId }
                                if (at >= 0) onMove(item.itemId, items.getOrNull(at - 1)?.itemId)
                            },
                        ),
                        lifted = dragging,
                        extraMenu = listOf("Remove from playlist" to { onRemove(item.itemId) }),
                    )
                }
            }
        }
    }
}

const val FIELD_HEIGHT = 17

/** What is left of a list below its search field. The keyboard covers its lower part, so it ends above that. */
@Composable
fun belowField(whole: Area): Area {
    val grid = LocalGrid.current
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    val bottom = minOf(whole.bottom, if (keyboard > 0) grid.rows - keyboard / grid.unit - 2 else whole.bottom)
    return Area(whole.x, whole.y + FIELD_HEIGHT, whole.width, (bottom - whole.y - FIELD_HEIGHT).coerceAtLeast(20))
}

@Composable
fun SearchScreen(
    keys: LibraryKeys,
    query: String,
    onQueryChange: (String) -> Unit,
    results: SearchResults,
    playingTrackId: Long?,
    actions: SongActions,
    onBack: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Open the keyboard on arrival, but not when coming back from a result.
        if (!focusedOnce) focus.requestFocus()
        focusedOnce = true
    }
    LibraryFrame(
        keys, "Find", if (query.isEmpty()) "" else "Clear",
        onHeaderEnd = if (query.isEmpty()) null else ({ onQueryChange("") }), onBack = onBack,
    ) { whole ->
        val grid = LocalGrid.current
        SearchField(query, onQueryChange, Area(whole.x, whole.y, whole.width, FIELD_HEIGHT), Modifier.focusRequester(focus))
        val list = belowField(whole)
        when {
            results.query.isBlank() -> EmptyMessage(list, "Find music", "By song, artist or album")
            results.isEmpty -> EmptyMessage(list, "Nothing found", "No song, artist or album has this name")
            else -> LazyColumn(Modifier.at(grid.unit, list)) {
                if (results.artists.isNotEmpty()) item(key = "artists") { SectionTitle("Artists") }
                items(results.artists, key = { "artist ${it.name}" }) { ArtistRow(it, actions) }
                if (results.albums.isNotEmpty()) item(key = "albums") { SectionTitle("Albums") }
                items(results.albums, key = { "album ${it.id}" }) { AlbumRow(it, actions) }
                if (results.songs.isNotEmpty()) item(key = "songs") { SectionTitle("Songs") }
                itemsIndexed(results.songs, { _, track -> track.id }) { i, track ->
                    SongRow(track, track.id == playingTrackId, actions, { actions.play(results.songs, i) })
                }
            }
        }
    }
}

/** Typing uses the phone's own letters, so the cursor and selecting text work as usual. */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    at: Area,
    modifier: Modifier,
    label: String = "Songs, artists, albums",
    onSearch: (() -> Unit)? = null,
) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val ink = Color(colors.lcdInk)
    val size = with(LocalDensity.current) { (8 * unit).toSp() }
    BasicTextField(
        query, { onQueryChange(it.take(200)) },
        modifier.at(unit, at).semantics { contentDescription = label },
        singleLine = true,
        textStyle = TextStyle(ink, size, FontWeight.Bold, fontFamily = FontFamily.Monospace),
        cursorBrush = SolidColor(ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = onSearch?.let { search -> { search() } }),
        decorationBox = { field ->
            Row(
                Modifier.pixels(unit) {
                    box(2, 1, width - 4, height - 2, colors.lcdInk, 1)
                    box(3, 2, width - 6, height - 4, mix(colors.lcd, WHITE, 0.35f), 1)
                    icon(Icon.Find, 5, 4, colors.lcdInk)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.pixelSize(unit, 17, 1))
                Box(Modifier.pixelSize(unit, at.width - 22, 12), Alignment.CenterStart) { field() }
            }
        },
    )
}

@Composable
fun PlaylistPicker(playlists: List<PlaylistSummary>, onPick: (PlaylistSummary) -> Unit, onCreate: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(playlists, key = { it.playlist.id }) { entry ->
                    TextButton({ onPick(entry) }, Modifier.fillMaxWidth()) { Text(entry.playlist.name, Modifier.fillMaxWidth()) }
                }
                item { TextButton(onCreate, Modifier.fillMaxWidth()) { Text("New playlist…", Modifier.fillMaxWidth()) } }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
