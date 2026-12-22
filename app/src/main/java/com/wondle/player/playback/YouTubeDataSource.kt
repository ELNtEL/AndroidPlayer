package com.wondle.player.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.wondle.player.data.youtube.StreamCache
import com.wondle.player.data.youtube.StreamException

private const val SCHEME = "youtube"

/** Stands for a video. The real address is only looked up when the song is about to play. */
fun videoUri(videoId: String): Uri = Uri.fromParts(SCHEME, videoId, null)

/**
 * Opens songs for the player: files on the phone as usual, and videos through [streams]. The player
 * calls this on a background thread, for the next song too, so songs follow each other without a wait.
 */
@OptIn(UnstableApi::class)
class YouTubeDataSource(
    private val files: DataSource,
    private val web: DataSource,
    private val streams: StreamCache,
) : DataSource {
    private var active: DataSource = files

    override fun open(dataSpec: DataSpec): Long {
        if (dataSpec.uri.scheme != SCHEME) {
            active = files
            return files.open(dataSpec)
        }
        active = web
        val videoId = dataSpec.uri.schemeSpecificPart
        return try {
            openStream(dataSpec, videoId)
        } catch (e: InvalidResponseCodeException) {
            if (e.responseCode !in REFUSED) throw e
            // The address stopped working early, for example after switching from Wi-Fi to mobile data.
            web.close()
            streams.forget(videoId)
            try {
                openStream(dataSpec, videoId)
            } catch (again: InvalidResponseCodeException) {
                streams.forget(videoId)
                throw StreamException("YouTube refused to play it. Try again later.", cause = again)
            }
        }
    }

    private fun openStream(dataSpec: DataSpec, videoId: String): Long {
        val stream = streams.get(videoId)
        return web.open(
            dataSpec.buildUpon().setUri(Uri.parse(stream.url)).setHttpRequestHeaders(stream.headers).build(),
        )
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = active.read(buffer, offset, length)

    override fun getUri(): Uri? = active.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders

    override fun close() = active.close()

    override fun addTransferListener(transferListener: TransferListener) {
        files.addTransferListener(transferListener)
        web.addTransferListener(transferListener)
    }

    private companion object {
        val REFUSED = setOf(401, 403, 404, 410)
    }
}

/** The player normally tries failed songs a few more times. yt-dlp already did, and each try is slow. */
@OptIn(UnstableApi::class)
class StreamErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        if (loadErrorInfo.exception is StreamException) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
}
