package com.wondle.player.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.wondle.player.MainActivity
import com.wondle.player.PlayerApp
import com.wondle.player.R
import com.wondle.player.data.Cover
import com.wondle.player.ui.pixel.BigCover
import com.wondle.player.ui.pixel.DeviceColors
import com.wondle.player.ui.pixel.PixelCanvas
import com.wondle.player.ui.pixel.Pixels
import com.wondle.player.ui.pixel.drawDownload
import com.wondle.player.ui.pixel.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CHANNEL = "downloads"
private const val NOTIFICATION_ID = 2_001
private const val THUMBNAIL = 34 // Fits the tall picture in drawDownload

/** Keeps downloads going when the app is not on screen. It stops itself when the queue is empty. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as PlayerApp
    private val queue get() = app.downloads
    private val notifications get() = getSystemService(NotificationManager::class.java)
    private var work: Job? = null
    private var lastStartId = 0
    private var cover: BigCover? = null
    private var thumbnail: Pixels? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW),
        )
        scope.launch {
            // The picture and colors of the song that is arriving
            queue.items.map { it.firstOrNull()?.videoId }.distinctUntilChanged().collectLatest { id ->
                cover = null
                thumbnail = null
                if (id == null) return@collectLatest
                val big = app.covers.big(Cover(-1, 0, id), id)
                thumbnail = withContext(Dispatchers.Default) { big.colors.pixelate(big.source, THUMBNAIL, THUMBNAIL) }
                cover = big
                queue.items.value.takeIf { it.isNotEmpty() }?.let { notifications.notify(NOTIFICATION_ID, notification(it)) }
            }
        }
        scope.launch {
            queue.items.collect { items ->
                if (items.isNotEmpty()) notifications.notify(NOTIFICATION_ID, notification(items))
                delay(500) // Android drops notification updates that come too fast.
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(queue.items.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        if (work?.isActive != true) {
            work = scope.launch {
                keepingAwake { queue.runAll() }
                ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                // With the ID, this does nothing if another song was added a moment ago.
                stopSelf(lastStartId)
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 and later limit this kind of service to six hours a day. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun keepingAwake(block: suspend () -> Unit) {
        val lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PixMedia:download")
        lock.acquire(60 * 60 * 1_000L)
        try {
            block()
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    private fun notification(items: List<Download>): Notification {
        val current = items.firstOrNull()
        val waiting = items.size - 1
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val title = current?.title ?: "Getting the song ready"
        val percent = current?.percent
        val more = if (waiting > 0) "$waiting more waiting" else ""
        val spoken = listOfNotNull("Downloading $title", percent?.let { "$it%" }, more.ifEmpty { null }).joinToString()
        fun picture(tall: Boolean) = RemoteViews(packageName, R.layout.notification_picture).apply {
            val colors = cover?.colors?.device(darkCase = false) ?: DeviceColors.default()
            val status = if (tall) listOfNotNull(percent?.let { "$it%" } ?: "Waiting", more.ifEmpty { null }).joinToString(", ")
            else percent?.let { "$it%" } ?: ".."
            val canvas = PixelCanvas(150, if (tall) 52 else 24)
            canvas.drawDownload(colors, thumbnail, title, status, percent?.div(100f), tall)
            setImageViewBitmap(R.id.picture, canvas.pixels.toBitmap(scale = 4))
            setContentDescription(R.id.picture, spoken)
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            // For watches and other places that don't show our picture
            .setContentTitle(title)
            .setContentText(more.ifEmpty { null })
            .setProgress(100, percent ?: 0, percent == null)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(picture(tall = false))
            .setCustomBigContentView(picture(tall = true))
            .setColor(cover?.colors?.device(darkCase = false)?.main ?: DeviceColors.default().main)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // On the lock screen too
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        /** Call only while the app is on screen: Android refuses this from the background. */
        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
    }
}
