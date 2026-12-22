package com.wondle.player.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlists")
data class Playlist(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

/** Stores the file's path: MediaStore can give files new ids, for example after a system update. */
@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(Playlist::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("playlistId"), Index("path")],
)
data class PlaylistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val position: Int,
    val path: String,
)

data class PlaylistSummary(@Embedded val playlist: Playlist, val trackCount: Int)

data class PlaylistTrack(val itemId: Long, @Embedded val track: Track)

@Dao
interface PlaylistDao {
    // Files that are missing right now, such as on a removed SD card, stay in the playlist but
    // are not counted or shown until they come back.
    @Query(
        "SELECT playlists.*, COUNT(tracks.id) AS trackCount FROM playlists " +
            "LEFT JOIN playlist_items ON playlist_items.playlistId = playlists.id " +
            "LEFT JOIN tracks ON tracks.path = playlist_items.path " +
            "GROUP BY playlists.id ORDER BY playlists.name COLLATE NOCASE",
    )
    fun observeAll(): Flow<List<PlaylistSummary>>

    @Query(
        "SELECT playlist_items.id AS itemId, tracks.* FROM playlist_items " +
            "JOIN tracks ON tracks.path = playlist_items.path " +
            "WHERE playlistId = :id ORDER BY playlist_items.position",
    )
    fun observeTracks(id: Long): Flow<List<PlaylistTrack>>

    @Insert
    suspend fun create(playlist: Playlist): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_items WHERE playlistId = :id")
    suspend fun lastPosition(id: Long): Int

    @Insert
    suspend fun insertItems(items: List<PlaylistItem>)

    @Query("DELETE FROM playlist_items WHERE id = :itemId")
    suspend fun removeItem(itemId: Long)

    @Query("SELECT id FROM playlist_items WHERE playlistId = :id ORDER BY position")
    suspend fun itemIds(id: Long): List<Long>

    @Query("UPDATE playlist_items SET position = :position WHERE id = :itemId")
    suspend fun setPosition(itemId: Long, position: Int)

    @Query("UPDATE playlist_items SET path = :newPath WHERE path = :oldPath")
    suspend fun fileMoved(oldPath: String, newPath: String)

    @Transaction
    suspend fun append(id: Long, paths: List<String>) {
        val start = lastPosition(id) + 1
        insertItems(paths.mapIndexed { i, path -> PlaylistItem(playlistId = id, position = start + i, path = path) })
    }

    /** Puts an item directly after another one, or first. Works even with hidden items between. */
    @Transaction
    suspend fun moveAfter(id: Long, itemId: Long, afterItemId: Long?) {
        val order = itemIds(id).toMutableList()
        if (!order.remove(itemId)) return
        order.add(if (afterItemId == null) 0 else order.indexOf(afterItemId) + 1, itemId)
        order.forEachIndexed { position, item -> setPosition(item, position) }
    }
}
