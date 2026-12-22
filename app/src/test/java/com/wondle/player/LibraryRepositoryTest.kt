package com.wondle.player

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore.Audio.Media
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.wondle.player.data.LibraryRepository
import com.wondle.player.data.ScanState
import com.wondle.player.data.db.PlayerDatabase
import com.wondle.player.data.db.Track
import com.wondle.player.data.scan.MediaStoreScanner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** Runs the real Room database, on this PC, through Robolectric. */
@RunWith(RobolectricTestRunner::class)
class LibraryRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val db = Room.inMemoryDatabaseBuilder(context, PlayerDatabase::class.java).build()
    private var onDevice: () -> List<Track> = { emptyList() }
    private var permitted = true
    private val repo = LibraryRepository(db.trackDao(), { onDevice() }, { permitted })

    @After fun close() = db.close()

    @Test fun `scan stores files and drops deleted ones`() = runTest {
        onDevice = { List(3_000) { track(it.toLong()) } }
        repo.rescan()
        assertEquals(3_000, repo.tracks.first().size)
        onDevice = { listOf(track(5, title = "Renamed")) }
        repo.rescan()
        assertEquals(listOf("Renamed"), repo.tracks.first().map { it.title })
        assertEquals(ScanState.Done, repo.scanState.value)
    }

    @Test fun `a failed scan keeps the library`() = runTest {
        onDevice = { listOf(track(1)) }
        repo.rescan()
        onDevice = { error("index unavailable") }
        repo.rescan()
        assertEquals(1, repo.tracks.first().size)
        assertEquals(ScanState.Failed, repo.scanState.value)
    }

    @Test fun `losing permission, even mid-scan, keeps the library`() = runTest {
        onDevice = { listOf(track(1)) }
        repo.rescan()
        onDevice = { permitted = false; emptyList() }
        repo.rescan()
        repo.rescan()
        assertEquals(1, repo.tracks.first().size)
    }

    @Test fun `scanner copes with missing tags, corrupt and unsupported files`() = runTest {
        Robolectric.buildContentProvider(FakeMediaStore::class.java).create("media")
        val tracks = MediaStoreScanner(context).scan().associateBy { it.id }
        assertEquals(setOf(1L, 2L), tracks.keys)
        val good = tracks.getValue(1)
        assertEquals("Blue", good.title)
        assertEquals("/storage/emulated/0/Music", good.folder)
        assertEquals(1 to 3, good.discNumber to good.trackNumber)
        val broken = tracks.getValue(2)
        assertEquals("broken", broken.title)
        assertNull(broken.artist)
        assertTrue(broken.looksDamaged)
    }
}

class FakeMediaStore : ContentProvider() {
    private val rows = listOf(
        mapOf(
            Media._ID to 1L, Media.DATA to "/storage/emulated/0/Music/blue.flac", Media.TITLE to "Blue",
            Media.ARTIST to "Joni", Media.ALBUM to "Blue", Media.DURATION to 180_000L, Media.TRACK to 1003,
            Media.SIZE to 9_000L,
        ),
        mapOf(Media._ID to 2L, Media.DATA to "/storage/emulated/0/Music/broken.mp3", Media.ARTIST to "<unknown>"),
        mapOf(Media._ID to 3L, Media.DATA to "/storage/emulated/0/Music/old.wma", Media.TITLE to "WMA"),
        mapOf(Media._ID to 4L, Media.TITLE to "No path"),
    )

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?,
    ): Cursor = MatrixCursor(projection!!).also { cursor ->
        rows.forEach { row -> cursor.addRow(projection.map { row[it] }) }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri = error("The app must never write to MediaStore")
    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = error("The app must never delete media")
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int =
        error("The app must never change media")
}
