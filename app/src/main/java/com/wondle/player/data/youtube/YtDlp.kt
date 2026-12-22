package com.wondle.player.data.youtube

import android.content.Context
import android.util.Log
import com.wondle.player.data.download.describeFailure
import com.wondle.player.data.download.isConnectionProblem
import com.wondle.player.data.download.youTubeUrl
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock

private const val LAST_UPDATE = "last_update"
private const val RESULTS = 15

/**
 * Runs yt-dlp, which finds, plays and downloads YouTube's songs. Everything here blocks its thread.
 * Interrupting that thread stops yt-dlp.
 */
class YtDlp(private val context: Context) : StreamSource {
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    // Any number of songs can use yt-dlp at once, but not while it is being replaced by a newer one.
    private val inUse = ReentrantReadWriteLock()

    /** Unpacks yt-dlp the first time, and updates it now and then. Otherwise returns at once. */
    @Synchronized
    fun prepare() {
        YoutubeDL.getInstance().init(context)
        FFmpeg.getInstance().init(context)
        val age = System.currentTimeMillis() - prefs.getLong(LAST_UPDATE, 0)
        // YouTube changes often, and yt-dlp only keeps working if it is kept up to date.
        if (age in 0..TimeUnit.DAYS.toMillis(3) || !inUse.writeLock().tryLock()) return
        try {
            YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong(LAST_UPDATE, System.currentTimeMillis()).apply()
        } catch (e: YoutubeDLException) {
            Log.w("YtDlp", "Couldn't update yt-dlp, using the current version", e)
        } finally {
            inUse.writeLock().unlock()
        }
    }

    /** Returns what yt-dlp printed. */
    fun run(request: YoutubeDLRequest, onLine: (percent: Float, line: String) -> Unit = { _, _ -> }): String {
        prepare()
        inUse.readLock().lockInterruptibly()
        try {
            // All four arguments are given because the library has two versions of `execute`.
            return YoutubeDL.getInstance().execute(request, null, false) { percent, _, line -> onLine(percent, line) }.out
        } catch (e: YoutubeDLException) {
            Log.w("YtDlp", "yt-dlp failed", e)
            // An outdated yt-dlp is the usual cause, so look for a new one next time.
            if (!isConnectionProblem(e.message)) prefs.edit().remove(LAST_UPDATE).apply()
            throw e
        } finally {
            inUse.readLock().unlock()
        }
    }

    fun search(query: String): List<OnlineSong> {
        // The words follow "ytsearch15:", so they can't be read as options.
        val request = YoutubeDLRequest("ytsearch$RESULTS:$query").apply {
            addOption("--flat-playlist") // Only the list, without opening each video
            addOption("--dump-json")
        }
        return parseSearchResults(run(request))
    }

    override fun findStream(videoId: String): AudioStream {
        val request = YoutubeDLRequest(youTubeUrl(videoId)).apply {
            addOption("--no-playlist")
            // One plain file. Streams in many small pieces would need another part of Media3.
            addOption("-f", "ba[ext=m4a][protocol=https]/ba[protocol=https]/b[protocol=https]")
            addOption("--print", "%(url)s %(http_headers)j")
        }
        try {
            return parseStream(run(request)) ?: throw StreamException("YouTube didn't give an address for this song.")
        } catch (e: YoutubeDLException) {
            throw StreamException(describeFailure(e.message, "Playing it"), isConnectionProblem(e.message), e)
        } catch (e: InterruptedException) {
            throw InterruptedIOException().initCause(e)
        }
    }
}
