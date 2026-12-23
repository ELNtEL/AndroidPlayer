package com.wondle.player.ui.youtube

import androidx.compose.foundation.layout.BoxScope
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
import com.wondle.player.ui.library.HidingList
import com.wondle.player.ui.library.LibraryFrame
import com.wondle.player.ui.library.LibraryKeys
import com.wondle.player.ui.library.ListSpace
import com.wondle.player.ui.library.MenuEntries
import com.wondle.player.ui.library.SearchField
import com.wondle.player.ui.library.SongActions
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.PixelKey

private const val GO_WIDTH = 20

/** What can be done with songs from YouTube. */
class OnlineActions(
    val play: (OnlineSong) -> Unit = {},
    /** Plays a list from an index on. Songs in the map are on the phone, by video ID. */
    val playAll: (List<OnlineSong>, Map<String, Track>, Int) -> Unit = { _, _, _ -> },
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
        field = { at ->
            SearchField(
                query, onQueryChange, Area(at.x, at.y, at.width - GO_WIDTH - 2, FIELD_HEIGHT), Modifier.focusRequester(focus),
                label = "Search YouTube", onSearch = ::start,
            )
            PixelKey(
                Area(at.right - GO_WIDTH - 2, at.y + 1, GO_WIDTH, FIELD_HEIGHT - 2), "Start the search", ::start,
                KeyStyle.Main, text = "GO", enabled = query.isNotBlank(),
            )
        },
    ) { space ->
        when (search) {
            YouTubeSearch.Idle -> EmptyMessage(space.area, "Search YouTube", "Type a song or artist, then press Go")
            YouTubeSearch.Searching -> EmptyMessage(space.area, "Searching", "The first time can take a minute")
            is YouTubeSearch.Failed -> EmptyMessage(space.area, "No luck", search.reason, listOf("Try again" to ::start))
            is YouTubeSearch.Results -> if (search.songs.isEmpty()) {
                EmptyMessage(space.area, "Nothing found", "Try other words")
            } else {
                Results(space, search.songs, keys, saved, songs, actions)
            }
        }
    }
}

@Composable
private fun BoxScope.Results(
    space: ListSpace,
    results: List<OnlineSong>,
    keys: LibraryKeys,
    saved: Map<String, Track>,
    songs: SongActions,
    actions: OnlineActions,
) {
    // A new search starts at the top.
    val listState = key(results) { rememberLazyListState() }
    val current = keys.playing.current?.cover
    HidingList(space, listState) {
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
                cover = song.cover, wide = true,
            )
        }
    }
    FastScroller(space.area, listState, results.size) { null }
}
