package com.wondle.player.playback

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player

/** Skips damaged or deleted files, and gives up when nothing seems to play. */
class ErrorSkipper(private val player: Player, private val report: (String) -> Unit) : Player.Listener {
    private var failuresInARow = 0

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) failuresInARow = 0
    }

    override fun onPlayerError(error: PlaybackException) {
        val title = player.currentMediaItem?.mediaMetadata?.title ?: "this file"
        failuresInARow++
        if (player.hasNextMediaItem() && failuresInARow < MAX_FAILURES) {
            report("Skipped “$title”: the file can't be played")
            player.seekToNextMediaItem()
            player.prepare() // An error stops the player, and preparing starts it again.
        } else {
            failuresInARow = 0
            report("Couldn't play “$title”")
        }
    }

    private companion object {
        const val MAX_FAILURES = 10
    }
}
