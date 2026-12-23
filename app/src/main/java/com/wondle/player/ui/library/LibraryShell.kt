package com.wondle.player.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wondle.player.data.db.PlaylistSummary
import com.wondle.player.data.db.Track
import com.wondle.player.ui.edition.edition
import com.wondle.player.ui.eq.NameDialog
import com.wondle.player.ui.player.PlayerUiState
import com.wondle.player.ui.youtube.OnlineActions
import com.wondle.player.ui.youtube.YouTubeScreen
import com.wondle.player.ui.youtube.YouTubeViewModel

private fun tabRoute(tab: LibraryTab) = "tab/${tab.name}"

/**
 * Library navigation. The back stack is a list of text routes such as "album/42", so Android can
 * save it when it stops the app, and each route keeps its own scroll position.
 */
@Composable
fun LibraryShell(
    viewModel: LibraryViewModel,
    playing: PlayerUiState,
    position: () -> Long,
    baseActions: SongActions,
    onRescan: () -> Unit,
    onMessage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlayer: () -> Unit = {},
    onTogglePlay: () -> Unit = {},
    youTubeViewModel: YouTubeViewModel? = null, // Null in tests of the library alone
    onlineActions: OnlineActions = OnlineActions(),
    downloading: Set<String> = emptySet(), // Video IDs
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var stack by rememberSaveable { mutableStateOf(arrayListOf(tabRoute(LibraryTab.Songs))) }
    val holder = rememberSaveableStateHolder()
    val route = stack.last()
    val playingTrackId = playing.current?.cover?.trackId?.takeIf { it >= 0 }

    fun open(next: String) {
        if (next != route) stack = ArrayList(stack - next + next)
    }
    fun back() {
        holder.removeState(route)
        stack = ArrayList(stack.dropLast(1).ifEmpty { listOf(tabRoute(LibraryTab.Songs)) })
    }
    BackHandler(stack.size > 1 || route != tabRoute(LibraryTab.Songs)) { back() }

    var adding by remember { mutableStateOf<List<Track>?>(null) }
    var naming by remember { mutableStateOf<List<Track>?>(null) } // Songs for the new playlist
    var renaming by remember { mutableStateOf<PlaylistSummary?>(null) }
    var deleting by remember { mutableStateOf<PlaylistSummary?>(null) }

    val actions = remember(baseActions, route) {
        SongActions(
            baseActions.play, baseActions.shuffle, baseActions.playNext, baseActions.addToQueue,
            addToPlaylist = { adding = it },
            openAlbum = { open("album/$it") },
            openArtist = { open(if (it == null) "artist" else "artist/$it") },
        )
    }

    val keys = LibraryKeys(
        // Inside an album or artist, the key of the tab it was opened from stays down.
        tab = LibraryTab.entries.find { tabRoute(it) == stack.first() }.takeIf { route != "search" && route != "youtube" },
        onTab = { stack = arrayListOf(tabRoute(it)) },
        onSearch = { open("search") },
        onYouTube = { open("youtube") },
        youTube = route == "youtube",
        playing = playing,
        position = position,
        onOpenPlayer = onOpenPlayer,
        onTogglePlay = onTogglePlay,
    )

    holder.SaveableStateProvider(route) {
        val argument = route.substringAfter('/', "")
        when (route.substringBefore('/')) {
            "tab" -> when (LibraryTab.valueOf(argument)) {
                LibraryTab.Songs -> SongsTab(
                    keys, state, playingTrackId, actions, viewModel::setSort, onRescan, onOpenSettings,
                )
                LibraryTab.Albums -> AlbumsTab(keys, state.albums, actions)
                LibraryTab.Artists -> ArtistsTab(keys, state.artists, actions)
                LibraryTab.Folders -> FoldersTab(keys, state.folders, actions) { open("folder/${it.path}") }
                LibraryTab.Playlists -> PlaylistsTab(
                    keys, playlists, { open("playlist/$it") }, { naming = emptyList() }, { renaming = it }, { deleting = it }, { open("page") },
                )
            }

            "album" -> state.albums.find { it.id.toString() == argument }
                ?.let { AlbumScreen(keys, it, playingTrackId, actions, ::back) } ?: Gone(keys, state.loading, ::back)

            "artist" -> {
                val name = if ('/' in route) argument else null
                state.artists.find { it.name.equals(name, ignoreCase = true) }?.let { artist ->
                    val albums = remember(artist, state.albums) {
                        val ids = artist.tracks.mapTo(HashSet()) { it.albumId }
                        state.albums.filter { it.id in ids }.sortedBy { it.year }
                    }
                    ArtistScreen(keys, artist, albums, playingTrackId, actions, ::back)
                } ?: Gone(keys, state.loading, ::back)
            }

            "folder" -> state.folders.find { it.path == argument }
                ?.let { FolderScreen(keys, it.name, it.tracks, playingTrackId, actions, ::back) }
                ?: Gone(keys, state.loading, ::back)

            "playlist" -> {
                val id = argument.toLong()
                val tracks by remember(id) { viewModel.playlistTracks(id) }.collectAsStateWithLifecycle(null)
                PlaylistScreen(
                    keys, playlists.find { it.playlist.id == id }?.playlist?.name.orEmpty(),
                    tracks.orEmpty(), playingTrackId, actions, viewModel::removeFromPlaylist,
                    { item, after -> viewModel.moveInPlaylist(id, item, after) }, ::back,
                )
            }

            "search" -> {
                val query by viewModel.query.collectAsStateWithLifecycle()
                val results by viewModel.results.collectAsStateWithLifecycle()
                SearchScreen(keys, query, { viewModel.query.value = it }, results, playingTrackId, actions, ::back)
            }

            "page" -> if (youTubeViewModel != null) {
                val saved by youTubeViewModel.saved.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { youTubeViewModel.warmUp() }
                edition.Page(keys, saved, downloading, actions, onlineActions, ::back)
            }

            "youtube" -> if (youTubeViewModel != null) {
                val query by youTubeViewModel.query.collectAsStateWithLifecycle()
                val search by youTubeViewModel.search.collectAsStateWithLifecycle()
                val saved by youTubeViewModel.saved.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { youTubeViewModel.warmUp() }
                YouTubeScreen(
                    keys, query, { youTubeViewModel.query.value = it }, youTubeViewModel::search, search, saved, downloading.size,
                    actions, onlineActions, ::back,
                )
            }
        }
    }

    adding?.let { songs ->
        PlaylistPicker(
            playlists,
            onPick = {
                viewModel.addToPlaylist(it.playlist.id, songs)
                onMessage("Added to ${it.playlist.name}")
                adding = null
            },
            onCreate = {
                naming = songs
                adding = null
            },
            onDismiss = { adding = null },
        )
    }
    naming?.let { songs ->
        NameDialog("New playlist", "", "Create", { naming = null }) {
            viewModel.createPlaylist(it, songs)
            naming = null
        }
    }
    renaming?.let { entry ->
        NameDialog("Rename playlist", entry.playlist.name, "Rename", { renaming = null }) {
            viewModel.renamePlaylist(entry.playlist.id, it)
            renaming = null
        }
    }
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${entry.playlist.name}”?") },
            text = { Text("This removes the playlist only. Your music files stay on the phone.") },
            confirmButton = {
                TextButton({
                    viewModel.deletePlaylist(entry.playlist.id)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Gone(keys: LibraryKeys, loading: Boolean, onBack: () -> Unit) {
    LibraryFrame(keys, "Library", onBack = onBack) { space ->
        if (!loading) EmptyMessage(space.area, "No longer here", "These songs were deleted, or their folder is turned off")
    }
}
