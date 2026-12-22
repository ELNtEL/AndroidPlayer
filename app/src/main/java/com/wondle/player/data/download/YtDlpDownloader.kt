package com.wondle.player.data.download

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Songs are saved here, so they stay on the phone if the app is uninstalled. */
private val MUSIC_FOLDER = "${Environment.DIRECTORY_MUSIC}/Player"

private const val LAST_UPDATE = "last_update"

/**
 * Runs yt-dlp on the phone. It downloads into the app's private cache, and only a finished file is
 * added to the Music folder. Needs Android 10, where that takes no storage permission.
 */
class YtDlpDownloader(private val context: Context) : AudioDownloader {
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    // Everything inside blocks its thread. runInterruptible interrupts it when the download is
    // cancelled, and the library then stops the yt-dlp process.
    override suspend fun download(
        videoId: String,
        onProgress: (title: String?, percent: Int?) -> Unit,
    ): SavedSong = runInterruptible(Dispatchers.IO) {
        findSaved(videoId)?.let { return@runInterruptible SavedSong(titleFromFileName(it), alreadyThere = true) }

        // The first call unpacks Python and FFmpeg. Later calls return at once.
        YoutubeDL.getInstance().init(context)
        FFmpeg.getInstance().init(context)
        updateIfOld()

        val folder = File(context.cacheDir, "downloads").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            // All four arguments are given because the library has two versions of `execute`.
            YoutubeDL.getInstance().execute(request(videoId, folder), null, false) { percent, _, line ->
                onProgress(titleFromOutput(line), percent.takeIf { it >= 0 }?.toInt()?.coerceAtMost(100))
            }
            val file = folder.listFiles().orEmpty().filter { it.extension in setOf("m4a", "opus", "ogg", "mp3") }
                .maxByOrNull { it.length() } ?: throw IOException("yt-dlp didn't produce an audio file")
            addToMusic(file)
            SavedSong(titleFromFileName(file.name))
        } catch (e: YoutubeDLException) {
            Log.w("YtDlpDownloader", "Download failed", e)
            // An outdated yt-dlp is the usual cause, so look for a new one next time.
            prefs.edit().remove(LAST_UPDATE).apply()
            throw e
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun request(videoId: String, folder: File) = YoutubeDLRequest(youTubeUrl(videoId)).apply {
        addOption("--no-playlist")
        // M4A is saved exactly as YouTube has it. Anything else is copied into an audio-only file:
        // neither is encoded again, so no quality is lost.
        addOption("-f", "ba[ext=m4a]/ba/b")
        addOption("--extract-audio")
        addOption("--embed-metadata")
        addOption("--embed-thumbnail")
        addOption("--convert-thumbnails", "jpg")
        addOption("-o", "${folder.absolutePath}/%(title).150B [%(id)s].%(ext)s")
    }

    /** YouTube changes often, and yt-dlp only keeps working if it is kept up to date. */
    private fun updateIfOld() {
        val age = System.currentTimeMillis() - prefs.getLong(LAST_UPDATE, 0)
        if (age in 0..TimeUnit.DAYS.toMillis(3)) return
        try {
            YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong(LAST_UPDATE, System.currentTimeMillis()).apply()
        } catch (e: YoutubeDLException) {
            Log.w("YtDlpDownloader", "Couldn't update yt-dlp, using the current version", e)
        }
    }

    /** The file name of an earlier download of this video, if it is still on the phone. */
    private fun findSaved(videoId: String): String? {
        val id = videoId.replace("_", "\\_") // In LIKE, a bare _ matches any character.
        return context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media.DISPLAY_NAME),
            "${MediaStore.Audio.Media.DISPLAY_NAME} LIKE ? ESCAPE '\\'",
            arrayOf("%[$id].%"),
            null,
        )?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    /** While IS_PENDING is 1, other apps and our own library scan can't see the unfinished copy. */
    private fun addToMusic(file: File) {
        val resolver = context.contentResolver
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension)
        val details = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Audio.Media.MIME_TYPE, type?.takeIf { it.startsWith("audio/") } ?: "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, MUSIC_FOLDER)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, details)
            ?: throw IOException("Android refused to create the file")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("Android refused to open the file")
            output.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
