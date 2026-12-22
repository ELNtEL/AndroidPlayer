package com.wondle.player

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.room.Room
import com.wondle.player.data.LibraryRepository
import com.wondle.player.data.PlaylistRepository
import com.wondle.player.data.db.PlayerDatabase
import com.wondle.player.data.download.DownloadQueue
import com.wondle.player.data.download.DownloadService
import com.wondle.player.data.download.YtDlpDownloader
import com.wondle.player.data.download.describeFailure
import com.wondle.player.data.loadCoverBitmap
import com.wondle.player.data.mediaStoreChanges
import com.wondle.player.data.scan.MediaStoreScanner
import com.wondle.player.data.settings.SettingsRepository
import com.wondle.player.data.settings.settingsStore
import com.wondle.player.data.trackUri
import com.wondle.player.data.youtube.StreamCache
import com.wondle.player.data.youtube.YtDlp
import com.wondle.player.data.youtube.loadThumbnail
import com.wondle.player.eq.EqEngine
import com.wondle.player.eq.EqRepository
import com.wondle.player.playback.OutputMonitor
import com.wondle.player.playback.QueueStore
import com.wondle.player.playback.SleepTimer
import com.wondle.player.ui.pixel.CoverStore
import com.wondle.player.ui.pixel.PixelText
import com.wondle.player.ui.pixel.systemTextMask
import com.wondle.player.ui.pixel.toPixels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

val audioPermission: String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

fun Context.hasAudioPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

/** Created once per process, before any screen. Holds the objects the whole app shares. */
class PlayerApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // `by lazy` builds the value the first time it is used.
    private val database by lazy {
        Room.databaseBuilder(this, PlayerDatabase::class.java, "player.db").build()
    }
    val settings by lazy { SettingsRepository(settingsStore) }
    val library by lazy {
        LibraryRepository(
            database.trackDao(), MediaStoreScanner(this), ::hasAudioPermission, database.playlistDao()::fileMoved,
        )
    }
    val covers = CoverStore { cover, sizePx ->
        val bitmap = cover.videoId?.let(::loadThumbnail) ?: loadCoverBitmap(this, trackUri(cover.trackId), sizePx)
        bitmap?.toPixels()
    }
    val playlists by lazy { PlaylistRepository(database.playlistDao()) }

    val eqEngine by lazy { EqEngine() }
    val outputs by lazy { OutputMonitor(this) }
    val eq by lazy {
        EqRepository(database.eqDao(), eqEngine::setState, outputs.current, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
    }
    val sleepTimer = SleepTimer()

    val queueStore by lazy { QueueStore(database.queueDao(), this) }

    val ytDlp by lazy { YtDlp(this) }
    val streams by lazy { StreamCache(ytDlp) }

    val downloads by lazy { DownloadQueue(YtDlpDownloader(this, ytDlp), { describeFailure(it.message) }, ::toast) }

    /** Saving to the Music folder without a storage permission needs Android 10. */
    val canDownload = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** Call from a screen. False if this video is already in the queue. */
    fun download(videoId: String, title: String? = null): Boolean {
        if (!downloads.add(videoId, title)) return false
        DownloadService.start(this)
        return true
    }

    /** Unlike [showMessage], this also appears over other apps. */
    fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Short notices from the playback service, shown on whichever screen is open. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun showMessage(text: String) {
        _messages.tryEmit(text)
    }

    private val saves = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    /** Runs saves one at a time, so an older queue can never overwrite a newer one. */
    fun saveInOrder(save: suspend () -> Unit) {
        saves.trySend(save)
    }

    override fun onCreate() {
        super.onCreate()
        PixelText.fallback = ::systemTextMask
        eq // Load the equalizer before anything can play
        scope.launch {
            for (save in saves) {
                try {
                    save()
                } catch (e: SQLiteException) {
                    Log.w("PlayerApp", "Couldn't save the queue", e) // Storage full, for example.
                }
            }
        }
        scope.launch {
            mediaStoreChanges(this@PlayerApp).collect {
                delay(1_500) // Copying an album fires many events: wait, then scan once.
                library.rescan()
            }
        }
    }

    fun requestRescan() {
        scope.launch { library.rescan() }
    }
}
