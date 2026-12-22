package com.wondle.player.data.scan

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import com.wondle.player.data.db.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

fun interface AudioScanner {
    /** Every readable track. Throws if the library could not be read; never returns a partial list. */
    suspend fun scan(): List<Track>
}

/**
 * Reads MediaStore, the index Android keeps of media files on the device. This only ever queries it.
 * The app adds songs you download, but never changes, moves or deletes a file you already had.
 */
class MediaStoreScanner(private val context: Context) : AudioScanner {

    // `suspend` functions can pause without blocking a thread, like async/await.
    override suspend fun scan(): List<Track> = withContext(Dispatchers.IO) {
        val hasAlbumArtist = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val columns = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            if (hasAlbumArtist) add(MediaStore.Audio.Media.ALBUM_ARTIST)
        }.toTypedArray()

        // IS_MUSIC leaves out ringtones, alarms and notification sounds.
        val cursor = context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            columns,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            null,
        ) ?: error("Android's media index is unavailable")

        cursor.use { c ->
            fun col(name: String) = c.getColumnIndexOrThrow(name)
            val id = col(MediaStore.Audio.Media._ID)
            val data = col(MediaStore.Audio.Media.DATA)
            val title = col(MediaStore.Audio.Media.TITLE)
            val artist = col(MediaStore.Audio.Media.ARTIST)
            val album = col(MediaStore.Audio.Media.ALBUM)
            val albumId = col(MediaStore.Audio.Media.ALBUM_ID)
            val duration = col(MediaStore.Audio.Media.DURATION)
            val track = col(MediaStore.Audio.Media.TRACK)
            val year = col(MediaStore.Audio.Media.YEAR)
            val size = col(MediaStore.Audio.Media.SIZE)
            val added = col(MediaStore.Audio.Media.DATE_ADDED)
            val modified = col(MediaStore.Audio.Media.DATE_MODIFIED)
            val albumArtist = if (hasAlbumArtist) col(MediaStore.Audio.Media.ALBUM_ARTIST) else -1

            val result = ArrayList<Track>(c.count)
            while (c.moveToNext()) {
                ensureActive()
                val path = c.getString(data) ?: continue
                if (!isSupportedAudio(path)) continue
                val (disc, number) = splitTrackNumber(c.getInt(track))
                result += Track(
                    id = c.getLong(id),
                    path = path,
                    folder = path.substringBeforeLast('/', ""),
                    title = titleOrFileName(c.getString(title), path),
                    artist = cleanTag(c.getString(artist)),
                    album = cleanTag(c.getString(album)),
                    albumArtist = if (hasAlbumArtist) cleanTag(c.getString(albumArtist)) else null,
                    albumId = c.getLong(albumId),
                    durationMs = c.getLong(duration), // a NULL column reads as 0
                    discNumber = disc,
                    trackNumber = number,
                    year = c.getInt(year),
                    sizeBytes = c.getLong(size),
                    dateAdded = c.getLong(added),
                    dateModified = c.getLong(modified),
                )
            }
            result
        }
    }
}
