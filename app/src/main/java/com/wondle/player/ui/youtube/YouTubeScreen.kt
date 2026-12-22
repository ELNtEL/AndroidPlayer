package com.wondle.player.ui.youtube

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.wondle.player.data.db.Track
import com.wondle.player.data.youtube.OnlineSong
import com.wondle.player.ui.formatDuration
import com.wondle.player.ui.library.EmptyMessage
import com.wondle.player.ui.library.EntryRow
import com.wondle.player.ui.library.FIELD_HEIGHT
import com.wondle.player.ui.library.FastScroller
import com.wondle.player.ui.library.LibraryFrame
import com.wondle.player.ui.library.LibraryKeys
import com.wondle.player.ui.library.MenuEntries
import com.wondle.player.ui.library.SearchField
import com.wondle.player.ui.library.SongActions
import com.wondle.player.ui.library.belowField
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.PixelKey
import com.wondle.player.ui.pixel.at

private const val GO_WIDTH = 20

/** What can be done with songs from YouTube. */
class OnlineActions(
    val play: (OnlineSong) -> Unit = {},
    val playNext: (OnlineSong) -> Unit = {},
    val addToQueue: (OnlineSong) -> Unit = {},
    /** Saves it on the phone. Null where that isn't possible. */
    val keep: ((OnlineSong) -> Unit)? = null,
    /** Pasting a link, and watching downloads. Null where downloading isn't possible. */
    val openDownloads: (() -> Unit)? = null,
)

/** @param saved songs that are already on the phone, by video ID. These play from the phone. */
@Composable
fun YouTubeScreen(
    keys: LibraryKeys,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    search: YouTubeSearch,
    saved: Map<String, Track>,
    downloading: Int,
    songs: SongActions,
    actions: OnlineActions,
    onBack: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!focusedOnce && search == YouTubeSearch.Idle) focus.requestFocus()
        focusedOnce = true
    }
    fun start() {
        if (query.isBlank()) return
        keyboard?.hide() // Without giving up the focus: Android 8 would hand it straight back
        onSearch()
    }
    LibraryFrame(
        keys, "YouTube",
        right = if (actions.openDownloads == null) "" else if (downloading > 0) "Saving $downloading" else "Links",
        onHeaderEnd = actions.openDownloads, onBack = onBack,
    ) { whole ->
        SearchField(
            query, onQueryChange, Area(whole.x, whole.y, whole.width - GO_WIDTH - 2, FIELD_HEIGHT), Modifier.focusRequester(focus),
            label = "Search YouTube", onSearch = ::start,
        )
        PixelKey(
            Area(whole.right - GO_WIDTH - 2, whole.y + 1, GO_WIDTH, FIELD_HEIGHT - 2), "Start the search", ::start,
            KeyStyle.Main, text = "GO", enabled = query.isNotBlank(),
        )
        val list = belowField(whole)
        when (search) {
            YouTubeSearch.Idle -> EmptyMessage(list, "Search YouTube", "Type a song or artist, then press Go")
            YouTubeSearch.Searching -> EmptyMessage(list, "Searching", "The first time can take a minute")
            is YouTubeSearch.Failed -> EmptyMessage(list, "No luck", search.reason, listOf("Try again" to ::start))
            is YouTubeSearch.Results -> if (search.songs.isEmpty()) {
                EmptyMessage(list, "Nothing found", "Try other words")
            } else {
                Results(list, search.songs, keys, saved, songs, actions)
            }
        }
    }
}

@Composable
private fun BoxScope.Results(
    list: Area,
    results: List<OnlineSong>,
    keys: LibraryKeys,
    saved: Map<String, Track>,
    songs: SongActions,
    actions: OnlineActions,
) {
    // A new search starts at the top.
    val listState = key(results) { rememberLazyListState() }
    val current = keys.playing.current?.cover
    LazyColumn(Modifier.at(LocalGrid.current.unit, list), listState) {
        items(results, key = { it.videoId }) { song ->
            val track = saved[song.videoId]
            val channel = song.channel ?: "YouTube"
            val menu: MenuEntries = if (track != null) {
                listOf(
                    "Play next" to { songs.playNext(listOf(track)) },
                    "Add to queue" to { songs.addToQueue(listOf(track)) },
                    "Add to playlist…" to { songs.addToPlaylist(listOf(track)) },
                )
            } else {
                listOfNotNull(
                    "Play next" to { actions.playNext(song) },
                    "Add to queue" to { actions.addToQueue(song) },
                    actions.keep?.let { keep -> "Keep on this phone" to { keep(song) } },
                )
            }
            EntryRow(
                song.title, if (track != null) "On your phone" else channel,
                { if (track != null) songs.play(listOf(track), 0) else actions.play(song) },
                menu = menu, right = formatDuration(song.durationMs),
                selected = current != null && (current.videoId == song.videoId || current.trackId == track?.id),
                cover = song.cover,
            )
        }
    }
    FastScroller(list, listState, results.size) { null }
}
