package com.wondle.player.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.wondle.player.data.Cover
import com.wondle.player.data.youtube.THUMBNAIL_HOST
import com.wondle.player.ui.pixel.BigCover
import com.wondle.player.ui.pixel.notificationCover
import com.wondle.player.ui.pixel.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.future
import java.io.IOException

/**
 * Supplies the picture for the notification and lock screen: the same pixels as on the player, so
 * Android takes its colors from them too. [find] gives a song without a cover its made-up one.
 */
@OptIn(UnstableApi::class)
class CoverBitmapLoader(
    private val scope: CoroutineScope,
    private val find: suspend (Cover) -> BigCover,
) : BitmapLoader {
    override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = scope.future(Dispatchers.IO) {
        BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("Unreadable image")
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = scope.future(Dispatchers.Default) {
        val cover = coverOf(uri) ?: throw IOException("Not one of our songs")
        val big = find(cover)
        notificationCover(big.colors, big.source).toBitmap(scale = 8)
    }
}

/** The opposite of the artwork addresses that [toMediaItem] makes. */
fun coverOf(artwork: Uri): Cover? =
    if (artwork.host == THUMBNAIL_HOST) {
        artwork.pathSegments.getOrNull(1)?.let { Cover(-1, 0, it) }
    } else {
        artwork.lastPathSegment?.toLongOrNull()?.let { Cover(it, 0) }
    }
