package com.wondle.player

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.test.core.app.ApplicationProvider
import com.wondle.player.eq.EqBand
import com.wondle.player.eq.EqEngine
import com.wondle.player.eq.EqSettings
import com.wondle.player.eq.EqState
import com.wondle.player.eq.FilterType
import com.wondle.player.playback.EqRenderersFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Plays real files with a real ExoPlayer and the real C++ engine, and measures what comes out. */
@RunWith(RobolectricTestRunner::class)
class EqPlaybackTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun load() = DesktopEq.load()

    /** Records the audio leaving the equalizer. Runs on the playback thread. */
    private class Recorder : TeeAudioProcessor.AudioBufferSink {
        private val bytes = ByteArrayOutputStream()
        var encoding = 0
        var rate = 0

        @Synchronized override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            this.encoding = encoding
            rate = sampleRateHz
        }

        @Synchronized override fun handleBuffer(buffer: ByteBuffer) {
            val copy = ByteArray(buffer.remaining())
            buffer.duplicate().get(copy)
            bytes.write(copy)
        }

        @Synchronized fun clear() = bytes.reset()

        /** Left channel. */
        @Synchronized fun samples(): IntArray {
            val shorts = ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            return IntArray(shorts.remaining() / 2) { shorts.get(it * 2).toInt() }
        }
    }

    private fun play(files: List<File>, state: EqState, during: (ExoPlayer, Recorder) -> Unit = { _, _ -> }): Recorder {
        val engine = EqEngine().apply { setState(state) }
        val recorder = Recorder()
        val player = ExoPlayer.Builder(context, EqRenderersFactory(context, engine, listOf(TeeAudioProcessor(recorder)))).build()
        try {
            player.setMediaItems(files.map { MediaItem.fromUri(Uri.fromFile(it)) })
            player.prepare()
            player.play()
            during(player, recorder)
            waitUntil(player) { player.playbackState == Player.STATE_ENDED }
            assertTrue("The equalizer was skipped", engine.framesProcessed > 0)
            assertEquals(C.ENCODING_PCM_16BIT, recorder.encoding)
            return recorder
        } finally {
            player.release()
        }
    }

    private fun waitUntil(player: Player, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out in state ${player.playbackState}: ${player.playerError}" }
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            Thread.sleep(2)
        }
    }

    private fun sine(frames: Int, rate: Int, frequency: Double = 1_000.0, amplitude: Double = 0.25) =
        DoubleArray(frames) { amplitude * sin(2 * PI * frequency * it / rate) }

    private fun wav(name: String, samples: DoubleArray, rate: Int = 44_100, bytesPerSample: Int = 2): File {
        val frame = bytesPerSample * 2
        val data = samples.size * frame
        val out = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(2); putInt(rate); putInt(rate * frame)
            putShort(frame.toShort()); putShort((bytesPerSample * 8).toShort())
            put("data".toByteArray()); putInt(data)
            val scale = if (bytesPerSample == 2) 32_768.0 else 8_388_608.0
            for (sample in samples) {
                val value = (sample * scale).roundToInt()
                repeat(2) { for (b in 0 until bytesPerSample) put((value shr (8 * b)).toByte()) }
            }
        }
        return File(context.cacheDir, name).apply { writeBytes(out.array()) }
    }

    private fun levelDb(samples: IntArray): Double {
        val middle = samples.drop(samples.size / 4).take(samples.size / 2)
        return 10 * log10(middle.sumOf { (it / 32_768.0) * (it / 32_768.0) } / middle.size)
    }

    private fun bands(vararg bands: EqBand) = EqState(EqSettings(bands.toList(), autoPreamp = false))

    private val boost = bands(EqBand(FilterType.Peak, 1_000.0, 6.0, 1.0))

    @Test fun `a 16-bit file gets exactly the gain the curve promises`() {
        val out = play(listOf(wav("a.wav", sine(66_150, 44_100))), boost).samples()
        assertEquals(66_150, out.size) // Nothing lost at the end, although the limiter looks ahead.
        val expected = 20 * log10(0.25 / sqrt(2.0)) + 6
        assertEquals(expected, levelDb(out), 0.02)
    }

    @Test fun `a flat equalizer changes nothing, bit for bit`() {
        val input = sine(44_100, 44_100, 997.0, 0.99)
        val out = play(listOf(wav("flat.wav", input)), EqState()).samples()
        assertEquals(input.map { (it * 32_768).roundToInt() }, out.toList())
    }

    @Test fun `hi-res files are equalized too`() {
        val recorder = play(listOf(wav("hires.wav", sine(96_000, 96_000), 96_000, bytesPerSample = 3)), boost)
        assertEquals(96_000, recorder.rate)
        assertEquals(96_000, recorder.samples().size)
        assertEquals(20 * log10(0.25 / sqrt(2.0)) + 6, levelDb(recorder.samples()), 0.02)
    }

    @Test fun `songs join without a gap or a click`() {
        val whole = sine(66_150, 44_100, 80.0, 0.3)
        val state = bands(EqBand(FilterType.LowShelf, 100.0, 9.0, 0.7), EqBand(FilterType.Peak, 80.0, -4.0, 8.0))
        val expected = play(listOf(wav("whole.wav", whole)), state).samples()
        val joined = play(
            listOf(wav("one.wav", whole.copyOfRange(0, 30_011)), wav("two.wav", whole.copyOfRange(30_011, whole.size))),
            state,
        ).samples()
        assertEquals(expected.size, joined.size)
        // Each run has its own dither noise, so allow the last bits to differ.
        val worst = expected.indices.maxOf { abs(expected[it] - joined[it]) }
        assertTrue("Largest difference was $worst", worst <= 3)
    }

    @Test fun `after a seek, the old sound does not ring on`() {
        // Loud bass, then silence. A narrow boost keeps ringing for a long time.
        val file = wav("seek.wav", sine(88_200, 44_100, 40.0, 0.2) + DoubleArray(132_300))
        val out = play(listOf(file), bands(EqBand(FilterType.Peak, 40.0, 12.0, 10.0))) { player, recorder ->
            waitUntil(player) { recorder.samples().size > 8_000 }
            player.pause()
            player.seekTo(3_000)
            shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
            waitUntil(player) { player.playbackState == Player.STATE_READY }
            // Everything recorded from before the seek is loud, so keep only the end.
            player.play()
        }.samples()
        val afterSeek = out.takeLast(88_200)
        assertTrue("Still ringing at ${afterSeek.maxOf { abs(it) }}", afterSeek.all { abs(it) <= 2 })
        assertTrue(out.any { abs(it) > 3_000 })
    }
}
