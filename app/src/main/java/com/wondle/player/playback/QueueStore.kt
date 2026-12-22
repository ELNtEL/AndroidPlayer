package com.wondle.player.playback

import android.content.Context
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import com.wondle.player.data.db.PlaybackState
import com.wondle.player.data.db.QueueDao
import com.wondle.player.data.db.QueueEntry
import com.wondle.player.data.youtube.OnlineSong
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class SavedQueue(
    val items: List<MediaItem>,
    val index: Int,
    val positionMs: Long,
    val originalOrder: List<String>?,
    val repeatMode: Int,
)

class QueueStore(private val dao: QueueDao, context: Context) {
    private val flags = context.getSharedPreferences("queue_flags", Context.MODE_PRIVATE)

    /** Readable at once on the main thread, which [ResumeButtonReceiver] needs. */
    val hasSavedQueue: Boolean get() = flags.getBoolean("has_queue", false)

    suspend fun load(): SavedQueue? {
        val state = dao.loadState() ?: return null
        val tracks = dao.loadQueue().associate { it.mediaId to it.track }
        val online = loadOnline()
        val items = HashMap<String, MediaItem>()
        // Leaves out songs that have since been deleted from the phone.
        val rows = dao.loadEntries().filter { row ->
            val item = tracks[row.mediaId]?.toMediaItem(row.mediaId)
                ?: videoIdOf(row.mediaId)?.let { online[it] }?.toMediaItem(row.mediaId)
            if (item != null) items[row.mediaId] = item
            item != null
        }
        if (rows.isEmpty()) return null
        val index = rows.indexOfFirst { it.mediaId == state.currentMediaId }
        return SavedQueue(
            items = rows.map { items.getValue(it.mediaId) },
            index = index.coerceAtLeast(0),
            // If the current song was deleted, start at the beginning of the queue.
            positionMs = if (index >= 0) state.positionMs else 0,
            originalOrder = if (state.shuffled) {
                rows.filter { it.originalPosition >= 0 }.sortedBy { it.originalPosition }.map { it.mediaId }
            } else {
                null
            },
            repeatMode = state.repeatMode,
        )
    }

    /** [online] describes the songs that are not in the library. */
    suspend fun saveQueue(
        mediaIds: List<String>,
        originalOrder: List<String>?,
        state: PlaybackState,
        online: List<OnlineSong> = emptyList(),
    ) {
        val original = HashMap<String, Int>()
        originalOrder?.forEachIndexed { i, id -> original[id] = i }
        val entries = mediaIds.mapIndexedNotNull { i, id ->
            val trackId = trackIdOf(id) ?: if (videoIdOf(id) != null) -1 else null
            trackId?.let { QueueEntry(i, id, it, original[id] ?: -1) }
        }
        flags.edit { putString(ONLINE_SONGS, onlineToJson(online)) }
        dao.save(entries, state)
        flags.edit { putBoolean("has_queue", entries.isNotEmpty()) }
    }

    suspend fun saveState(state: PlaybackState) = dao.saveState(state)

    private fun onlineToJson(songs: List<OnlineSong>): String = JSONArray(
        songs.distinctBy { it.videoId }.map {
            JSONObject().put("id", it.videoId).put("title", it.title).put("channel", it.channel ?: JSONObject.NULL)
                .put("duration", it.durationMs)
        },
    ).toString()

    private fun loadOnline(): Map<String, OnlineSong> = try {
        val json = JSONArray(flags.getString(ONLINE_SONGS, "[]"))
        List(json.length()) { json.getJSONObject(it) }.associate {
            val channel = if (it.isNull("channel")) null else it.getString("channel")
            it.getString("id") to OnlineSong(it.getString("id"), it.getString("title"), channel, it.getLong("duration"))
        }
    } catch (_: JSONException) {
        emptyMap()
    }

    private companion object {
        const val ONLINE_SONGS = "online_songs"
    }
}
