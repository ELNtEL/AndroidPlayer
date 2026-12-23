package com.wondle.player

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.wondle.player.data.download.youTubeVideoId

/** Receives links from another app's Share button. It shows nothing, so you stay in that app. */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PlayerApp
        val videoId = intent.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT)?.let(::youTubeVideoId)
        when {
            !app.canDownload -> app.toast("Downloading needs Android 10 or later")
            videoId == null -> app.toast("That isn't a link to a YouTube video")
            app.download(videoId) -> app.toast("Downloading to ${getString(R.string.app_name)}")
            else -> app.toast("Already downloading")
        }
        finish() // Required before onCreate ends, because the theme is NoDisplay.
    }
}
