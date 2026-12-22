package com.wondle.player

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.wondle.player.data.FolderNode
import com.wondle.player.data.LibraryIndex
import com.wondle.player.data.FolderRules
import com.wondle.player.data.ScanState
import com.wondle.player.data.SongSort
import com.wondle.player.data.SortField
import com.wondle.player.data.buildFolderTree
import com.wondle.player.ui.library.LibraryUiState
import com.wondle.player.playback.toMediaItem
import com.wondle.player.playback.toQueueItem
import com.wondle.player.ui.library.AlbumScreen
import com.wondle.player.ui.library.AlbumsTab
import com.wondle.player.ui.library.ArtistScreen
import com.wondle.player.ui.library.ArtistsTab
import com.wondle.player.ui.library.BottomTabs
import com.wondle.player.ui.library.LibraryTab
import com.wondle.player.ui.library.SearchScreen
import com.wondle.player.ui.library.SongActions
import com.wondle.player.ui.library.SongsTab
import com.wondle.player.ui.player.MiniPlayer
import com.wondle.player.ui.player.NowPlayingScreen
import com.wondle.player.ui.player.PlayerActions
import com.wondle.player.ui.player.PlayerUiState
import com.wondle.player.ui.player.QueueScreen
import com.wondle.player.ui.permission.PermissionScreen
import com.wondle.player.ui.settings.FoldersScreen
import com.wondle.player.ui.settings.FoldersUiState
import com.wondle.player.ui.theme.PlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws each screen on this PC and saves it to app/build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private val songs = listOf(
        track(1, "A Case of You", "Joni Mitchell", "Blue", durationMs = 263_000, albumId = 2),
        track(2, "A very long title that certainly will not fit on one line of a phone", "Artist", "Album"),
        track(3, "broken_download", null, null, durationMs = 0),
        track(4, "Écho", "Zaz", null, durationMs = 4_000_000),
    ) + List(200) { track(10L + it, "Song number $it", "Artist ${it % 9}", "Record ${it % 14}", albumId = 10L + it % 14, trackNumber = 1 + it / 14) }

    private val index = LibraryIndex(songs)
    private val library = LibraryUiState(
        false, songs, index.albums, index.artists, index.folders, sort = SongSort(), scan = ScanState.Done,
    )

    private fun show(name: String, trueBlack: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            PlayerTheme(trueBlack) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
            }
        }
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun `song list, and choosing a sort`() {
        var chosen: SongSort? = null
        show("songs") {
            Column {
                Box(Modifier.weight(1f)) { SongsTab(library, null, SongActions(), { chosen = it }, {}, {}) }
                BottomTabs(LibraryTab.Songs, {}, {})
            }
        }
        rule.onNodeWithText("204 songs").assertIsDisplayed()
        rule.onNodeWithText("May be damaged").assertIsDisplayed()
        rule.onNodeWithText("Title").performClick()
        rule.onNodeWithText("Date added").performClick()
        assertEquals(SongSort(SortField.DateAdded, descending = true), chosen)
    }

    @Test fun `empty library`() = show("empty") {
        SongsTab(LibraryUiState(false, scan = ScanState.Done), null, SongActions(), {}, {}, {})
    }

    @Test fun `folders, and toggling one`() {
        val root = "/storage/emulated/0"
        val folders = List(40) { "$root/Music/Jazz" } + List(12) { "$root/Music/Rock/Live" } + List(3) { "$root/Download" }
        val nodes = buildFolderTree(folders, FolderRules().withFolder("$root/Download", false))
        var toggled: FolderNode? = null
        show("folders", trueBlack = true) {
            FoldersScreen(FoldersUiState(nodes, true, ScanState.Done), { toggled = it }, {}, {}, {})
        }
        rule.onNodeWithText("Jazz").performClick()
        assertEquals("$root/Music/Jazz", toggled?.path)
    }

    private val playing = PlayerUiState(
        queue = songs.map { it.toMediaItem().toQueueItem() }, index = 3, isPlaying = true,
        durationMs = 263_000, shuffled = true, repeatMode = 0,
    )

    @Test fun `now playing and its buttons`() {
        val pressed = mutableListOf<String>()
        show("nowplaying") {
            NowPlayingScreen(
                playing.copy(index = 0), { 98_000 },
                PlayerActions(togglePlay = { pressed += "pause" }, next = { pressed += "next" }, openQueue = { pressed += "queue" }),
            )
        }
        rule.onNodeWithContentDescription("Pause").performClick()
        rule.onNodeWithContentDescription("Next").performClick()
        rule.onNodeWithText("1/204").performClick()
        assertEquals(listOf("pause", "next", "queue"), pressed)
    }

    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun `now playing in landscape`() {
        show("nowplaying_landscape") { NowPlayingScreen(playing.copy(index = 1), { 98_000 }, PlayerActions()) }
        rule.onNodeWithContentDescription("Pause").assertIsDisplayed()
        rule.onNodeWithText("2/204").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w360dp-h560dp-xhdpi")
    fun `now playing on a short screen, with a huge queue`() {
        val huge = List(5_204) { playing.queue[1] }
        show("nowplaying_short") { NowPlayingScreen(playing.copy(queue = huge, index = 4_999), { 98_000 }, PlayerActions(), eqOn = true) }
        rule.onNodeWithText("5000/5204").assertIsDisplayed()
    }

    @Test fun `queue, and removing a song`() {
        var removed: String? = null
        show("queue") { QueueScreen(playing, {}, { _, _ -> }, { removed = it }, {}, {}) }
        rule.onAllNodesWithContentDescription("Remove from queue")[0].performClick()
        assertEquals(playing.queue[2].mediaId, removed)
    }

    @Test fun `mini player over the song list, and the song menu`() {
        var next: String? = null
        show("songs_playing") {
            Column {
                Box(Modifier.weight(1f)) {
                    SongsTab(library, 4, SongActions(playNext = { next = it.single().title }), {}, {}, {})
                }
                MiniPlayer(playing, { 98_000 }, {}, {}, {})
                BottomTabs(LibraryTab.Songs, {}, {})
            }
        }
        rule.onNodeWithContentDescription("More options for A Case of You").performClick()
        rule.onNodeWithText("Play next").performClick()
        assertEquals("A Case of You", next)
    }

    @Test fun albums() = show("albums") { AlbumsTab(library.albums) {} }

    @Test fun album() = show("album") { AlbumScreen(library.albums.first { it.title == "Record 3" }, 13, SongActions()) }

    @Test fun artists() = show("artists") { ArtistsTab(library.artists) {} }

    @Test fun artist() = show("artist") {
        val artist = library.artists.first { it.name == "Artist 2" }
        ArtistScreen(artist, library.albums.take(3), null, SongActions())
    }

    @Test fun search() {
        var opened: Long? = null
        show("search") {
            SearchScreen("record 1", {}, index.search("record 1"), null, SongActions(openAlbum = { opened = it }))
        }
        rule.onNodeWithText("Record 11").performClick()
        assertEquals(21L, opened)
    }

    @Test fun permission() = show("permission") { PermissionScreen(false, {}, {}) }
}
