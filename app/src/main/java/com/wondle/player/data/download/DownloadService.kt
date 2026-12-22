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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.wondle.player.MainActivity
import com.wondle.player.PlayerApp
import com.wondle.player.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CHANNEL = "downloads"
private const val NOTIFICATION_ID = 2_001

/** Keeps downloads going when the app is not on screen. It stops itself when the queue is empty. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue get() = (application as PlayerApp).downloads
    private val notifications get() = getSystemService(NotificationManager::class.java)
    private var work: Job? = null
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW),
        )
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
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Player:download")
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
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(current?.title ?: "Getting the song ready")
            .setContentText(if (waiting > 0) "$waiting more waiting" else null)
            .setProgress(100, current?.percent ?: 0, current?.percent == null)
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
