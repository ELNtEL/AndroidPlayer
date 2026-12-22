package com.wondle.player.eq

import java.nio.ByteBuffer

/**
 * The C++ functions in eq_jni.cpp. `external` means the body lives in the native library, and
 * JNI (Java Native Interface) is the mechanism that connects the two.
 */
object NativeEq {
    init {
        // Tests on a PC point this at a desktop build of the same C++ code.
        val desktopBuild = System.getProperty("player.eq.library")
        if (desktopBuild != null) System.load(desktopBuild) else System.loadLibrary("playereq")
    }

    external fun create(): Long
    external fun setParams(handle: Long, params: DoubleArray)
    external fun configure(handle: Long, sampleRate: Int, channels: Int)
    external fun reset(handle: Long)
    external fun process(handle: Long, input: ByteBuffer, inputOffset: Int, output: ByteBuffer, frames: Int): Int
    external fun drain(handle: Long, output: ByteBuffer): Int
    external fun pendingFrames(handle: Long): Int
    external fun sampleRate(handle: Long): Int
    external fun framesProcessed(handle: Long): Long
    external fun setSpectrumActive(handle: Long, active: Boolean)
    external fun spectrum(handle: Long, delayFrames: Int, outDb: FloatArray)
    external fun curve(params: DoubleArray, sampleRate: Double, frequencies: FloatArray, outDb: FloatArray)
    external fun appliedPreamp(params: DoubleArray, sampleRate: Double): Double
}

/** One native engine, kept for the life of the app and shared by the player and the EQ screen. */
class EqEngine {
    val handle: Long = NativeEq.create()

    /** Time between processing a sample and hearing it. Written by the audio sink. */
    @Volatile
    var outputDelayUs: Long = 0

    val sampleRate: Int get() = NativeEq.sampleRate(handle)
    val framesProcessed: Long get() = NativeEq.framesProcessed(handle)

    /** The lock only keeps callers here apart. The audio thread never takes it. */
    @Synchronized
    fun setState(state: EqState) = NativeEq.setParams(handle, state.toNative())

    fun setSpectrumActive(active: Boolean) = NativeEq.setSpectrumActive(handle, active)

    fun spectrum(outDb: FloatArray) =
        NativeEq.spectrum(handle, (outputDelayUs * sampleRate / 1_000_000).toInt(), outDb)

    companion object {
        fun curve(settings: EqSettings, sampleRate: Int, frequencies: FloatArray): FloatArray =
            FloatArray(frequencies.size).also {
                NativeEq.curve(EqState(settings).toNative(), sampleRate.toDouble(), frequencies, it)
            }

        fun appliedPreampDb(settings: EqSettings, sampleRate: Int): Double =
            NativeEq.appliedPreamp(EqState(settings).toNative(), sampleRate.toDouble())
    }
}
