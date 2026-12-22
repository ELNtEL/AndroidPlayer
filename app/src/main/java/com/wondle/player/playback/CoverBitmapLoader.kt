package com.wondle.player.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.wondle.player.data.loadCoverBitmap
import com.wondle.player.data.youtube.THUMBNAIL_HOST
import com.wondle.player.data.youtube.loadThumbnail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.future
import java.io.IOException

/** Supplies cover art to the notification and lock screen. */
@OptIn(UnstableApi::class)
class CoverBitmapLoader(private val context: Context, private val scope: CoroutineScope) : BitmapLoader {
    override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = scope.future(Dispatchers.IO) {
        BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("Unreadable image")
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = scope.future(Dispatchers.IO) {
        val bitmap = if (uri.host == THUMBNAIL_HOST) loadThumbnail(uri.pathSegments[1]) else loadCoverBitmap(context, uri, 512)
        bitmap ?: throw IOException("No cover art")
    }
}
