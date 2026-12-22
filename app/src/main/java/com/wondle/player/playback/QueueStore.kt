package com.wondle.player.playback

import android.content.Context
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import com.wondle.player.data.db.PlaybackState
import com.wondle.player.data.db.QueueDao
import com.wondle.player.data.db.QueueEntry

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
        val rows = dao.loadQueue()
        if (rows.isEmpty()) return null
        val index = rows.indexOfFirst { it.mediaId == state.currentMediaId }
        return SavedQueue(
            items = rows.map { it.track.toMediaItem(it.mediaId) },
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

    suspend fun saveQueue(mediaIds: List<String>, originalOrder: List<String>?, state: PlaybackState) {
        val original = HashMap<String, Int>()
        originalOrder?.forEachIndexed { i, id -> original[id] = i }
        val entries = mediaIds.mapIndexedNotNull { i, id ->
            trackIdOf(id)?.let { QueueEntry(i, id, it, original[id] ?: -1) }
        }
        dao.save(entries, state)
        flags.edit { putBoolean("has_queue", entries.isNotEmpty()) }
    }

    suspend fun saveState(state: PlaybackState) = dao.saveState(state)
}
