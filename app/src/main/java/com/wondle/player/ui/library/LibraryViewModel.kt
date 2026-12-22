package com.wondle.player.ui.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wondle.player.data.Album
import com.wondle.player.data.Artist
import com.wondle.player.data.Folder
import com.wondle.player.data.FolderRules
import com.wondle.player.data.LibraryIndex
import com.wondle.player.data.LibraryRepository
import com.wondle.player.data.PlaylistRepository
import com.wondle.player.data.ScanState
import com.wondle.player.data.SearchResults
import com.wondle.player.data.SongSort
import com.wondle.player.data.db.PlaylistSummary
import com.wondle.player.data.db.PlaylistTrack
import com.wondle.player.data.db.Track
import com.wondle.player.data.settings.SettingsRepository
import com.wondle.player.data.sortSongs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class LibraryUiState(
    val loading: Boolean = true,
    val songs: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val folders: List<Folder> = emptyList(),
    /** Songs left out because their folder is switched off. */
    val hiddenCount: Int = 0,
    val sort: SongSort = SongSort(),
    val scan: ScanState = ScanState.NotScanned,
)

fun visibleTracks(tracks: List<Track>, rules: FolderRules): List<Track> {
    val includedByFolder = HashMap<String, Boolean>()
    return tracks.filter { includedByFolder.getOrPut(it.folder) { rules.isIncluded(it.folder) } }
}

class LibraryViewModel(
    library: LibraryRepository,
    private val settings: SettingsRepository,
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {

    private class Content(val visible: List<Track>, val hidden: Int, val index: LibraryIndex)

    // Everything heavy runs on background threads, and only when its own inputs change.
    private val content = combine(library.tracks, settings.folderRules) { tracks, rules ->
        val visible = visibleTracks(tracks, rules)
        Content(visible, tracks.size - visible.size, LibraryIndex(visible))
    }.flowOn(Dispatchers.Default).shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val sorted = combine(content, settings.songSort) { content, sort ->
        Triple(content, sort, sortSongs(content.visible, sort))
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<LibraryUiState> =
        combine(sorted, library.scanState) { (content, sort, songs), scan ->
            val index = content.index
            LibraryUiState(false, songs, index.albums, index.artists, index.folders, content.hidden, sort, scan)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    val query = MutableStateFlow("")

    /** mapLatest abandons a search as soon as another letter is typed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val results: StateFlow<SearchResults> = combine(content, query) { content, query -> content.index to query }
        .mapLatest { (index, query) -> index.search(query) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchResults())

    val playlists: StateFlow<List<PlaylistSummary>> =
        playlistRepository.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun playlistTracks(id: Long): Flow<List<PlaylistTrack>> = playlistRepository.tracks(id)

    fun setSort(sort: SongSort) {
        viewModelScope.launch { settings.setSongSort(sort) }
    }

    fun createPlaylist(name: String, tracks: List<Track> = emptyList()) {
        viewModelScope.launch { playlistRepository.create(name, tracks) }
    }

    fun renamePlaylist(id: Long, name: String) {
        viewModelScope.launch { playlistRepository.rename(id, name) }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch { playlistRepository.delete(id) }
    }

    fun addToPlaylist(id: Long, tracks: List<Track>) {
        viewModelScope.launch { playlistRepository.add(id, tracks) }
    }

    fun removeFromPlaylist(itemId: Long) {
        viewModelScope.launch { playlistRepository.remove(itemId) }
    }

    fun moveInPlaylist(id: Long, itemId: Long, afterItemId: Long?) {
        viewModelScope.launch { playlistRepository.moveAfter(id, itemId, afterItemId) }
    }
}
