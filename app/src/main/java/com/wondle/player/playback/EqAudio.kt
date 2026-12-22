package com.wondle.player.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.wondle.player.eq.EqEngine
import com.wondle.player.eq.NativeEq
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Passes decoded audio through the C++ equalizer. All methods run on the playback thread.
 *
 * It is always active, even with the EQ off: bypass happens inside the engine as a short
 * crossfade. Activating a processor needs a flush, which would interrupt the music.
 *
 * Quality: Media3 hands custom processors 16-bit audio only. 24-bit and 32-bit files lose their
 * extra bits just before this point, so hi-res files play with 16-bit resolution (about 96 dB of
 * dynamic range). Their sample rate is kept. 16-bit and lossy files lose nothing on the way in.
 */
@OptIn(UnstableApi::class)
class EqAudioProcessor(private val engine: EqEngine) : BaseAudioProcessor() {
    private var configuredFormat = AudioFormat.NOT_SET
    private var jumped = true
    private var scratch: ByteBuffer = ByteBuffer.allocateDirect(0)

    /** Playback will continue somewhere else, so past audio must not ring on into it. */
    fun onSeek() {
        jumped = true
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount > 8) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    /** Media3 also calls this between gapless tracks, where the filters must carry on undisturbed. */
    override fun onFlush(streamMetadata: StreamMetadata) {
        if (inputAudioFormat != configuredFormat) {
            configuredFormat = inputAudioFormat
            NativeEq.configure(engine.handle, inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        } else if (jumped) {
            NativeEq.reset(engine.handle)
        }
        jumped = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        var source = inputBuffer
        var offset = inputBuffer.position()
        if (!inputBuffer.isDirect) {
            // C++ can only reach memory outside the Java heap. Decoders normally use that already.
            if (scratch.capacity() < size) scratch = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
            scratch.clear()
            scratch.put(inputBuffer.duplicate())
            source = scratch
            offset = 0
        }
        val frames = NativeEq.process(engine.handle, source, offset, output, size / inputAudioFormat.bytesPerFrame)
        check(frames >= 0) { "The equalizer could not read the audio buffer" }
        inputBuffer.position(inputBuffer.limit())
        output.position(0)
        output.limit(frames * inputAudioFormat.bytesPerFrame)
    }

    // The limiter looks 1.5 ms ahead, so that much audio is still inside when a track ends.
    override fun getOutput(): ByteBuffer {
        if (super.isEnded()) {
            val pending = NativeEq.pendingFrames(engine.handle)
            if (pending > 0) {
                val output = replaceOutputBuffer(pending * inputAudioFormat.bytesPerFrame)
                output.limit(NativeEq.drain(engine.handle, output) * inputAudioFormat.bytesPerFrame)
            }
        }
        return super.getOutput()
    }

    override fun isEnded(): Boolean = super.isEnded() && NativeEq.pendingFrames(engine.handle) == 0

    override fun onReset() {
        configuredFormat = AudioFormat.NOT_SET
        jumped = true
    }
}

/** Tells the processor about real seeks, and measures how far ahead of the speaker it runs. */
@OptIn(UnstableApi::class)
class EqAudioSink(sink: AudioSink, private val processor: EqAudioProcessor, private val engine: EqEngine) :
    ForwardingAudioSink(sink) {
    private var writtenUpToUs = C.TIME_UNSET

    override fun flush() {
        processor.onSeek()
        writtenUpToUs = C.TIME_UNSET
        super.flush()
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean =
        super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount).also { handled ->
            if (handled) writtenUpToUs = presentationTimeUs
        }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        super.getCurrentPositionUs(sourceEnded).also { heard ->
            if (heard != AudioSink.CURRENT_POSITION_NOT_SET && writtenUpToUs != C.TIME_UNSET) {
                engine.outputDelayUs = (writtenUpToUs - heard).coerceIn(0, 1_000_000)
            }
        }
}

@OptIn(UnstableApi::class)
class EqRenderersFactory(
    context: Context,
    private val engine: EqEngine,
    private val afterEq: List<AudioProcessor> = emptyList(),
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink {
        val processor = EqAudioProcessor(engine)
        val sink = DefaultAudioSink.Builder(context)
            .setAudioProcessors((listOf(processor) + afterEq).toTypedArray())
            // Float output makes Media3 skip custom processors for hi-res files, which would
            // silently switch the equalizer off. Whatever was requested, keep it disabled.
            .setEnableFloatOutput(false)
            // A shorter buffer than the default 250-750 ms, so EQ changes are heard quickly.
            .setAudioTrackBufferSizeProvider(
                DefaultAudioTrackBufferSizeProvider.Builder()
                    .setMinPcmBufferDurationUs(120_000)
                    .setMaxPcmBufferDurationUs(250_000)
                    .build(),
            )
            .build()
        return EqAudioSink(sink, processor, engine)
    }
}
