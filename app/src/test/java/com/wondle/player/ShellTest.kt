package com.wondle.player

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.material3.Text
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
import com.wondle.player.ui.theme.PlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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

    private fun waitFor(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), 10_000)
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
        rule.setContent {
            PlayerTheme(false) {
                LibraryShell(viewModel, null, actions, {}, messages::add, {}) { onBack ->
                    androidx.compose.material3.TextButton(onBack) { Text("Settings page") }
                }
            }
        }
        waitFor("2 songs")

        // The menu offers a new playlist. Typing its name can't be tested here: a text field inside
        // a dialog never becomes idle under Robolectric, even with the library's own components.
        rule.onNodeWithContentDescription("More options for Jóga").performClick()
        rule.onNodeWithText("Add to playlist…").performClick()
        rule.onNodeWithText("New playlist…").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        viewModel.createPlaylist("Night", listOf(track(1)))
        rule.onNodeWithText("Playlists").performClick()
        waitFor("Night")
        waitFor("1 song")

        // The second time, it is offered in the list.
        rule.onNodeWithText("Songs").performClick()
        rule.onNodeWithContentDescription("More options for Zoom").performClick()
        rule.onNodeWithText("Add to playlist…").performClick()
        rule.onNodeWithText("Night").performClick()
        assertEquals(listOf("Added to Night"), messages)
        rule.onNodeWithText("Playlists").performClick()
        waitFor("2 songs")
        rule.onNodeWithText("Night").performClick()
        waitFor("Zoom")
        rule.onNodeWithText("Zoom").performClick()
        assertEquals(listOf("Jóga", "Zoom", "1"), played)
        rule.onNodeWithContentDescription("More options for Jóga").performClick()
        rule.onNodeWithText("Remove from playlist").performClick()
        rule.waitUntilDoesNotExist(hasText("Jóga"), 10_000)
        back()
        waitFor("New")

        // Album and artist pages, through search.
        rule.onNodeWithContentDescription("Search").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("joga")
        waitFor("Jóga")
        rule.onNodeWithContentDescription("More options for Jóga").performClick()
        rule.onNodeWithText("Go to artist").performClick()
        waitFor("Björk")
        rule.onAllNodesWithText("Homogenic")[0].performClick()
        rule.waitUntilAtLeastOneExists(hasText("2020", substring = true), 10_000)
        back()
        back()
        rule.onNode(hasSetTextAction()).assertExists() // Search again, with its text.
        waitFor("joga")
        back()
        waitFor("Night")
        back()
        waitFor("2 songs")

        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithText("Settings page").performClick()
        rule.waitUntilAtLeastOneExists(hasContentDescription("Settings"), 10_000)
        for ((tab, expected) in listOf("Albums" to "Trips", "Artists" to "Ann", "Folders" to "1 folder")) {
            rule.onNodeWithText(tab).performClick()
            waitFor(expected)
        }
    }
}
