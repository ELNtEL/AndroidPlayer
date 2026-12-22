package com.wondle.player.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.wondle.player.data.Cover
import com.wondle.player.data.db.Track
import com.wondle.player.data.trackUri
import com.wondle.player.data.youtube.OnlineSong
import com.wondle.player.data.youtube.isVideoId
import com.wondle.player.data.youtube.thumbnailUrl
import java.util.concurrent.atomic.AtomicLong

/** What the UI needs to show one queue entry. */
data class QueueItem(
    val mediaId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val cover: Cover,
) {
    /** Null for songs on the phone. */
    val videoId: String? get() = cover.videoId
}

private const val ONLINE = "yt-"
private const val EXTRA_MODIFIED = "modified"

// Starting from the clock keeps new ids different from those saved in earlier sessions.
private val nextUid = AtomicLong(System.currentTimeMillis() * 1_000)

/** "trackId:uid". The uid tells apart two copies of one song in the queue. */
fun newMediaId(trackId: Long): String = "$trackId:${nextUid.incrementAndGet()}"

/** Songs from YouTube have "yt-videoId:uid". */
fun newOnlineMediaId(videoId: String): String = "$ONLINE$videoId:${nextUid.incrementAndGet()}"

fun videoIdOf(mediaId: String): String? =
    mediaId.substringBefore(':').takeIf { it.startsWith(ONLINE) }?.removePrefix(ONLINE)?.takeIf(::isVideoId)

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

fun OnlineSong.toMediaItem(mediaId: String = newOnlineMediaId(videoId)): MediaItem =
    MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(videoUri(videoId))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(channel)
                .setArtworkUri(Uri.parse(thumbnailUrl(videoId)))
                .setDurationMs(durationMs.coerceAtLeast(0))
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()

/** Null for songs on the phone. */
fun MediaItem.toOnlineSong(): OnlineSong? = videoIdOf(mediaId)?.let {
    OnlineSong(it, mediaMetadata.title?.toString().orEmpty(), mediaMetadata.artist?.toString(), mediaMetadata.durationMs ?: 0)
}

fun MediaItem.toQueueItem(): QueueItem = QueueItem(
    mediaId = mediaId,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString(),
    album = mediaMetadata.albumTitle?.toString(),
    durationMs = mediaMetadata.durationMs ?: 0,
    cover = Cover(trackIdOf(mediaId) ?: -1, mediaMetadata.extras?.getLong(EXTRA_MODIFIED) ?: 0, videoIdOf(mediaId)),
)
