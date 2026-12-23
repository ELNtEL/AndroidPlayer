package com.wondle.player.ui.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.wondle.player.data.db.Track
import com.wondle.player.data.youtube.OnlineSong
import com.wondle.player.playback.KEY_SHUFFLED
import com.wondle.player.playback.PlaybackService
import com.wondle.player.playback.QueueItem
import com.wondle.player.playback.SET_SHUFFLED
import com.wondle.player.playback.nextRepeatMode
import com.wondle.player.playback.toMediaItem
import com.wondle.player.playback.toQueueItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class PlayerUiState(
    val queue: List<QueueItem> = emptyList(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
    /** Waiting for sound to arrive, which takes some seconds for songs from YouTube. */
    val isLoading: Boolean = false,
    val durationMs: Long = 0,
    val shuffled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
) {
    val current: QueueItem? get() = queue.getOrNull(index)
}

/**
 * The UI's view of the player. A MediaController is a remote control: it sends commands to the
 * session in PlaybackService and receives its state.
 */
class PlayerViewModel(private val context: Context) : ViewModel() { // Given the application context
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var pending: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var lastPositionMs = 0L

    /** Connected only while the app is visible, so the service can stop when it isn't needed. */
    fun connect() {
        if (pending != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                    _state.value = _state.value.copy(shuffled = extras.getBoolean(KEY_SHUFFLED))
                }

                override fun onDisconnected(controller: MediaController) = disconnect()
            })
            .buildAsync()
        pending = future
        future.addListener(
            {
                if (pending === future && !future.isCancelled) {
                    runCatching { future.get() }
                        .onSuccess(::onConnected)
                        .onFailure { pending = null }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun disconnect() {
        controller?.let { lastPositionMs = it.currentPosition }
        controller = null
        val future = pending
        pending = null
        future?.let(MediaController::releaseFuture)
    }

    override fun onCleared() = disconnect()

    private fun onConnected(newController: MediaController) {
        controller = newController
        newController.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) =
                publish(newController, queueChanged = events.contains(Player.EVENT_TIMELINE_CHANGED))
        })
        publish(newController, queueChanged = true)
    }

    private fun publish(c: MediaController, queueChanged: Boolean) {
        val queue = if (queueChanged) {
            List(c.mediaItemCount) { c.getMediaItemAt(it).toQueueItem() }
        } else {
            _state.value.queue
        }
        _state.value = PlayerUiState(
            queue = queue,
            index = c.currentMediaItemIndex,
            // "Wants to play" rather than "is producing sound", so the button doesn't flicker.
            isPlaying = c.playWhenReady && c.playbackState != Player.STATE_IDLE &&
                c.playbackState != Player.STATE_ENDED,
            isLoading = c.playWhenReady && c.playbackState == Player.STATE_BUFFERING,
            durationMs = c.duration.takeIf { it != C.TIME_UNSET && it > 0 }
                ?: queue.getOrNull(c.currentMediaItemIndex)?.durationMs ?: 0,
            shuffled = c.sessionExtras.getBoolean(KEY_SHUFFLED),
            repeatMode = c.repeatMode,
        )
    }

    fun positionMs(): Long = controller?.currentPosition ?: lastPositionMs

    /** Runs once connected, so a tap during startup isn't lost. */
    private fun withController(action: suspend (MediaController) -> Unit) {
        connect()
        viewModelScope.launch {
            val connected = runCatching { pending?.await() }.getOrNull() ?: return@launch
            action(connected)
        }
    }

    fun play(tracks: List<Track>, index: Int) = withController { it.playNew(tracks, index) }

    fun shuffleAll(tracks: List<Track>) = withController {
        if (tracks.isEmpty()) return@withController
        it.sendShuffled(true)
        it.playNew(tracks, tracks.indices.random())
    }

    private suspend fun MediaController.playNew(tracks: List<Track>, index: Int) {
        playNew(withContext(Dispatchers.Default) { tracks.map { it.toMediaItem() } }, index)
    }

    private fun MediaController.playNew(items: List<MediaItem>, index: Int) {
        setMediaItems(items, index, C.TIME_UNSET)
        prepare()
        play()
    }

    private suspend fun MediaController.sendShuffled(shuffled: Boolean) {
        sendCustomCommand(SET_SHUFFLED, Bundle().apply { putBoolean(KEY_SHUFFLED, shuffled) }).await()
    }

    fun playNext(tracks: List<Track>) = withController {
        it.addMediaItems(if (it.mediaItemCount == 0) 0 else it.currentMediaItemIndex + 1, tracks.map { t -> t.toMediaItem() })
    }

    fun addToQueue(tracks: List<Track>) = withController { it.addMediaItems(tracks.map { t -> t.toMediaItem() }) }

    fun playOnline(song: OnlineSong) = play(listOf(song), emptyMap(), 0)

    /** Songs that are in [saved], by video ID, play from the phone. */
    fun play(songs: List<OnlineSong>, saved: Map<String, Track>, index: Int) = withController {
        it.playNew(songs.map { song -> saved[song.videoId]?.toMediaItem() ?: song.toMediaItem() }, index)
    }

    fun playOnlineNext(song: OnlineSong) = withController {
        it.addMediaItem(if (it.mediaItemCount == 0) 0 else it.currentMediaItemIndex + 1, song.toMediaItem())
    }

    fun addOnlineToQueue(song: OnlineSong) = withController { it.addMediaItem(song.toMediaItem()) }

    fun togglePlay() = withController {
        if (_state.value.isPlaying) {
            it.pause()
        } else {
            if (it.playbackState == Player.STATE_ENDED) it.seekToDefaultPosition(0)
            it.prepare() // Does nothing if already prepared; needed for a restored queue
            it.play()
        }
    }

    fun next() = withController { it.seekToNext() }

    fun previous() = withController { it.seekToPrevious() }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    fun toggleShuffle() = withController { it.sendShuffled(!_state.value.shuffled) }

    fun cycleRepeat() = withController {
        it.repeatMode = nextRepeatMode(it.repeatMode)
    }

    fun playAt(index: Int) = withController {
        it.seekToDefaultPosition(index)
        it.prepare()
        it.play()
    }

    /** Finds the item by id, because the queue may have moved on since the screen was drawn. */
    fun move(mediaId: String, toIndex: Int) = withController {
        val from = _state.value.queue.indexOfFirst { item -> item.mediaId == mediaId }
        if (from >= 0 && from != toIndex) it.moveMediaItem(from, toIndex)
    }

    fun remove(mediaId: String) = withController {
        val index = _state.value.queue.indexOfFirst { item -> item.mediaId == mediaId }
        if (index >= 0) it.removeMediaItem(index)
    }

    fun clearUpcoming() = withController {
        if (it.currentMediaItemIndex + 1 < it.mediaItemCount) {
            it.removeMediaItems(it.currentMediaItemIndex + 1, it.mediaItemCount)
        }
    }
}
