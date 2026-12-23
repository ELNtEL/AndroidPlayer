package com.wondle.player

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.wondle.player.data.FolderNode
import com.wondle.player.data.FolderRules
import com.wondle.player.data.LibraryIndex
import com.wondle.player.data.ScanState
import com.wondle.player.data.SongSort
import com.wondle.player.data.SortField
import com.wondle.player.data.buildFolderTree
import com.wondle.player.data.download.Download
import com.wondle.player.data.youtube.OnlineSong
import com.wondle.player.eq.Tone
import com.wondle.player.playback.toMediaItem
import com.wondle.player.playback.toQueueItem
import com.wondle.player.ui.add.AddScreen
import com.wondle.player.ui.library.AlbumScreen
import com.wondle.player.ui.library.AlbumsTab
import com.wondle.player.ui.library.ArtistScreen
import com.wondle.player.ui.library.ArtistsTab
import com.wondle.player.ui.library.LibraryKeys
import com.wondle.player.ui.library.LibraryTab
import com.wondle.player.ui.library.LibraryUiState
import com.wondle.player.ui.library.SearchScreen
import com.wondle.player.ui.library.SongActions
import com.wondle.player.ui.library.SongsTab
import com.wondle.player.ui.permission.PermissionScreen
import com.wondle.player.ui.pixel.BigCover
import com.wondle.player.ui.pixel.CoverColors
import com.wondle.player.ui.pixel.DeviceHost
import com.wondle.player.ui.pixel.patternCover
import com.wondle.player.ui.player.KeepState
import com.wondle.player.ui.player.PlayerActions
import com.wondle.player.ui.player.PlayerScreen
import com.wondle.player.ui.player.PlayerUiState
import com.wondle.player.ui.player.QueueScreen
import com.wondle.player.ui.settings.FoldersScreen
import com.wondle.player.ui.settings.FoldersUiState
import com.wondle.player.ui.theme.PlayerTheme
import com.wondle.player.ui.youtube.OnlineActions
import com.wondle.player.ui.youtube.YouTubeScreen
import com.wondle.player.ui.youtube.YouTubeSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    private val playing = PlayerUiState(
        queue = songs.map { it.toMediaItem().toQueueItem() }, index = 3, isPlaying = false,
        durationMs = 263_000, shuffled = true, repeatMode = 0,
    )
    private val cover = patternCover("Blue").let { BigCover(it, CoverColors.of(it)) }

    private fun show(name: String, darkCase: Boolean = false, content: @Composable () -> Unit) {
        val colors = cover.colors.device(darkCase)
        rule.setContent { PlayerTheme(colors) { DeviceHost(colors, content) } }
        capture(name)
    }

    private fun capture(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** Lists and keys are pictures, so they are found by the words a screen reader would say. */
    private fun node(description: String) = rule.onNodeWithContentDescription(description, substring = true)

    @Test fun `song list, and choosing a sort`() {
        var chosen: SongSort? = null
        show("songs") { SongsTab(LibraryKeys(), library, null, SongActions(), { chosen = it }, {}, {}) }
        node("204 songs").assertIsDisplayed()
        node("May be damaged").assertIsDisplayed()
        node("List options").performClick()
        rule.onNodeWithText("Sort by date added").performClick()
        assertEquals(SongSort(SortField.DateAdded, descending = true), chosen)
    }

    @Test fun `keys leave while scrolling down and return when scrolling up a little`() {
        show("songs_top") { SongsTab(LibraryKeys(playing = playing), library, null, SongActions(), {}, {}, {}) }
        val list = rule.onNode(hasScrollToIndexAction())
        val key = rule.onNodeWithContentDescription("Albums")
        val header = rule.onNodeWithContentDescription("List options")
        list.performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
        capture("songs_scrolled")
        key.assertIsNotDisplayed()
        node("Playing: Écho").assertIsDisplayed()
        // Slowly, so that it doesn't fly back to the start.
        list.performTouchInput { swipeDown(startY = height * 0.4f, endY = height * 0.5f, durationMillis = 1_500) }
        capture("songs_scrolled_back")
        key.assertIsDisplayed()
        header.assertIsDisplayed()
        assertTrue(list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0)

        // Jumping to the start isn't scrolling, but brings them back too.
        list.performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
        key.assertIsNotDisplayed()
        list.performScrollToIndex(0)
        key.assertIsDisplayed()
        node("Shuffle all").assertIsDisplayed()
    }

    @Test fun `empty library`() {
        var scans = 0
        show("empty") { SongsTab(LibraryKeys(), LibraryUiState(false, scan = ScanState.Done), null, SongActions(), {}, { scans++ }, {}) }
        node("Scan again").performClick()
        assertEquals(1, scans)
    }

    @Test fun `mini player, and the menu of a song`() {
        var next: String? = null
        var opened = false
        val keys = LibraryKeys(playing = playing, position = { 98_000 }, onOpenPlayer = { opened = true })
        show("songs_playing") {
            SongsTab(keys, library, 4, SongActions(playNext = { next = it.single().title }), {}, {}, {})
        }
        node("Playing: Écho").performClick()
        assertTrue(opened)
        node("A Case of You").performTouchInput { longClick() }
        rule.onNodeWithText("Play next").performClick()
        assertEquals("A Case of You", next)
    }

    @Test fun `settings, and turning a folder off`() {
        val root = "/storage/emulated/0"
        val folders = List(40) { "$root/Music/Jazz" } + List(12) { "$root/Music/Rock/Live" } + List(3) { "$root/Download" }
        val nodes = buildFolderTree(folders, FolderRules().withFolder("$root/Download", false))
        var toggled: FolderNode? = null
        show("settings", darkCase = true) {
            FoldersScreen(FoldersUiState(nodes, true, ScanState.Done), { toggled = it }, {}, {}, {})
        }
        rule.onNodeWithText("Jazz").performClick()
        assertEquals("$root/Music/Jazz", toggled?.path)
    }

    @Test fun `player keys, dial and tone sliders`() {
        val pressed = mutableListOf<String>()
        var sought = 0L
        var tone: Tone? = null
        show("player") {
            PlayerScreen(
                playing.copy(index = 0), { 98_000 }, cover,
                PlayerActions(
                    togglePlay = { pressed += "play" }, next = { pressed += "next" }, openQueue = { pressed += "queue" },
                    openEq = { pressed += "eq" }, seekTo = { sought = it }, setTone = { tone = it },
                ),
                eqOn = true, tone = Tone(low = 2.0),
            )
        }
        for (key in listOf("Play", "Next", "Queue")) rule.onNodeWithContentDescription(key).performClick()
        node("Low tones").performClick()
        assertEquals(listOf("play", "next", "queue", "eq"), pressed)

        node("Low tones").performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(width * 0.03f, 0f)) }
            up()
        }
        assertTrue("$tone", tone!!.low > 3.0)

        // A quarter of a turn to the right is 90 of the dial's 300 degrees.
        node("Position in the song").performTouchInput {
            val far = width * 0.3f
            down(center + Offset(0f, -far))
            moveTo(center + Offset(far * 0.7f, -far * 0.7f))
            moveTo(center + Offset(far, 0f))
            up()
        }
        assertEquals(98_000 + 263_000 * 0.3, sought.toDouble(), 3_000.0)
    }

    @Test fun `menu on the player`() {
        var minutes = 0
        show("player_playing", darkCase = true) {
            PlayerScreen(playing.copy(index = 1), { 98_000 }, cover, PlayerActions(setTimer = { minutes = it }))
        }
        node("A very long title").performClick()
        capture("player_menu")
        rule.onNodeWithContentDescription("SLEEP").performClick()
        rule.onNodeWithContentDescription("20 MIN").performClick()
        assertEquals(20, minutes)
        node("A very long title").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w360dp-h560dp-xhdpi")
    fun `player on a short screen, with a huge queue`() {
        val huge = List(5_204) { playing.queue[1] }
        show("player_short") { PlayerScreen(playing.copy(queue = huge, index = 4_999), { 98_000 }, cover, PlayerActions()) }
        rule.onNodeWithContentDescription("Shuffle").assertIsDisplayed()
    }

    @Test fun `queue, and removing a song`() {
        var removed: String? = null
        show("queue") { QueueScreen(playing, { 98_000 }, {}, { _, _ -> }, { removed = it }, {}, {}, {}) }
        rule.onNodeWithContentDescription("Song number 1").performTouchInput { longClick() }
        rule.onNodeWithText("Remove from queue").performClick()
        assertEquals(playing.queue[5].mediaId, removed)
    }

    @Test fun `adding songs`() {
        var cancelled: String? = null
        val downloads = listOf(Download("a", "Everything Blooms", 62, true), Download("b", "Paper Weather"), Download("c"))
        show("add") { AddScreen(downloads, { true }, { cancelled = it }, {}) }
        node("62%").assertIsDisplayed()
        rule.onNodeWithContentDescription("Cancel this download").performClick()
        assertEquals("a", cancelled)
        node("Waiting: Paper Weather").performClick()
        rule.onNodeWithText("Don't download this").performClick()
        assertEquals("b", cancelled)
    }

    @Test fun `results from YouTube`() {
        val results = listOf(
            OnlineSong("aaaaaaaaaaa", "Paper Weather (Official Video)", "Nour Belkacem", 214_000),
            OnlineSong("bbbbbbbbbbb", "Everything Blooms", "Kernel", 187_000),
            OnlineSong("ccccccccccc", "Paper Weather 10 hours", null, 36_000_000),
        )
        var searches = 0
        var played: String? = null
        var kept: String? = null
        var local: String? = null
        show("youtube") {
            YouTubeScreen(
                LibraryKeys(tab = null, youTube = true), "paper weather", {}, { searches++ }, YouTubeSearch.Results(results),
                saved = mapOf("bbbbbbbbbbb" to songs[0]), downloading = 1,
                SongActions(play = { tracks, _ -> local = tracks.single().title }),
                OnlineActions(play = { played = it.videoId }, keep = { kept = it.videoId }, openDownloads = {}), {},
            )
        }
        node("Paper Weather (Official Video), Nour").performClick()
        assertEquals("aaaaaaaaaaa", played)
        node("Everything Blooms, On your phone").performClick()
        assertEquals("A Case of You", local)
        node("Paper Weather 10 hours").performTouchInput { longClick() }
        rule.onNodeWithText("Keep on this phone").performClick()
        assertEquals("ccccccccccc", kept)
        node("Saving 1").assertIsDisplayed()
        node("Start the search").performClick()
        assertEquals(1, searches)
    }

    @Test fun `keeping a song from YouTube`() {
        var kept = 0
        val song = OnlineSong("aaaaaaaaaaa", "Paper Weather", "Nour Belkacem", 214_000).toMediaItem().toQueueItem()
        show("player_youtube") {
            PlayerScreen(
                PlayerUiState(listOf(song), isPlaying = true, isLoading = true, durationMs = 214_000), { 0 }, cover,
                PlayerActions(keep = { kept++ }), keep = KeepState.NotKept,
            )
        }
        rule.onNodeWithContentDescription("Keep on this phone").performClick()
        assertEquals(1, kept)
    }

    @Test fun albums() {
        var opened: Long? = null
        show("albums") { AlbumsTab(LibraryKeys(LibraryTab.Albums), library.albums, SongActions(openAlbum = { opened = it })) }
        node("Blue, Joni Mitchell").performClick()
        assertEquals(2L, opened)
    }

    @Test fun album() = show("album") {
        AlbumScreen(LibraryKeys(LibraryTab.Albums), library.albums.first { it.title == "Record 3" }, 13, SongActions(), {})
    }

    @Test fun artists() = show("artists") { ArtistsTab(LibraryKeys(LibraryTab.Artists), library.artists, SongActions()) }

    @Test fun artist() = show("artist") {
        val artist = library.artists.first { it.name == "Artist 2" }
        ArtistScreen(LibraryKeys(LibraryTab.Artists), artist, library.albums.take(3), null, SongActions(), {})
    }

    @Test fun search() {
        var opened: Long? = null
        show("search") {
            SearchScreen(
                LibraryKeys(tab = null), "record 1", {}, index.search("record 1"), null, SongActions(openAlbum = { opened = it }), {},
            )
        }
        node("Record 11").performClick()
        assertEquals(21L, opened)
    }

    @Test fun permission() = show("permission") { PermissionScreen(false, {}, {}) }
}
