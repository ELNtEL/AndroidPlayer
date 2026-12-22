package com.wondle.player.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.wondle.player.R
import com.wondle.player.data.Album
import com.wondle.player.data.Artist
import com.wondle.player.data.SearchResults
import com.wondle.player.data.cover
import com.wondle.player.data.db.PlaylistSummary
import com.wondle.player.data.db.PlaylistTrack
import com.wondle.player.data.db.Track
import com.wondle.player.ui.CoverImage
import com.wondle.player.ui.countOf
import com.wondle.player.ui.formatDuration
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

fun summary(tracks: List<Track>): String =
    "${countOf(tracks.size, "song")}  ·  ${formatDuration(tracks.sumOf { it.durationMs })}"

@Composable
private fun PlayButtons(tracks: List<Track>, actions: SongActions) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button({ actions.play(tracks, 0) }, Modifier.height(48.dp), enabled = tracks.isNotEmpty()) {
            Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Play")
        }
        ShuffleButton { actions.shuffle(tracks) }
        Spacer(Modifier.weight(1f))
        OverflowMenu(
            "More options",
            listOf(
                "Play next" to { actions.playNext(tracks) },
                "Add to queue" to { actions.addToQueue(tracks) },
                "Add to playlist…" to { actions.addToPlaylist(tracks) },
            ),
        )
    }
}

@Composable
fun AlbumScreen(album: Album, playingTrackId: Long?, actions: SongActions) {
    val title = album.title ?: "Unknown album"
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "header") {
            Column {
                CoverImage(
                    album.tracks.first().cover, title,
                    Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 20.dp).fillMaxWidth(0.72f).aspectRatio(1f),
                    letterStyle = MaterialTheme.typography.displayMedium,
                )
                ScreenTitle(
                    title,
                    listOfNotNull(
                        album.artist ?: "Unknown artist", album.year.takeIf { it > 0 }?.toString(), summary(album.tracks),
                    ).joinToString("  ·  "),
                )
                PlayButtons(album.tracks, actions)
            }
        }
        itemsIndexed(album.tracks, { _, track -> track.id }) { i, track ->
            SongRow(
                track, track.id == playingTrackId, actions, { actions.play(album.tracks, i) },
                leading = {
                    Text(
                        if (track.trackNumber > 0) "${track.trackNumber}" else "–",
                        Modifier.width(28.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
    }
}

@Composable
fun ArtistScreen(artist: Artist, albums: List<Album>, playingTrackId: Long?, actions: SongActions) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topInset(), bottom = 12.dp)) {
        item(key = "header") {
            Column {
                ScreenTitle(artist.name ?: "Unknown artist", summary(artist.tracks))
                PlayButtons(artist.tracks, actions)
            }
        }
        items(albums, key = { "album${it.id}" }) { album -> AlbumRow(album) { actions.openAlbum(album.id) } }
        item(key = "songs") { SectionTitle("Songs") }
        itemsIndexed(artist.tracks, { _, track -> track.id }) { i, track ->
            SongRow(track, track.id == playingTrackId, actions, { actions.play(artist.tracks, i) })
        }
    }
}

@Composable
fun FolderScreen(name: String, tracks: List<Track>, playingTrackId: Long?, actions: SongActions) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topInset(), bottom = 12.dp)) {
        item(key = "header") {
            Column {
                ScreenTitle(name, summary(tracks))
                PlayButtons(tracks, actions)
            }
        }
        itemsIndexed(tracks, { _, track -> track.id }) { i, track ->
            SongRow(track, track.id == playingTrackId, actions, { actions.play(tracks, i) })
        }
    }
}

@Composable
fun PlaylistScreen(
    name: String,
    tracks: List<PlaylistTrack>,
    playingTrackId: Long?,
    actions: SongActions,
    onRemove: (itemId: Long) -> Unit,
    onMove: (itemId: Long, afterItemId: Long?) -> Unit,
) {
    var items by remember(tracks) { mutableStateOf(tracks) }
    val songs = remember(items) { items.map { it.track } }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        // The header takes the first place in the list.
        if (from.index > 0 && to.index > 0) items = items.toMutableList().apply { add(to.index - 1, removeAt(from.index - 1)) }
    }
    LazyColumn(Modifier.fillMaxSize(), listState, PaddingValues(top = topInset(), bottom = 12.dp)) {
        item(key = "header") {
            Column {
                ScreenTitle(name, if (songs.isEmpty()) "Empty. Add songs from any song's menu." else summary(songs))
                if (songs.isNotEmpty()) PlayButtons(songs, actions)
            }
        }
        itemsIndexed(items, { _, item -> item.itemId }) { i, item ->
            ReorderableItem(reorderState, key = item.itemId) { dragging ->
                SongRow(
                    item.track, item.track.id == playingTrackId, actions, { actions.play(songs, i) },
                    modifier = Modifier.background(
                        if (dragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background,
                    ),
                    leading = {
                        IconButton(
                            {},
                            Modifier.size(width = 32.dp, height = 48.dp).draggableHandle(
                                onDragStopped = {
                                    val at = items.indexOfFirst { it.itemId == item.itemId }
                                    if (at >= 0) onMove(item.itemId, items.getOrNull(at - 1)?.itemId)
                                },
                            ),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_drag), "Drag to reorder", Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    extraMenu = listOf("Remove from playlist" to { onRemove(item.itemId) }),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    results: SearchResults,
    playingTrackId: Long?,
    actions: SongActions,
) {
    val focus = remember { FocusRequester() }
    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Open the keyboard on arrival, but not when coming back from a result.
        if (!focusedOnce) focus.requestFocus()
        focusedOnce = true
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.weight(1f)) {
            when {
                results.query.isBlank() -> EmptyMessage("Search your music", "By song, artist or album. Accents don't matter.")
                results.isEmpty -> EmptyMessage("Nothing found", "No song, artist or album matches “${results.query.trim()}”.")
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
                    if (results.artists.isNotEmpty()) item(key = "artists") { SectionTitle("Artists") }
                    items(results.artists, key = { "artist ${it.name}" }) { artist ->
                        ArtistRow(artist) { actions.openArtist(artist.name) }
                    }
                    if (results.albums.isNotEmpty()) item(key = "albums") { SectionTitle("Albums") }
                    items(results.albums, key = { "album ${it.id}" }) { album ->
                        AlbumRow(album) { actions.openAlbum(album.id) }
                    }
                    if (results.songs.isNotEmpty()) item(key = "songs") { SectionTitle("Songs") }
                    itemsIndexed(results.songs, { _, track -> track.id }) { i, track ->
                        SongRow(track, track.id == playingTrackId, actions, { actions.play(results.songs, i) })
                    }
                }
            }
        }
        // The field is at the bottom, next to the keyboard and the thumb.
        OutlinedTextField(
            query, onQueryChange,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
            placeholder = { Text("Songs, artists, albums") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(22.dp)) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton({ onQueryChange("") }) { Icon(painterResource(R.drawable.ic_close), "Clear", Modifier.size(20.dp)) }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
    }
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
