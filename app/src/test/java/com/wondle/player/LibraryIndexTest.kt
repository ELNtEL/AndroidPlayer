package com.wondle.player

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.wondle.player.data.LibraryIndex
import com.wondle.player.data.LibraryRepository
import com.wondle.player.data.PlaylistRepository
import com.wondle.player.data.db.PlayerDatabase
import com.wondle.player.data.db.SavedProfile
import com.wondle.player.data.db.Track
import com.wondle.player.playback.SleepSetting
import com.wondle.player.playback.SleepTimer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.system.measureTimeMillis

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LibraryIndexTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `groups albums, artists and folders`() {
        val index = LibraryIndex(
            listOf(
                track(1, "Two", "Björk", "Post", albumId = 1, trackNumber = 2),
                track(2, "One", "björk", "Post", albumId = 1, trackNumber = 1),
                track(3, "Duet", "Zaz", "Mix", albumId = 2, folder = "/storage/emulated/0/a"),
                track(4, "Other", "Ann", "Mix", albumId = 2, folder = "/storage/emulated/0/a"),
                track(5, "Unknown", null, null, albumId = 3),
            ),
        )
        assertEquals(listOf("Mix", "Post", null), index.albums.map { it.title })
        assertEquals("Various artists", index.albums[0].artist)
        assertEquals(listOf(2L, 1L), index.albums[1].tracks.map { it.id })
        assertEquals(listOf("Ann", "Björk", "Zaz", null), index.artists.map { it.name })
        assertEquals(2, index.artists[1].tracks.size)
        assertEquals(listOf("a", "Music"), index.folders.map { it.name })
    }

    @Test fun `search ignores accents and case, and puts the best matches first`() {
        val index = LibraryIndex(
            listOf(
                track(1, "Hyperballad", "Björk", "Post", albumId = 1),
                track(2, "Postcards", "Ann", "Trips", albumId = 2),
                track(3, "Écho", "Zaz", "Paris", albumId = 3),
            ),
        )
        assertEquals(listOf(1L), index.search("BJORK hyper").songs.map { it.id })
        assertEquals(listOf(2L, 1L), index.search("post").songs.map { it.id })
        assertEquals(listOf("Post"), index.search("post").albums.map { it.title })
        assertEquals(listOf("Björk"), index.search("bjö").artists.map { it.name })
        assertEquals(listOf(3L), index.search(" echo ").songs.map { it.id })
        assertTrue(index.search("nothing like this").isEmpty)
        assertTrue(index.search("  ").isEmpty)
    }

    @Test fun `search is fast with 10,000 songs`() {
        val index = LibraryIndex(List(10_000) { track(it.toLong(), "Song $it", "Artist ${it % 700}", "Album ${it % 900}", albumId = it % 900L) })
        repeat(5) { index.search("song 99") }
        val ms = measureTimeMillis { repeat(10) { index.search("song 99") } } / 10
        println("Search of 10,000 songs: $ms ms")
        assertTrue("Took $ms ms", ms < 100)
    }

    @Test fun `playlists keep order, duplicates and missing files, and follow moved files`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, PlayerDatabase::class.java).build()
        try {
            var files = List(4) { track(it.toLong()) }
            val library = LibraryRepository(db.trackDao(), { files }, { true }, db.playlistDao()::fileMoved)
            library.rescan()
            val playlists = PlaylistRepository(db.playlistDao())
            val id = playlists.create(" Road trip ", listOf(files[0], files[1], files[1], files[2]))
            suspend fun ids() = playlists.tracks(id).first().map { it.track.id }
            assertEquals(listOf(0L, 1L, 1L, 2L), ids())
            assertEquals("Road trip" to 4, playlists.all.first().single().let { it.playlist.name to it.trackCount })

            val items = playlists.tracks(id).first()
            playlists.moveAfter(id, items[3].itemId, null)
            assertEquals(listOf(2L, 0L, 1L, 1L), ids())
            playlists.moveAfter(id, items[3].itemId, items[1].itemId)
            assertEquals(listOf(0L, 1L, 2L, 1L), ids())
            playlists.remove(items[2].itemId)
            assertEquals(listOf(0L, 1L, 2L), ids())

            files = listOf(files[0].copy(path = "/storage/emulated/0/New/0.flac"), files[2]) // One moved, one gone.
            library.rescan()
            assertEquals(listOf(0L, 2L), ids())
            files = files + track(77).copy(path = track(1).path) // Back again, under a new id.
            library.rescan()
            assertEquals(listOf(0L, 77L, 2L), ids())

            playlists.rename(id, "Trip")
            assertEquals("Trip", playlists.all.first().single().playlist.name)
            playlists.delete(id)
            assertEquals(0, playlists.all.first().size)
            assertEquals(3, library.tracks.first().size)
        } finally {
            db.close()
        }
    }

    /** The phone already has version 1, so this is what happens at the next install. */
    @Test fun `upgrading the database keeps the library`() = runTest {
        val file = context.getDatabasePath("upgrade.db").apply { parentFile!!.mkdirs() }
        val schema = JSONObject(File("schemas/com.wondle.player.data.db.PlayerDatabase/1.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO tracks VALUES (7,'/m/7.mp3','/m','Kept','A','B',NULL,1,1000,1,1,2000,10,1,1)")
            old.version = 1
        }
        val db = Room.databaseBuilder(context, PlayerDatabase::class.java, "upgrade.db").build()
        try {
            assertEquals(listOf("Kept"), db.trackDao().getAll().map(Track::title))
            val playlists = PlaylistRepository(db.playlistDao())
            playlists.create("New", db.trackDao().getAll())
            assertEquals(1, playlists.all.first().single().trackCount)
            db.eqDao().saveProfile(SavedProfile("p", "{}"))
            db.eqDao().saveProfile(SavedProfile("p", "{ }"))
            assertEquals("{ }", db.eqDao().observeProfiles().first().single().json)
        } finally {
            db.close()
        }
    }

    @Test fun `sleep timer fades out, pauses, and restores the volume`() = runTest {
        val player = ExoPlayer.Builder(context).build()
        try {
            val timer = SleepTimer { currentTime }
            backgroundScope.launch { timer.run(player) }
            player.play()
            timer.startMinutes(1)
            advanceTimeBy(49_000)
            assertEquals(1f, player.volume)
            advanceTimeBy(6_000)
            assertEquals(0.5f, player.volume, 0.02f)
            assertTrue(player.playWhenReady)
            advanceTimeBy(5_200)
            assertFalse(player.playWhenReady)
            assertEquals(1f, player.volume)
            assertEquals(SleepSetting.Off, timer.setting.value)

            // Cancelling during the fade brings the sound back.
            player.play()
            timer.startMinutes(1)
            advanceTimeBy(57_000)
            assertTrue(player.volume < 0.4f)
            timer.cancel()
            runCurrent()
            assertEquals(1f, player.volume)
            advanceTimeBy(60_000)
            assertTrue(player.playWhenReady)

            timer.stopAfterSong()
            runCurrent()
            assertTrue(player.pauseAtEndOfMediaItems)
            timer.listener.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
            runCurrent()
            assertFalse(player.pauseAtEndOfMediaItems)
        } finally {
            player.release()
        }
    }
}
