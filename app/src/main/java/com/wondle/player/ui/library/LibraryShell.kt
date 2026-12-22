package com.wondle.player.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wondle.player.data.db.PlaylistSummary
import com.wondle.player.data.db.Track
import com.wondle.player.ui.eq.NameDialog

private fun tabRoute(tab: LibraryTab) = "tab/${tab.name}"

/**
 * Library navigation. The back stack is a list of text routes such as "album/42", so Android can
 * save it when it stops the app, and each route keeps its own scroll position.
 */
@Composable
fun LibraryShell(
    viewModel: LibraryViewModel,
    playingTrackId: Long?,
    baseActions: SongActions,
    onRescan: () -> Unit,
    onMessage: (String) -> Unit,
    miniPlayer: @Composable () -> Unit,
    onDownload: (() -> Unit)? = null,
    settings: @Composable (onBack: () -> Unit) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var stack by rememberSaveable { mutableStateOf(arrayListOf(tabRoute(LibraryTab.Songs))) }
    val holder = rememberSaveableStateHolder()
    val route = stack.last()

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

    if (route == "settings") {
        settings { back() }
    } else {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                holder.SaveableStateProvider(route) {
                    val argument = route.substringAfter('/', "")
                    when (route.substringBefore('/')) {
                        "tab" -> when (LibraryTab.valueOf(argument)) {
                            LibraryTab.Songs -> SongsTab(
                                state, playingTrackId, actions, viewModel::setSort, onRescan, { open("settings") },
                                onDownload,
                            )
                            LibraryTab.Albums -> AlbumsTab(state.albums) { actions.openAlbum(it.id) }
                            LibraryTab.Artists -> ArtistsTab(state.artists) { actions.openArtist(it.name) }
                            LibraryTab.Folders -> FoldersTab(state.folders) { open("folder/${it.path}") }
                            LibraryTab.Playlists -> PlaylistsTab(
                                playlists, { open("playlist/$it") }, { naming = emptyList() }, { renaming = it }, { deleting = it },
                            )
                        }

                        "album" -> state.albums.find { it.id.toString() == argument }
                            ?.let { AlbumScreen(it, playingTrackId, actions) } ?: Gone(state.loading)

                        "artist" -> {
                            val name = if ('/' in route) argument else null
                            state.artists.find { it.name.equals(name, ignoreCase = true) }?.let { artist ->
                                val albums = remember(artist, state.albums) {
                                    val ids = artist.tracks.mapTo(HashSet()) { it.albumId }
                                    state.albums.filter { it.id in ids }.sortedBy { it.year }
                                }
                                ArtistScreen(artist, albums, playingTrackId, actions)
                            } ?: Gone(state.loading)
                        }

                        "folder" -> state.folders.find { it.path == argument }
                            ?.let { FolderScreen(it.name, it.tracks, playingTrackId, actions) } ?: Gone(state.loading)

                        "playlist" -> {
                            val id = argument.toLong()
                            val tracks by remember(id) { viewModel.playlistTracks(id) }.collectAsStateWithLifecycle(null)
                            tracks?.let { loaded ->
                                PlaylistScreen(
                                    playlists.find { it.playlist.id == id }?.playlist?.name.orEmpty(),
                                    loaded, playingTrackId, actions, viewModel::removeFromPlaylist,
                                ) { item, after -> viewModel.moveInPlaylist(id, item, after) }
                            }
                        }

                        "search" -> {
                            val query by viewModel.query.collectAsStateWithLifecycle()
                            val results by viewModel.results.collectAsStateWithLifecycle()
                            SearchScreen(query, { viewModel.query.value = it }, results, playingTrackId, actions)
                        }
                    }
                }
            }
            miniPlayer()
            BottomTabs(
                selected = LibraryTab.entries.find { tabRoute(it) == route },
                onSelect = { stack = arrayListOf(tabRoute(it)) },
                onSearch = { open("search") },
            )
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
private fun Gone(loading: Boolean) {
    if (!loading) EmptyMessage("No longer here", "These songs were deleted, or their folder is turned off.")
}
