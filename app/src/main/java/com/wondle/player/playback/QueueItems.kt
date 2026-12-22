package com.wondle.player.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.wondle.player.data.Cover
import com.wondle.player.data.db.Track
import com.wondle.player.data.trackUri
import java.util.concurrent.atomic.AtomicLong

/** What the UI needs to show one queue entry. */
data class QueueItem(
    val mediaId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val cover: Cover,
)

private const val EXTRA_MODIFIED = "modified"

// Starting from the clock keeps new ids different from those saved in earlier sessions.
private val nextUid = AtomicLong(System.currentTimeMillis() * 1_000)

/** "trackId:uid". The uid tells apart two copies of one song in the queue. */
fun newMediaId(trackId: Long): String = "$trackId:${nextUid.incrementAndGet()}"

fun trackIdOf(mediaId: String): Long? = mediaId.substringBefore(':').toLongOrNull()

/** A MediaItem is Media3's description of something to play. */
fun Track.toMediaItem(mediaId: String = newMediaId(id)): MediaItem =
    MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(trackUri(id))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(trackUri(id)) // Read by CoverBitmapLoader
                .setDurationMs(durationMs.coerceAtLeast(0))
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setExtras(Bundle().apply { putLong(EXTRA_MODIFIED, dateModified) })
                .build(),
        )
        .build()

fun MediaItem.toQueueItem(): QueueItem = QueueItem(
    mediaId = mediaId,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString(),
    album = mediaMetadata.albumTitle?.toString(),
    durationMs = mediaMetadata.durationMs ?: 0,
    cover = Cover(trackIdOf(mediaId) ?: -1, mediaMetadata.extras?.getLong(EXTRA_MODIFIED) ?: 0),
)
