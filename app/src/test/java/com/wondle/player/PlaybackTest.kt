package com.wondle.player

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.wondle.player.data.db.PlaybackState
import com.wondle.player.data.db.PlayerDatabase
import com.wondle.player.playback.ErrorSkipper
import com.wondle.player.playback.QueueManager
import com.wondle.player.playback.QueueStore
import com.wondle.player.playback.newMediaId
import com.wondle.player.playback.toMediaItem
import com.wondle.player.playback.toQueueItem
import com.wondle.player.playback.trackIdOf
import com.wondle.player.playback.unshuffled
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Uses a real ExoPlayer, running on this PC. */
@RunWith(RobolectricTestRunner::class)
class PlaybackTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val player = ExoPlayer.Builder(context).build()
    private val queue = QueueManager(player, Random(1))
    private val ids get() = queue.items().map { it.mediaId }

    private fun items(count: Int) = List(count) { MediaItem.Builder().setMediaId("$it:$it").setUri("file:///none/$it").build() }

    @After fun release() = player.release()

    @Test fun `unshuffling puts added songs after the song they followed`() {
        assertEquals(
            listOf("a", "b", "c", "x", "y", "d"),
            unshuffled(current = listOf("c", "x", "y", "a", "d", "b"), original = listOf("a", "b", "gone", "c", "d")),
        )
        assertEquals(listOf("x", "a"), unshuffled(listOf("x", "a"), listOf("a")))
    }

    @Test fun `shuffle keeps the current song and its position, and undoes itself`() {
        player.setMediaItems(items(500), 42, 7_000)
        val before = ids
        queue.setShuffled(true)
        assertEquals("42:42", player.currentMediaItem?.mediaId)
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals(7_000, player.currentPosition)
        assertNotEquals(before, ids)
        assertEquals(before.toSet(), ids.toSet())

        player.removeMediaItem(player.mediaItemCount - 1)
        queue.setShuffled(false)
        assertEquals("42:42", player.currentMediaItem?.mediaId)
        assertEquals(7_000, player.currentPosition)
        assertEquals(before.filter { it in ids }, ids)
        assertEquals(499, ids.size)
    }

    @Test fun `shuffle copes with empty and single-song queues`() {
        queue.setShuffled(true)
        queue.setShuffled(false)
        player.setMediaItems(items(1))
        queue.setShuffled(true)
        queue.setShuffled(false)
        assertEquals(listOf("0:0"), ids)
        assertFalse(queue.isShuffled)
    }

    @Test fun `a new queue is shuffled when shuffle is already on`() {
        queue.setShuffled(true)
        val (arranged, index) = queue.arrangeNew(items(50), 20)
        assertEquals(0, index)
        assertEquals("20:20", arranged.first().mediaId)
        player.setMediaItems(arranged, index, C.TIME_UNSET)
        queue.setShuffled(false)
        assertEquals(items(50).map { it.mediaId }, ids)
        assertEquals(20, player.currentMediaItemIndex)
    }

    @Test fun `queue survives a restart, without songs deleted meanwhile`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, PlayerDatabase::class.java).build()
        try {
            val store = QueueStore(db.queueDao(), context)
            assertNull(store.load())
            val tracks = List(4) { track(it.toLong()) }
            db.trackDao().upsert(tracks)
            val media = listOf(0, 1, 2, 3, 1).map { newMediaId(it.toLong()) } // Track 1 is queued twice.
            val shuffled = listOf(media[3], media[4], media[0], media[2], media[1])
            store.saveQueue(shuffled, media.take(4), PlaybackState(media[0], 61_000, true, Player.REPEAT_MODE_ALL))
            assertTrue(store.hasSavedQueue)

            db.trackDao().deleteByIds(listOf(3))
            val loaded = store.load()!!
            assertEquals(shuffled - media[3], loaded.items.map { it.mediaId })
            assertEquals(1, loaded.index)
            assertEquals(61_000, loaded.positionMs)
            assertEquals(media.take(3), loaded.originalOrder)
            assertEquals(Player.REPEAT_MODE_ALL, loaded.repeatMode)

            db.trackDao().deleteByIds(listOf(0)) // The current song itself is gone.
            assertEquals(0, store.load()!!.positionMs)
        } finally {
            db.close()
        }
    }

    @Test fun `media items carry what the screens need`() {
        val item = track(9, "T", null, "Al").toMediaItem().toQueueItem()
        assertEquals("T", item.title)
        assertNull(item.artist)
        assertEquals(200_000, item.durationMs)
        assertEquals(9L, item.cover.trackId)
        assertEquals(9L, trackIdOf(item.mediaId))
        assertNull(trackIdOf("file:///etc/passwd"))
    }

    @Test fun `damaged and missing files are skipped, and a good file then plays`() {
        val messages = mutableListOf<String>()
        player.addListener(ErrorSkipper(player, messages::add))
        val garbage = tempFile("bad.mp3", ByteArray(5_000) { 0x5A })
        val good = tempFile("good.wav", wav(seconds = 1))
        player.setMediaItems(listOf(Uri.parse("file:///gone.flac"), garbage, good).map(MediaItem::fromUri))
        player.prepare()
        player.play()
        waitUntil { player.currentMediaItemIndex == 2 && player.playbackState == Player.STATE_READY }
        assertEquals(2, messages.size)
        assertTrue(messages.all { it.startsWith("Skipped") })
        assertTrue(player.playWhenReady)
    }

    @Test fun `gives up when every file fails`() {
        val messages = mutableListOf<String>()
        player.addListener(ErrorSkipper(player, messages::add))
        player.repeatMode = Player.REPEAT_MODE_ALL // Would otherwise loop forever.
        player.setMediaItems(items(3))
        player.prepare()
        player.play()
        waitUntil { messages.lastOrNull()?.startsWith("Couldn't play") == true }
        assertEquals(10, messages.size)
        assertEquals(Player.STATE_IDLE, player.playbackState)
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out. Error: ${player.playerError}" }
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            Thread.sleep(5)
        }
    }

    private fun tempFile(name: String, bytes: ByteArray): Uri =
        Uri.fromFile(File(context.cacheDir, name).apply { writeBytes(bytes) })

    private fun wav(seconds: Int): ByteArray {
        val rate = 44_100
        val dataSize = rate * seconds * 4
        return ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataSize); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(2); putInt(rate); putInt(rate * 4); putShort(4); putShort(16)
            put("data".toByteArray()); putInt(dataSize)
        }.array()
    }
}
