package com.wondle.player.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest

sealed interface SleepSetting {
    data object Off : SleepSetting
    data object EndOfSong : SleepSetting
    data class At(val elapsedRealtimeMs: Long) : SleepSetting
}

/** Set by the UI, carried out by the playback service. */
class SleepTimer(private val now: () -> Long = SystemClock::elapsedRealtime) {
    private val _setting = MutableStateFlow<SleepSetting>(SleepSetting.Off)
    val setting: StateFlow<SleepSetting> = _setting.asStateFlow()

    fun startMinutes(minutes: Int) {
        _setting.value = SleepSetting.At(now() + minutes * 60_000L)
    }

    fun stopAfterSong() {
        _setting.value = SleepSetting.EndOfSong
    }

    fun cancel() {
        _setting.value = SleepSetting.Off
    }

    fun remainingMs(): Long? = (_setting.value as? SleepSetting.At)?.let { (it.elapsedRealtimeMs - now()).coerceAtLeast(0) }

    /** Clears "end of song" once it has happened. */
    val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) finishSong()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) finishSong()
        }

        private fun finishSong() {
            if (_setting.value == SleepSetting.EndOfSong) cancel()
        }
    }

    /** Runs for as long as the service lives. A changed or cancelled timer restarts the block. */
    @OptIn(UnstableApi::class)
    suspend fun run(player: ExoPlayer): Nothing = _setting.collectLatest { setting ->
        player.pauseAtEndOfMediaItems = setting == SleepSetting.EndOfSong
        if (setting !is SleepSetting.At) return@collectLatest
        try {
            while (true) {
                val left = setting.elapsedRealtimeMs - now()
                if (left <= 0) break
                // Fade out gently instead of stopping dead.
                player.volume = if (left < FADE_MS) left / FADE_MS.toFloat() else 1f
                delay(if (left < FADE_MS) 100 else minOf(1_000, left - FADE_MS + 1))
            }
            player.pause()
            cancel()
        } finally {
            player.volume = 1f
        }
    }

    private companion object {
        const val FADE_MS = 10_000L
    }
}
