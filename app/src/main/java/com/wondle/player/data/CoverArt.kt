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
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse
import com.wondle.player.data.db.Track
import java.io.IOException
import java.util.Collections

/** What to load. Including the modified time refreshes the art after a file is retagged. */
data class Cover(val trackId: Long, val dateModified: Long)

val Track.cover: Cover get() = Cover(id, dateModified)

class CoverKeyer : Keyer<Cover> {
    override fun key(data: Cover, options: Options) = "cover:${data.trackId}:${data.dateModified}"
}

/** Teaches Coil, the image loading library, to read art embedded in audio files. */
class CoverFetcher(
    private val context: Context,
    private val cover: Cover,
    private val sizePx: Int,
    private val withoutArt: MutableSet<Cover>,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        // Remember files without art so scrolling past them doesn't reopen them each time.
        if (cover in withoutArt) throw IOException("No cover art")
        val bitmap = try {
            load()
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null // MediaMetadataRetriever throws this for corrupt files.
        }
        if (bitmap == null) {
            withoutArt += cover
            throw IOException("No cover art")
        }
        return ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    private fun load(): Bitmap? = loadCoverBitmap(context, trackUri(cover.trackId), sizePx)

    class Factory(private val context: Context) : Fetcher.Factory<Cover> {
        private val withoutArt = Collections.synchronizedSet(HashSet<Cover>())

        override fun create(data: Cover, options: Options, imageLoader: ImageLoader): Fetcher =
            CoverFetcher(context, data, options.size.width.pxOrElse { 1024 }, withoutArt)
    }
}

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
