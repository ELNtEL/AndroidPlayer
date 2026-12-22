package com.wondle.player.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wondle.player.data.FolderNode
import com.wondle.player.data.FolderState
import com.wondle.player.data.LibraryRepository
import com.wondle.player.data.ScanState
import com.wondle.player.data.buildFolderTree
import com.wondle.player.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FoldersUiState(
    val folders: List<FolderNode> = emptyList(),
    val trueBlack: Boolean = false,
    val scan: ScanState = ScanState.NotScanned,
)

class FoldersViewModel(library: LibraryRepository, private val settings: SettingsRepository) : ViewModel() {
    private val folders = combine(library.tracks, settings.folderRules) { tracks, rules ->
        buildFolderTree(tracks.map { it.folder }, rules)
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<FoldersUiState> =
        combine(folders, settings.trueBlack, library.scanState, ::FoldersUiState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FoldersUiState())

    fun toggle(node: FolderNode) {
        viewModelScope.launch {
            settings.setFolderIncluded(node.path, included = node.state != FolderState.Included)
        }
    }

    fun setTrueBlack(enabled: Boolean) {
        viewModelScope.launch { settings.setTrueBlack(enabled) }
    }
}
