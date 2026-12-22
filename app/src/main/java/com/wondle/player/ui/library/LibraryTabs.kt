package com.wondle.player.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wondle.player.R
import com.wondle.player.data.Album
import com.wondle.player.data.Artist
import com.wondle.player.data.Folder
import com.wondle.player.data.ScanState
import com.wondle.player.data.SongSort
import com.wondle.player.data.SortField
import com.wondle.player.data.cover
import com.wondle.player.data.db.PlaylistSummary
import com.wondle.player.data.sectionLabel
import com.wondle.player.ui.CoverImage
import com.wondle.player.ui.countOf

enum class LibraryTab(val label: String) {
    Songs("Songs"), Albums("Albums"), Artists("Artists"), Folders("Folders"), Playlists("Playlists")
}

@Composable
fun topInset() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

/** Tabs sit at the bottom, within reach of a thumb. */
@Composable
fun BottomTabs(selected: LibraryTab?, onSelect: (LibraryTab) -> Unit, onSearch: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                LibraryTab.entries.forEach { tab ->
                    val isSelected = tab == selected
                    Box(
                        Modifier
                            .height(48.dp)
                            .selectable(isSelected, role = Role.Tab) { onSelect(tab) }
                            .padding(horizontal = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            IconButton(onSearch, Modifier.size(44.dp)) { Icon(painterResource(R.drawable.ic_search), "Search", Modifier.size(22.dp)) }
        }
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String, isError: Boolean = false, trailing: @Composable () -> Unit = {}) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, Modifier.weight(1f), style = MaterialTheme.typography.displayMedium,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            trailing()
        }
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ShuffleButton(onClick: () -> Unit) {
    FilledTonalButton(onClick, Modifier.height(48.dp)) {
        Icon(painterResource(R.drawable.ic_shuffle), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Shuffle")
    }
}

@Composable
fun SongsTab(
    state: LibraryUiState,
    playingTrackId: Long?,
    actions: SongActions,
    onSortChange: (SongSort) -> Unit,
    onRescan: () -> Unit,
    onOpenSettings: () -> Unit,
    onDownload: (() -> Unit)? = null, // Null where downloading isn't possible.
) {
    val waiting = state.scan == ScanState.Scanning || state.scan == ScanState.NotScanned
    when {
        state.loading || (state.songs.isEmpty() && state.hiddenCount == 0 && waiting) ->
            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }

        state.songs.isEmpty() -> EmptyLibrary(state, onRescan, onOpenSettings, onDownload)
        else -> SongList(state, playingTrackId, actions, onSortChange, onOpenSettings, onDownload)
    }
}

@Composable
private fun SongList(
    state: LibraryUiState,
    playingTrackId: Long?,
    actions: SongActions,
    onSortChange: (SongSort) -> Unit,
    onOpenSettings: () -> Unit,
    onDownload: (() -> Unit)?,
) {
    val listState = rememberLazyListState()
    // Saved, so that coming back to this tab doesn't count as a new sort order and scroll away.
    var shownSort by rememberSaveable { mutableStateOf(state.sort.toString()) }
    LaunchedEffect(state.sort) {
        if (shownSort != state.sort.toString()) {
            shownSort = state.sort.toString()
            listState.scrollToItem(0)
        }
    }
    val top = topInset()
    Box(Modifier.fillMaxSize()) {
        // LazyColumn only builds the rows on screen, like a virtualised list on the web.
        LazyColumn(Modifier.fillMaxSize(), listState, PaddingValues(top = top, bottom = 12.dp)) {
            item(key = "header", contentType = "header") {
                Column {
                    val failed = state.scan == ScanState.Failed
                    ScreenTitle(
                        "Songs",
                        if (failed) "Couldn't refresh. Showing the last scan." else countOf(state.songs.size, "song"),
                        isError = failed,
                    ) { ShuffleButton { actions.shuffle(state.songs) } }
                    Row(Modifier.padding(start = 8.dp, end = 20.dp)) {
                        SortButton(state.sort, onSortChange)
                        Spacer(Modifier.weight(1f))
                        if (onDownload != null) {
                            IconButton(onDownload, Modifier.size(48.dp)) {
                                Icon(painterResource(R.drawable.ic_download), "Add from YouTube", Modifier.size(22.dp))
                            }
                        }
                        IconButton(onOpenSettings, Modifier.size(48.dp)) {
                            Icon(painterResource(R.drawable.ic_settings), "Settings", Modifier.size(22.dp))
                        }
                    }
                    Box(Modifier.height(6.dp)) {
                        if (state.scan == ScanState.Scanning) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                    }
                }
            }
            itemsIndexed(state.songs, { _, song -> song.id }, { _, _ -> "song" }) { index, song ->
                SongRow(song, song.id == playingTrackId, actions, { actions.play(state.songs, index) })
            }
        }
        FastScroller(
            listState = listState,
            itemCount = state.songs.size + 1,
            label = { i -> state.songs.getOrNull((i - 1).coerceAtLeast(0))?.let { sectionLabel(it, state.sort.field) } },
            modifier = Modifier.align(Alignment.CenterEnd).padding(top = top),
        )
    }
}

@Composable
private fun SortButton(sort: SongSort, onSortChange: (SongSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }, Modifier.height(48.dp)) {
            Icon(painterResource(R.drawable.ic_sort), "Sort by", Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(sort.field.label)
            Spacer(Modifier.width(4.dp))
            DirectionIcon(sort.descending)
        }
        DropdownMenu(open, { open = false }) {
            SortField.entries.forEach { field ->
                val selected = field == sort.field
                DropdownMenuItem(
                    text = {
                        Text(
                            field.label,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    trailingIcon = { if (selected) DirectionIcon(sort.descending) },
                    // Choosing the current field again flips its direction.
                    onClick = {
                        open = false
                        onSortChange(
                            if (selected) sort.copy(descending = !sort.descending)
                            else SongSort(field, descending = field == SortField.DateAdded),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun DirectionIcon(descending: Boolean) {
    Icon(
        painterResource(if (descending) R.drawable.ic_down else R.drawable.ic_up),
        if (descending) "descending" else "ascending",
        Modifier.size(16.dp),
    )
}

@Composable
private fun EmptyLibrary(
    state: LibraryUiState,
    onRescan: () -> Unit,
    onOpenSettings: () -> Unit,
    onDownload: (() -> Unit)?,
) {
    val allHidden = state.hiddenCount > 0
    EmptyMessage(
        when {
            allHidden -> "Every folder is off"
            state.scan == ScanState.Failed -> "Couldn't read your music"
            else -> "No music found"
        },
        when {
            allHidden -> "${countOf(state.hiddenCount, "song")} hidden. Turn a folder on to see its songs."
            state.scan == ScanState.Failed -> "Android's media index didn't respond. Try again in a moment."
            else -> "Copy audio files to your phone, for example into the Music folder, then scan again."
        },
    ) {
        if (allHidden) {
            Button(onOpenSettings) { Text("Choose folders") }
        } else {
            Button(onRescan) { Text("Scan again") }
            if (onDownload != null) TextButton(onDownload) { Text("Add from YouTube") }
            TextButton(onOpenSettings) { Text("Settings") }
        }
    }
}

@Composable
fun EmptyMessage(title: String, detail: String, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(detail, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        action()
    }
}

@Composable
fun AlbumsTab(albums: List<Album>, onOpen: (Album) -> Unit) {
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = topInset(), bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 28.dp)) {
                Text("Albums", style = MaterialTheme.typography.displayMedium)
                Text(
                    countOf(albums.size, "album"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(albums, key = { it.id }) { AlbumTile(it) { onOpen(it) } }
    }
}

@Composable
private fun AlbumTile(album: Album, onClick: () -> Unit) {
    val title = album.title ?: "Unknown album"
    Column(Modifier.clickable(onClick = onClick)) {
        CoverImage(
            album.tracks.first().cover, title, Modifier.fillMaxWidth().aspectRatio(1f),
            letterStyle = MaterialTheme.typography.displayMedium,
        )
        Text(
            title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            album.artist ?: "Unknown artist",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A row with an image or icon, two lines of text and an optional menu. */
@Composable
fun EntryRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menu: List<Pair<String, () -> Unit>> = emptyList(),
    leading: @Composable () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (menu.isNotEmpty()) OverflowMenu("More options for $title", menu)
    }
}

@Composable
fun ArtistRow(artist: Artist, onClick: () -> Unit) {
    val name = artist.name ?: "Unknown artist"
    EntryRow(name, "${countOf(artist.albumCount, "album")}  ·  ${countOf(artist.tracks.size, "song")}", onClick) {
        CoverImage(artist.tracks.last().cover, name, Modifier.size(50.dp), shape = CircleShape)
    }
}

@Composable
fun AlbumRow(album: Album, onClick: () -> Unit) {
    val title = album.title ?: "Unknown album"
    EntryRow(title, album.artist ?: "Unknown artist", onClick) {
        CoverImage(album.tracks.first().cover, title, Modifier.size(50.dp))
    }
}

@Composable
fun ArtistsTab(artists: List<Artist>, onOpen: (Artist) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topInset(), bottom = 12.dp)) {
        item(key = "header") { ScreenTitle("Artists", countOf(artists.size, "artist")) }
        items(artists, key = { it.name ?: "\u0000unknown" }) { ArtistRow(it) { onOpen(it) } }
    }
}

@Composable
fun FoldersTab(folders: List<Folder>, onOpen: (Folder) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topInset(), bottom = 12.dp)) {
        item(key = "header") { ScreenTitle("Folders", countOf(folders.size, "folder")) }
        items(folders, key = { it.path }) { folder ->
            val parent = folder.path.substringBeforeLast('/').removePrefix("/storage/emulated/0").removePrefix("/storage/")
            val songs = countOf(folder.tracks.size, "song")
            EntryRow(folder.name, if (parent.isEmpty()) songs else "$songs  ·  ${parent.trim('/')}", { onOpen(folder) }) {
                Icon(
                    painterResource(R.drawable.ic_folder), null, Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun PlaylistsTab(
    playlists: List<PlaylistSummary>,
    onOpen: (Long) -> Unit,
    onCreate: () -> Unit,
    onRename: (PlaylistSummary) -> Unit,
    onDelete: (PlaylistSummary) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topInset(), bottom = 12.dp)) {
        item(key = "header") {
            ScreenTitle("Playlists", if (playlists.isEmpty()) "None yet" else countOf(playlists.size, "playlist")) {
                FilledTonalButton(onCreate, Modifier.height(48.dp)) {
                    Icon(painterResource(R.drawable.ic_add), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New")
                }
            }
        }
        items(playlists, key = { it.playlist.id }) { entry ->
            EntryRow(
                entry.playlist.name,
                countOf(entry.trackCount, "song"),
                { onOpen(entry.playlist.id) },
                menu = listOf("Rename…" to { onRename(entry) }, "Delete…" to { onDelete(entry) }),
            ) {
                Icon(
                    painterResource(R.drawable.ic_queue), null, Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
