package com.wondle.player.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wondle.player.data.Album
import com.wondle.player.data.Artist
import com.wondle.player.data.Folder
import com.wondle.player.data.ScanState
import com.wondle.player.data.SongSort
import com.wondle.player.data.SortField
import com.wondle.player.data.cover
import com.wondle.player.data.db.PlaylistSummary
import com.wondle.player.data.sectionLabel
import com.wondle.player.ui.countOf
import com.wondle.player.ui.pixel.Icon
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.TILE_COVER
import com.wondle.player.ui.pixel.TILE_HEIGHT
import com.wondle.player.ui.pixel.TILE_WIDTH
import com.wondle.player.ui.pixel.at
import com.wondle.player.ui.pixel.drawTile
import com.wondle.player.ui.pixel.pixelHeight
import com.wondle.player.ui.pixel.pixelSize
import com.wondle.player.ui.pixel.pixels
import com.wondle.player.ui.pixel.rememberSmallCover

@Composable
fun SongsTab(
    keys: LibraryKeys,
    state: LibraryUiState,
    playingTrackId: Long?,
    actions: SongActions,
    onSortChange: (SongSort) -> Unit,
    onRescan: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val sort = state.sort
    // Choosing the current order again turns it around.
    val sorting = SortField.entries.map { field ->
        val current = field == sort.field
        val mark = if (!current) "" else if (sort.descending) "  ▼" else "  ▲"
        "Sort by ${field.label.lowercase()}$mark" to {
            onSortChange(if (current) sort.copy(descending = !sort.descending) else SongSort(field, field == SortField.DateAdded))
        }
    }
    LibraryFrame(
        keys, "Songs",
        right = if (state.scan == ScanState.Scanning) "Scanning" else sort.field.label,
        menu = sorting + listOf("Scan again" to onRescan, "Settings" to onOpenSettings),
    ) { list ->
        val waiting = state.scan == ScanState.Scanning || state.scan == ScanState.NotScanned
        val failed = state.scan == ScanState.Failed
        when {
            state.loading || (state.songs.isEmpty() && state.hiddenCount == 0 && waiting) ->
                EmptyMessage(list, "Reading", "Looking for your music")

            state.songs.isEmpty() && state.hiddenCount > 0 -> EmptyMessage(
                list, "Every folder is off", "${countOf(state.hiddenCount, "song")} hidden. Turn a folder on to see its songs.",
                listOf("Choose folders" to onOpenSettings),
            )

            state.songs.isEmpty() -> EmptyMessage(
                list,
                if (failed) "Couldn't read your music" else "No music found",
                if (failed) "Android's list of music didn't answer. Try again in a moment."
                else "Copy songs to your phone, for example into the Music folder.",
                listOf("Scan again" to onRescan, "Settings" to onOpenSettings),
            )

            else -> {
                val listState = rememberLazyListState()
                // Saved, so that coming back to this tab doesn't count as a new order and scroll away.
                var shownSort by rememberSaveable { mutableStateOf(sort.toString()) }
                LaunchedEffect(sort) {
                    if (shownSort != sort.toString()) {
                        shownSort = sort.toString()
                        listState.scrollToItem(0)
                    }
                }
                LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
                    item(key = "shuffle") {
                        EntryRow(
                            "Shuffle all",
                            if (failed) "Couldn't look for new songs" else countOf(state.songs.size, "song"),
                            { actions.shuffle(state.songs) }, icon = Icon.Play,
                        )
                    }
                    itemsIndexed(state.songs, { _, song -> song.id }, { _, _ -> "song" }) { index, song ->
                        SongRow(song, song.id == playingTrackId, actions, { actions.play(state.songs, index) })
                    }
                }
                FastScroller(list, listState, state.songs.size + 1) { i ->
                    state.songs.getOrNull((i - 1).coerceAtLeast(0))?.let { sectionLabel(it, sort.field) }
                }
            }
        }
    }
}

@Composable
fun AlbumsTab(keys: LibraryKeys, albums: List<Album>, actions: SongActions) {
    LibraryFrame(keys, "Albums", countOf(albums.size, "album")) { list ->
        val unit = LocalGrid.current.unit
        val listState = rememberLazyListState()
        val rows = remember(albums) { albums.chunked(3) }
        LazyColumn(Modifier.at(unit, list), listState) {
            items(rows, key = { it.first().id }) { row ->
                Row(Modifier.pixelHeight(unit, TILE_HEIGHT + 2)) {
                    Box(Modifier.pixelSize(unit, 2, TILE_HEIGHT))
                    for (album in row) AlbumTile(album, actions)
                }
            }
        }
        FastScroller(list, listState, rows.size) { rows.getOrNull(it)?.first()?.title?.first()?.uppercase() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumTile(album: Album, actions: SongActions) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val title = album.title ?: "Unknown album"
    val cover = rememberSmallCover(album.tracks.first().cover, title, TILE_COVER)
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier
            .pixelSize(unit, TILE_WIDTH + 1, TILE_HEIGHT + 2)
            .semantics { contentDescription = "$title, ${album.artist ?: "unknown artist"}" }
            .combinedClickable(onLongClickLabel = "More options", onLongClick = { open = true }) { actions.openAlbum(album.id) }
            .pixels(unit) { drawTile(colors, cover, title) },
    ) { EntryMenu(open, { open = false }, groupMenu(album.tracks, actions)) }
}

@Composable
fun ArtistRow(artist: Artist, actions: SongActions) {
    val name = artist.name ?: "Unknown artist"
    EntryRow(
        name, "${countOf(artist.albumCount, "album")}, ${countOf(artist.tracks.size, "song")}",
        { actions.openArtist(artist.name) }, menu = groupMenu(artist.tracks, actions), cover = artist.tracks.last().cover,
    )
}

@Composable
fun AlbumRow(album: Album, actions: SongActions) {
    val title = album.title ?: "Unknown album"
    EntryRow(
        title, album.artist ?: "Unknown artist", { actions.openAlbum(album.id) },
        menu = groupMenu(album.tracks, actions), right = if (album.year > 0) "${album.year}" else "",
        cover = album.tracks.first().cover,
    )
}

@Composable
fun ArtistsTab(keys: LibraryKeys, artists: List<Artist>, actions: SongActions) {
    LibraryFrame(keys, "Artists", countOf(artists.size, "artist")) { list ->
        val listState = rememberLazyListState()
        LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
            items(artists, key = { it.name ?: "\u0000unknown" }) { ArtistRow(it, actions) }
        }
        FastScroller(list, listState, artists.size) { artists.getOrNull(it)?.name?.first()?.uppercase() }
    }
}

@Composable
fun FoldersTab(keys: LibraryKeys, folders: List<Folder>, actions: SongActions, onOpen: (Folder) -> Unit) {
    LibraryFrame(keys, "Folders", countOf(folders.size, "folder")) { list ->
        val listState = rememberLazyListState()
        LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
            items(folders, key = { it.path }) { folder ->
                val parent = folder.path.substringBeforeLast('/').removePrefix("/storage/emulated/0").removePrefix("/storage/")
                val songs = countOf(folder.tracks.size, "song")
                EntryRow(
                    folder.name, if (parent.isEmpty()) songs else "$songs, ${parent.trim('/')}", { onOpen(folder) },
                    menu = groupMenu(folder.tracks, actions), icon = Icon.Folders,
                )
            }
        }
        FastScroller(list, listState, folders.size) { null }
    }
}

@Composable
fun PlaylistsTab(
    keys: LibraryKeys,
    playlists: List<PlaylistSummary>,
    onOpen: (Long) -> Unit,
    onCreate: () -> Unit,
    onRename: (PlaylistSummary) -> Unit,
    onDelete: (PlaylistSummary) -> Unit,
) {
    LibraryFrame(keys, "Playlists", if (playlists.isEmpty()) "" else "${playlists.size}") { list ->
        val listState = rememberLazyListState()
        LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
            item(key = "new") { EntryRow("New playlist", "Give it a name, then add songs", onCreate, icon = Icon.Plus) }
            items(playlists, key = { it.playlist.id }) { entry ->
                EntryRow(
                    entry.playlist.name, countOf(entry.trackCount, "song"), { onOpen(entry.playlist.id) },
                    menu = listOf("Rename…" to { onRename(entry) }, "Delete…" to { onDelete(entry) }),
                    icon = Icon.Playlists,
                )
            }
        }
        FastScroller(list, listState, playlists.size + 1) { null }
    }
}
