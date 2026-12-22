package com.wondle.player.ui.youtube

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wondle.player.data.db.Track
import com.wondle.player.data.download.describeFailure
import com.wondle.player.data.youtube.OnlineSong
import com.wondle.player.data.youtube.savedVideoId
import com.yausername.youtubedl_android.YoutubeDLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

sealed interface YouTubeSearch {
    data object Idle : YouTubeSearch
    data object Searching : YouTubeSearch
    @Immutable data class Results(val songs: List<OnlineSong>) : YouTubeSearch
    data class Failed(val reason: String) : YouTubeSearch
}

/** [prepare] and [find] block, so they run in the background. */
class YouTubeViewModel(
    tracks: Flow<List<Track>>,
    private val prepare: () -> Unit,
    private val find: (String) -> List<OnlineSong>,
) : ViewModel() {
    val query = MutableStateFlow("")

    private val _search = MutableStateFlow<YouTubeSearch>(YouTubeSearch.Idle)
    val search: StateFlow<YouTubeSearch> = _search.asStateFlow()

    /** Songs from YouTube that are already on the phone, by video ID. */
    val saved: StateFlow<Map<String, Track>> = tracks
        .map { list -> buildMap { for (track in list) savedVideoId(track.path)?.let { put(it, track) } } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private var job: Job? = null
    private var warm = false

    /** Gets yt-dlp ready while the user is still typing, because the first time is slow. */
    fun warmUp() {
        if (warm) return
        warm = true
        viewModelScope.launch {
            try {
                runInterruptible(Dispatchers.IO) { prepare() }
            } catch (e: YoutubeDLException) {
                warm = false
                Log.w("YouTubeViewModel", "yt-dlp isn't ready", e) // The search itself will report it.
            }
        }
    }

    fun search() {
        val words = query.value.trim()
        if (words.isEmpty()) return
        job?.cancel()
        _search.value = YouTubeSearch.Searching
        job = viewModelScope.launch {
            _search.value = try {
                YouTubeSearch.Results(runInterruptible(Dispatchers.IO) { find(words) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                YouTubeSearch.Failed(describeFailure(e.message, "The search"))
            }
        }
    }

    fun clear() {
        job?.cancel()
        query.value = ""
        _search.value = YouTubeSearch.Idle
    }
}
