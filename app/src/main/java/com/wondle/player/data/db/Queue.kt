package com.wondle.player.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

/** One line of the saved queue. The same track can appear more than once, each with its own mediaId. */
@Entity(tableName = "queue")
data class QueueEntry(
    @PrimaryKey val position: Int,
    val mediaId: String,
    /** -1 for a song from YouTube, which [mediaId] names. */
    val trackId: Long,
    /** Place in the order before shuffling, or -1 if added since. */
    val originalPosition: Int,
)

@Entity(tableName = "playback_state")
data class PlaybackState(
    val currentMediaId: String?,
    val positionMs: Long,
    val shuffled: Boolean,
    val repeatMode: Int,
    @PrimaryKey val id: Int = 0,
)

data class QueuedTrack(@Embedded val track: Track, val mediaId: String, val originalPosition: Int)

@Dao
interface QueueDao {
    /** The join leaves out tracks that have since been deleted from the phone. */
    @Query(
        "SELECT tracks.*, queue.mediaId, queue.originalPosition FROM queue " +
            "JOIN tracks ON tracks.id = queue.trackId ORDER BY queue.position",
    )
    suspend fun loadQueue(): List<QueuedTrack>

    /** Every row, including songs that are not on the phone. */
    @Query("SELECT * FROM queue ORDER BY position")
    suspend fun loadEntries(): List<QueueEntry>

    @Query("SELECT * FROM playback_state WHERE id = 0")
    suspend fun loadState(): PlaybackState?

    @Upsert
    suspend fun saveState(state: PlaybackState)

    @Query("DELETE FROM queue")
    suspend fun clear()

    @Insert
    suspend fun insert(entries: List<QueueEntry>)

    @Transaction
    suspend fun save(entries: List<QueueEntry>, state: PlaybackState) {
        clear()
        insert(entries)
        saveState(state)
    }
}
