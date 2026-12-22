package com.wondle.player.playback

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.wondle.player.data.youtube.StreamException

/** Skips songs that can't be played, and gives up when nothing seems to play. */
class ErrorSkipper(private val player: Player, private val report: (String) -> Unit) : Player.Listener {
    private var failuresInARow = 0

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) failuresInARow = 0
    }

    override fun onPlayerError(error: PlaybackException) {
        val item = player.currentMediaItem
        val title = item?.mediaMetadata?.title ?: "this file"
        val problem = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<StreamException>().firstOrNull()
        val online = item != null && videoIdOf(item.mediaId) != null
        if (online && (problem == null || problem.noConnection)) {
            // The connection is the problem, not the song. Stay here, so Play tries it again.
            failuresInARow = 0
            report(problem?.message ?: "Lost the connection to YouTube. Press Play to try again.")
            return
        }
        failuresInARow++
        if (player.hasNextMediaItem() && failuresInARow < MAX_FAILURES) {
            report("Skipped “$title”: ${problem?.message ?: "the file can't be played"}")
            player.seekToNextMediaItem()
            player.prepare() // An error stops the player, and preparing starts it again.
        } else {
            failuresInARow = 0
            report("Couldn't play “$title”" + problem?.message?.let { ": $it" }.orEmpty())
        }
    }

    private companion object {
        const val MAX_FAILURES = 10
    }
}
