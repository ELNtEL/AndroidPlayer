package com.wondle.player.data.youtube

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Immutable
import com.wondle.player.data.Cover
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToLong

/** A song on YouTube that is not on this phone. */
@Immutable
data class OnlineSong(val videoId: String, val title: String, val channel: String?, val durationMs: Long) {
    val cover: Cover get() = Cover(-1, 0, videoId)
}

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
private val SAVED_FILE = Regex("""\[([A-Za-z0-9_-]{11})]\.\w+$""")

fun isVideoId(text: String): Boolean = VIDEO_ID.matches(text)

/** Downloaded files have the video's ID at the end of their name. Null for any other file. */
fun savedVideoId(path: String): String? = SAVED_FILE.find(path)?.groupValues?.get(1)

/** yt-dlp prints one line of JSON for each result. Channels, playlists and live streams are left out. */
fun parseSearchResults(output: String): List<OnlineSong> = output.lineSequence().mapNotNull { line ->
    if (!line.startsWith("{")) return@mapNotNull null
    try {
        val json = JSONObject(line)
        fun text(name: String) = if (json.isNull(name)) null else json.getString(name).trim().ifEmpty { null }
        val seconds = json.optDouble("duration", 0.0)
        val id = text("id")
        val title = text("title")
        if (id == null || title == null || !isVideoId(id) || !(seconds > 0)) return@mapNotNull null
        OnlineSong(id, title, text("channel") ?: text("uploader"), (seconds * 1_000).roundToLong())
    } catch (_: JSONException) {
        null
    }
}.distinctBy { it.videoId }.toList()

const val THUMBNAIL_HOST = "i.ytimg.com"

fun thumbnailUrl(videoId: String) = "https://$THUMBNAIL_HOST/vi/$videoId/mqdefault.jpg"

/** The video's small picture. Blocks, and throws an IOException without a connection. */
fun loadThumbnail(videoId: String): Bitmap? {
    val connection = URL(thumbnailUrl(videoId)).openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 10_000
    return try {
        connection.inputStream.use(BitmapFactory::decodeStream)
    } finally {
        connection.disconnect()
    }
}
