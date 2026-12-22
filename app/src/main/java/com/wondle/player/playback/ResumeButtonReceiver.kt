package com.wondle.player.playback

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import com.wondle.player.PlayerApp

/** Wakes the service for a headset button, but only if there is something to resume. */
@OptIn(UnstableApi::class)
class ResumeButtonReceiver : MediaButtonReceiver() {
    // Android crashes an app that starts a foreground service and then has nothing to play.
    override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean =
        (context.applicationContext as PlayerApp).queueStore.hasSavedQueue
}
