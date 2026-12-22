package com.wondle.player

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.wondle.player.data.LibraryRepository
import com.wondle.player.data.PlaylistRepository
import com.wondle.player.data.db.PlayerDatabase
import com.wondle.player.data.settings.SettingsRepository
import com.wondle.player.data.settings.settingsStore
import com.wondle.player.ui.library.LibraryShell
import com.wondle.player.ui.library.LibraryViewModel
import com.wondle.player.ui.library.SongActions
import com.wondle.player.ui.pixel.DeviceColors
import com.wondle.player.ui.pixel.DeviceHost
import com.wondle.player.ui.player.PlayerUiState
import com.wondle.player.ui.theme.PlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Walks through the whole library with the real database and view model behind it. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class ShellTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder(context, PlayerDatabase::class.java).build()

    @After fun close() = db.close()

    /** Lists and keys are pictures, so they are found by the words a screen reader would say. */
    private fun says(text: String) = hasContentDescription(text, substring = true)
    private fun tap(text: String) = rule.onNode(says(text)).performClick()
    private fun key(name: String) = rule.onNodeWithContentDescription(name).performClick()
    private fun hold(text: String) = rule.onNode(says(text)).performTouchInput { longClick() }

    private fun waitFor(text: String) = rule.waitUntilAtLeastOneExists(says(text), 10_000)
    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test fun `browse, search, make a playlist, and go back`() {
        val library = LibraryRepository(
            db.trackDao(),
            { listOf(track(1, "Jóga", "Björk", "Homogenic", albumId = 1), track(2, "Zoom", "Ann", "Trips", albumId = 2)) },
            { true },
        )
        runBlocking { library.rescan() }
        val viewModel = LibraryViewModel(library, SettingsRepository(context.settingsStore), PlaylistRepository(db.playlistDao()))
        val messages = mutableListOf<String>()
        var played: List<String> = emptyList()
        val actions = SongActions(play = { tracks, i -> played = tracks.map { it.title } + "$i" })
        var settingsOpened = false
        val colors = DeviceColors.default()
        rule.setContent {
            PlayerTheme(colors) {
                DeviceHost(colors) {
                    LibraryShell(viewModel, PlayerUiState(), { 0 }, actions, {}, messages::add, { settingsOpened = true })
                }
            }
        }
        waitFor("2 songs")

        // The menu offers a new playlist. Typing its name can't be tested here: a text field inside
        // a dialog never becomes idle under Robolectric, even with the library's own components.
        hold("Jóga,")
        rule.onNodeWithText("Add to playlist…").performClick()
        rule.onNodeWithText("New playlist…").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        viewModel.createPlaylist("Night", listOf(track(1)))
        key("Playlists")
        waitFor("Night")
        waitFor("1 song")

        // The second time, it is offered in the list.
        key("Songs")
        hold("Zoom,")
        rule.onNodeWithText("Add to playlist…").performClick()
        rule.onNodeWithText("Night").performClick()
        assertEquals(listOf("Added to Night"), messages)
        key("Playlists")
        waitFor("2 songs")
        tap("Night,")
        waitFor("Zoom,")
        tap("Zoom,")
        assertEquals(listOf("Jóga", "Zoom", "1"), played)
        hold("Jóga,")
        rule.onNodeWithText("Remove from playlist").performClick()
        rule.waitUntilDoesNotExist(says("Jóga,"), 10_000)
        back()
        waitFor("New playlist")

        // Album and artist pages, through search.
        key("Find")
        rule.onNode(hasSetTextAction()).performTextInput("joga")
        waitFor("Jóga,")
        hold("Jóga,")
        rule.onNodeWithText("Go to artist").performClick()
        waitFor("Homogenic,")
        tap("Homogenic,")
        waitFor("2020")
        back()
        back()
        rule.onNode(hasSetTextAction()).assertExists() // Search again, with its text.
        rule.waitUntilAtLeastOneExists(hasText("joga"), 10_000)
        back()
        waitFor("Night")
        back()
        waitFor("2 songs")

        tap("List options")
        rule.onNodeWithText("Settings").performClick()
        assertTrue(settingsOpened)
        for ((tab, expected) in listOf("Albums" to "Trips", "Artists" to "Ann", "Folders" to "2 songs")) {
            key(tab)
            waitFor(expected)
        }
    }
}
