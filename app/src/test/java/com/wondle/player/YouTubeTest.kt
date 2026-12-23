package com.wondle.player

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.wondle.player.data.db.PlaybackState
import com.wondle.player.data.db.PlayerDatabase
import com.wondle.player.data.youtube.AudioStream
import com.wondle.player.data.youtube.OnlineSong
import com.wondle.player.data.youtube.StreamCache
import com.wondle.player.data.youtube.StreamException
import com.wondle.player.data.youtube.parseSearchResults
import com.wondle.player.data.youtube.parseStream
import com.wondle.player.data.youtube.savedVideoId
import com.wondle.player.playback.CoverBitmapLoader
import com.wondle.player.playback.ErrorSkipper
import com.wondle.player.playback.QueueStore
import com.wondle.player.playback.StreamErrorPolicy
import com.wondle.player.playback.YouTubeDataSource
import com.wondle.player.playback.coverOf
import com.wondle.player.playback.newMediaId
import com.wondle.player.playback.nextRepeatMode
import com.wondle.player.playback.toMediaItem
import com.wondle.player.playback.toOnlineSong
import com.wondle.player.playback.toQueueItem
import com.wondle.player.playback.trackIdOf
import com.wondle.player.playback.videoIdOf
import com.wondle.player.ui.pixel.BigCover
import com.wondle.player.ui.pixel.CoverColors
import com.wondle.player.ui.pixel.patternCover
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/** Searching and playing, with a made-up YouTube. */
@RunWith(RobolectricTestRunner::class)
class YouTubeTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val song = OnlineSong("dQw4w9WgXcQ", "Paper Weather", "Nour", 200_000)
    private val future = System.currentTimeMillis() + 6 * 60 * 60 * 1_000L

    /** Two seconds of silence. Addresses in [refused] answer with "403 Forbidden". */
    private class FakeWeb(val refused: Set<String> = emptySet()) : DataSource {
        val opened = mutableListOf<DataSpec>()
        private val sound = ByteBuffer.allocate(44 + 32_000).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + 32_000).put("WAVEfmt ".toByteArray()).putInt(16)
            putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(32_000)
        }.array()
        private var uri: Uri? = null
        private var at = 0

        override fun open(dataSpec: DataSpec): Long {
            opened += dataSpec
            uri = dataSpec.uri
            if ("${dataSpec.uri}" in refused) throw InvalidResponseCodeException(403, "Forbidden", null, emptyMap(), dataSpec, ByteArray(0))
            at = dataSpec.position.toInt()
            return (sound.size - at).toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (at >= sound.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, sound.size - at)
            sound.copyInto(buffer, offset, at, at + count)
            at += count
            return count
        }

        override fun getUri() = uri
        override fun close() = Unit
        override fun addTransferListener(transferListener: TransferListener) = Unit
    }

    private fun source(web: DataSource, streams: StreamCache) = YouTubeDataSource(DefaultDataSource(context, false), web, streams)

    @Test fun `search results are read, and everything but songs is left out`() {
        val output = """
            WARNING: something
            {"id": "dQw4w9WgXcQ", "title": "Paper Weather", "duration": 212.4, "channel": "Nour"}
            {"id": "aaaaaaaaaaa", "title": "Live now", "duration": null, "channel": "News"}
            {"id": "UCabcdefghijklmnopqrstuv", "title": "A channel", "duration": 10}
            {"id": "bbbbbbbbbbb", "title": "No channel", "duration": 60, "channel": null, "uploader": "Someone"}
            {"id": "ccccccccccc", "title": null, "duration": 60}
            {"id": "dQw4w9WgXcQ", "title": "Again", "duration": 212}
            {broken
        """.trimIndent()
        assertEquals(
            listOf(OnlineSong("dQw4w9WgXcQ", "Paper Weather", "Nour", 212_400), OnlineSong("bbbbbbbbbbb", "No channel", "Someone", 60_000)),
            parseSearchResults(output),
        )
        assertEquals(emptyList<OnlineSong>(), parseSearchResults(""))
    }

    @Test fun `only YouTube's own servers are accepted for sound`() {
        val stream = parseStream("https://rr3---sn-x.googlevideo.com/videoplayback?expire=1900000000&id=1 {\"User-Agent\": \"Test\"}\n")!!
        assertEquals("https://rr3---sn-x.googlevideo.com/videoplayback?expire=1900000000&id=1", stream.url)
        assertEquals(mapOf("User-Agent" to "Test"), stream.headers)
        assertEquals(1_900_000_000_000, stream.expiresAtMs)
        for (bad in listOf("", "NA {}", "http://a.googlevideo.com/x {}", "https://example.com/?googlevideo.com {}", "https://evilgooglevideo.com/ {}")) {
            assertNull(bad, parseStream(bad))
        }
    }

    @Test fun `addresses are remembered until they run out`() {
        var now = 0L
        var lookups = 0
        val cache = StreamCache({ AudioStream("https://a.googlevideo.com/${++lookups}", emptyMap(), now + 3_600_000) }, { now })
        repeat(3) { cache.get("a") }
        assertEquals(1, lookups)
        now = 3_500_000 // Almost over: too late to start a song with it
        cache.get("a")
        assertEquals(2, lookups)
        cache.forget("a")
        cache.get("a")
        assertEquals(3, lookups)
    }

    @Test fun `two at once share one lookup, and a stopped one doesn't spoil it for the other`() {
        val lookups = AtomicInteger()
        val cache = StreamCache({ id ->
            lookups.incrementAndGet()
            Thread.sleep(300) // Throws when interrupted, as yt-dlp does
            AudioStream("https://a.googlevideo.com/$id", emptyMap(), future)
        })
        val answers = ConcurrentLinkedQueue<String>()
        List(2) { thread { answers += cache.get("a").url } }.forEach { it.join() }
        assertEquals(1, lookups.get())
        assertEquals(2, answers.size)

        val stopped = thread { try { cache.get("b") } catch (_: InterruptedException) { } }
        while (lookups.get() < 2) Thread.sleep(5)
        val waiting = thread { answers += cache.get("b").url }
        Thread.sleep(50)
        stopped.interrupt()
        waiting.join()
        assertEquals("https://a.googlevideo.com/b", answers.last())
    }

    @Test fun `a refused address is looked up again, but only once`() {
        var lookups = 0
        val streams = StreamCache({ AudioStream("https://a.googlevideo.com/${++lookups}", mapOf("User-Agent" to "Test"), future) })
        val web = FakeWeb(refused = setOf("https://a.googlevideo.com/1"))
        source(web, streams).open(DataSpec(song.toMediaItem().localConfiguration!!.uri))
        assertEquals(2, lookups)
        assertEquals("Test", web.opened.last().httpRequestHeaders["User-Agent"])

        lookups = 10
        val alwaysRefused = FakeWeb(refused = List(20) { "https://a.googlevideo.com/$it" }.toSet())
        try {
            source(alwaysRefused, StreamCache({ AudioStream("https://a.googlevideo.com/${++lookups}", emptyMap(), future) }))
                .open(DataSpec(song.toMediaItem().localConfiguration!!.uri))
            fail()
        } catch (_: StreamException) {
            assertEquals(12, lookups)
        }
    }

    @Test fun `songs from YouTube keep their details in the queue`() {
        val item = song.toMediaItem()
        assertEquals(song, item.toOnlineSong())
        assertEquals("dQw4w9WgXcQ", item.toQueueItem().videoId)
        assertNull(trackIdOf(item.mediaId))
        assertNull(videoIdOf(newMediaId(5)))
        assertNull(videoIdOf("yt-../../etc:1"))
        assertEquals("dQw4w9WgXcQ", savedVideoId("/storage/emulated/0/Music/Player/Song [Live] [dQw4w9WgXcQ].m4a"))
        assertNull(savedVideoId("/storage/emulated/0/Music/Song [Live].mp3"))
    }

    @Test fun `the notification shows the same picture as the player`() {
        assertEquals(song.cover, coverOf(song.toMediaItem().mediaMetadata.artworkUri!!))
        assertEquals(7L, coverOf(track(7).toMediaItem().mediaMetadata.artworkUri!!)?.trackId)
        assertNull(coverOf(Uri.parse("https://example.com/picture")))

        val source = patternCover("Blue")
        val loader = CoverBitmapLoader(CoroutineScope(Dispatchers.Default)) { BigCover(source, CoverColors.of(source)) }
        val picture = loader.loadBitmap(track(7).toMediaItem().mediaMetadata.artworkUri!!).get(20, TimeUnit.SECONDS)
        assertEquals(512, picture.width)
        assertEquals(picture.getPixel(0, 0), picture.getPixel(7, 7)) // One big pixel
    }

    @Test fun `repeat goes through its three modes`() {
        val modes = generateSequence(Player.REPEAT_MODE_OFF, ::nextRepeatMode).take(4).toList()
        assertEquals(listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL, Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_OFF), modes)
    }

    @Test fun `a mixed queue survives a restart`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, PlayerDatabase::class.java).build()
        try {
            db.trackDao().upsert(listOf(track(1), track(2)))
            val items = listOf(track(1).toMediaItem(), song.toMediaItem(), track(2).toMediaItem())
            val ids = items.map { it.mediaId }
            val store = QueueStore(db.queueDao(), context)
            store.saveQueue(ids, ids.reversed(), PlaybackState(ids[1], 9_000, true, Player.REPEAT_MODE_OFF), listOf(song))
            db.trackDao().deleteByIds(listOf(1))
            val loaded = QueueStore(db.queueDao(), context).load()!!
            assertEquals(ids.drop(1), loaded.items.map { it.mediaId })
            assertEquals(song, loaded.items[0].toOnlineSong())
            assertEquals(0, loaded.index)
            assertEquals(9_000, loaded.positionMs)
            assertEquals(listOf(ids[2], ids[1]), loaded.originalOrder)
        } finally {
            db.close()
        }
    }

    private fun play(web: DataSource, streams: StreamCache, vararg songs: OnlineSong, check: (ExoPlayer, List<String>) -> Unit) {
        val sources = DefaultMediaSourceFactory(DataSource.Factory { source(web, streams) }).setLoadErrorHandlingPolicy(StreamErrorPolicy())
        val player = ExoPlayer.Builder(context, sources).build()
        try {
            val messages = mutableListOf<String>()
            player.addListener(ErrorSkipper(player, messages::add))
            player.setMediaItems(songs.map { it.toMediaItem() })
            player.prepare()
            player.play()
            check(player, messages)
        } finally {
            player.release()
        }
    }

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            assertTrue("Timed out", System.currentTimeMillis() < end)
            // The player waits for its clock, which only moves when it is told to.
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            Thread.sleep(5)
        }
    }

    @Test fun `the player plays a video's sound`() =
        play(FakeWeb(), StreamCache({ AudioStream("https://a.googlevideo.com/1", emptyMap(), future) }), song) { player, messages ->
            waitUntil { player.playbackState == Player.STATE_READY }
            assertEquals(emptyList<String>(), messages)
            assertEquals("Paper Weather", player.mediaMetadata.title)
        }

    @Test fun `a video that isn't available is skipped`() {
        val gone = OnlineSong("aaaaaaaaaaa", "Gone", null, 1_000)
        val lookups = mutableListOf<String>()
        val streams = StreamCache({
            lookups += it
            if (it == gone.videoId) throw StreamException("This video isn't available.")
            AudioStream("https://a.googlevideo.com/1", emptyMap(), future)
        })
        play(FakeWeb(), streams, gone, song) { player, messages ->
            waitUntil { player.currentMediaItemIndex == 1 && player.playbackState == Player.STATE_READY }
            assertEquals(listOf("Skipped “Gone”: This video isn't available."), messages)
            assertEquals(1, lookups.count { it == gone.videoId }) // Not tried again and again
        }
    }

    @Test fun `without a connection it stops instead of skipping everything`() {
        val streams = StreamCache({ throw StreamException("Couldn't reach YouTube. Check your connection.", noConnection = true) })
        play(FakeWeb(), streams, song, song) { player, messages ->
            waitUntil { messages.isNotEmpty() }
            assertEquals(listOf("Couldn't reach YouTube. Check your connection."), messages)
            assertEquals(0, player.currentMediaItemIndex)
        }
    }
}
