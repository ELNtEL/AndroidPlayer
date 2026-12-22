package com.wondle.player.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.wondle.player.MainActivity
import com.wondle.player.PlayerApp
import com.wondle.player.R
import com.wondle.player.data.Cover
import com.wondle.player.data.db.PlaybackState
import com.wondle.player.data.trackUri
import com.wondle.player.ui.pixel.BigCover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Pressed in the notification or on the lock screen
private val TOGGLE_SHUFFLE = SessionCommand("com.wondle.player.TOGGLE_SHUFFLE", Bundle.EMPTY)
private val CYCLE_REPEAT = SessionCommand("com.wondle.player.CYCLE_REPEAT", Bundle.EMPTY)

fun nextRepeatMode(mode: Int): Int = when (mode) {
    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
    else -> Player.REPEAT_MODE_OFF
}

val SET_SHUFFLED = SessionCommand("com.wondle.player.SET_SHUFFLED", Bundle.EMPTY)
const val KEY_SHUFFLED = "shuffled"

/**
 * Owns the player, so music continues when the app's window is gone. The MediaSession publishes
 * the player to the notification, lock screen, headsets and our own UI. Media3 builds the
 * notification and moves the service to the foreground while music plays.
 */
@OptIn(UnstableApi::class) // Media3 marks APIs that may still change. We pin its version.
class PlaybackService : MediaSessionService() {
    private val app get() = application as PlayerApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var player: ExoPlayer
    private lateinit var queue: QueueManager
    private lateinit var session: MediaSession
    private lateinit var saved: Deferred<SavedQueue?>
    private var saveQueueJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        player = buildPlayer()
        queue = QueueManager(player)
        player.addListener(ErrorSkipper(player, app::showMessage))
        player.addListener(QueueSaver())
        player.addListener(app.sleepTimer.listener)
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Wi-Fi may only sleep if the song is on the phone.
                val online = mediaItem != null && videoIdOf(mediaItem.mediaId) != null
                player.setWakeMode(if (online) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
            }
        })

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(SessionCallback())
            .setBitmapLoader(CacheBitmapLoader(CoverBitmapLoader(scope, ::findCover)))
            .setSessionExtras(shuffleExtras())
            .setMediaButtonPreferences(extraButtons())
            .build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) },
        )

        saved = scope.async { app.queueStore.load() }
        scope.launch {
            val queueToRestore = saved.await() ?: return@launch
            // Leave the player unprepared: opening the app should not show a notification.
            if (player.mediaItemCount == 0) restore(queueToRestore)
        }
        scope.launch {
            while (true) {
                delay(5_000)
                if (player.isPlaying) {
                    savePosition()
                    // Switching between two connected outputs doesn't always send an event.
                    app.outputs.refresh()
                }
            }
        }
        scope.launch { app.sleepTimer.run(player) }
    }

    private fun buildPlayer(): ExoPlayer {
        // Offload hands compressed audio straight to the phone's audio chip, past the equalizer.
        // It is off by default, but the equalizer depends on that, so it is set explicitly below.
        val renderers = EqRenderersFactory(this, app.eqEngine)
        // Allows seeking in MP3 and AAC files that have no seek table.
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val web = DefaultHttpDataSource.Factory().setConnectTimeoutMs(15_000).setReadTimeoutMs(15_000)
        val songs = DataSource.Factory {
            YouTubeDataSource(DefaultDataSource(this, /* allowCrossProtocolRedirects = */ false), web.createDataSource(), app.streams)
        }
        val sources = DefaultMediaSourceFactory(songs, extractors).setLoadErrorHandlingPolicy(StreamErrorPolicy())
        return ExoPlayer.Builder(this, renderers, sources)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true, // Pause for calls, lower the volume for navigation
            )
            .setHandleAudioBecomingNoisy(true) // Pause when headphones disconnect
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setAudioOffloadPreferences(
                        AudioOffloadPreferences.Builder()
                            .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                            .build(),
                    )
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .build()
            }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    override fun onDestroy() {
        // Saved from the app's scope, because this service's scope ends here.
        if (player.mediaItemCount > 0) saveQueueNow()
        scope.cancel()
        session.release()
        player.release()
        super.onDestroy()
    }

    private fun restore(saved: SavedQueue) {
        player.repeatMode = saved.repeatMode
        queue.restore(saved.items, saved.index, saved.positionMs, saved.originalOrder)
        showShuffle()
    }

    /** Tells the screens and the notification whether shuffle is on. */
    private fun showShuffle() {
        session.setSessionExtras(shuffleExtras())
        session.setMediaButtonPreferences(extraButtons())
    }

    /** Android draws previous, play and next itself. These two come beside them, with our own icons. */
    private fun extraButtons(): List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(if (queue.isShuffled) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle)
            .setDisplayName(if (queue.isShuffled) "Shuffle is on" else "Shuffle is off")
            .setSessionCommand(TOGGLE_SHUFFLE)
            .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .build(),
        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(
                when (player.repeatMode) {
                    Player.REPEAT_MODE_ONE -> R.drawable.ic_repeat_one
                    Player.REPEAT_MODE_ALL -> R.drawable.ic_repeat_on
                    else -> R.drawable.ic_repeat
                },
            )
            .setDisplayName(
                when (player.repeatMode) {
                    Player.REPEAT_MODE_ONE -> "Repeating this song"
                    Player.REPEAT_MODE_ALL -> "Repeating the queue"
                    else -> "Repeat is off"
                },
            )
            .setSessionCommand(CYCLE_REPEAT)
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .build(),
    )

    /** The same picture as on the player, which is made from the album's name if there is no cover. */
    private suspend fun findCover(cover: Cover): BigCover {
        val item = withContext(Dispatchers.Main) {
            queue.items().find { it.mediaMetadata.artworkUri?.let(::coverOf) == cover }?.toQueueItem()
        }
        return app.covers.big(item?.cover ?: cover, item?.let { it.album ?: it.title }.orEmpty())
    }

    private fun shuffleExtras() = Bundle().apply { putBoolean(KEY_SHUFFLED, queue.isShuffled) }

    private fun currentState() = PlaybackState(
        currentMediaId = player.currentMediaItem?.mediaId,
        positionMs = player.currentPosition.coerceAtLeast(0),
        shuffled = queue.isShuffled,
        repeatMode = player.repeatMode,
    )

    private fun savePosition() {
        val state = currentState()
        app.saveInOrder { app.queueStore.saveState(state) }
    }

    private fun saveQueueNow() {
        val items = queue.items()
        val ids = items.map { it.mediaId }
        val online = items.mapNotNull { it.toOnlineSong() }
        val original = queue.originalOrder
        val state = currentState()
        app.saveInOrder { app.queueStore.saveQueue(ids, original, state, online) }
    }

    private inner class QueueSaver : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                // Edits come in bursts, so save once they settle.
                saveQueueJob?.cancel()
                saveQueueJob = scope.launch {
                    delay(500)
                    saveQueueNow()
                }
            } else if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                savePosition()
            }
            if (events.contains(Player.EVENT_REPEAT_MODE_CHANGED)) session.setMediaButtonPreferences(extraButtons())
        }
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val default = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
            val sessionCommands = default.availableSessionCommands.buildUpon().add(TOGGLE_SHUFFLE).add(CYCLE_REPEAT)
            if (controller.packageName == packageName) sessionCommands.add(SET_SHUFFLED)
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(sessionCommands.build())
                // QueueManager does the shuffling, so the player's own mode must stay off.
                .setAvailablePlayerCommands(
                    default.availablePlayerCommands.buildUpon().remove(Player.COMMAND_SET_SHUFFLE_MODE).build(),
                )
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand) {
                SET_SHUFFLED -> queue.setShuffled(args.getBoolean(KEY_SHUFFLED))
                TOGGLE_SHUFFLE -> queue.setShuffled(!queue.isShuffled)
                CYCLE_REPEAT -> {
                    player.repeatMode = nextRepeatMode(player.repeatMode)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            showShuffle()
            saveQueueNow()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /**
         * Addresses are never accepted from outside: they are rebuilt from the song's id. Only our own
         * screens can add songs from YouTube, so other apps can't make this one go online.
         */
        private fun resolve(items: List<MediaItem>, from: MediaSession.ControllerInfo): List<MediaItem> =
            items.mapNotNull { item ->
                val trackId = trackIdOf(item.mediaId)
                if (trackId != null) {
                    item.buildUpon().setUri(trackUri(trackId)).build()
                } else if (from.packageName == packageName) {
                    item.toOnlineSong()?.toMediaItem(item.mediaId)
                } else {
                    null
                }
            }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(resolve(mediaItems, controller))

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val (items, index) = queue.arrangeNew(resolve(mediaItems, controller), startIndex)
            return Futures.immediateFuture(MediaItemsWithStartPosition(items, index, startPositionMs))
        }

        /** Called when a headset or the system asks to play and this service has only just started. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
            val queueToResume = saved.await() ?: error("Nothing to resume")
            restore(queueToResume)
            MediaItemsWithStartPosition(queueToResume.items, queueToResume.index, queueToResume.positionMs)
        }
    }
}
