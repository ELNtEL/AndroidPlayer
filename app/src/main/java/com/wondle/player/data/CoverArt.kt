package com.wondle.player.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import com.wondle.player.data.db.Track

/**
 * What to load. Including the modified time refreshes the art after a file is retagged. Songs that
 * are not on the phone have a [videoId], and their picture comes from YouTube.
 */
data class Cover(val trackId: Long, val dateModified: Long, val videoId: String? = null)

val Track.cover: Cover get() = Cover(id, dateModified)

fun trackUri(trackId: Long): Uri =
    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)

/** Reads embedded art. Blocks, so call it from a background thread. May throw for damaged files. */
fun loadCoverBitmap(context: Context, uri: Uri, sizePx: Int): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        return context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
    }
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        val bytes = retriever.embeddedPicture ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= sizePx) sample *= 2
        return BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample },
        )
    } finally {
        retriever.release()
    }
}
