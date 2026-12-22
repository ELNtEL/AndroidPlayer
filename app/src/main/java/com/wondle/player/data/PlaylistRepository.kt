package com.wondle.player.data

import com.wondle.player.data.db.Playlist
import com.wondle.player.data.db.PlaylistDao
import com.wondle.player.data.db.PlaylistSummary
import com.wondle.player.data.db.PlaylistTrack
import com.wondle.player.data.db.Track
import kotlinx.coroutines.flow.Flow

class PlaylistRepository(private val dao: PlaylistDao) {
    val all: Flow<List<PlaylistSummary>> = dao.observeAll()

    fun tracks(id: Long): Flow<List<PlaylistTrack>> = dao.observeTracks(id)

    suspend fun create(name: String, tracks: List<Track> = emptyList()): Long {
        val id = dao.create(Playlist(name = name.trim().ifEmpty { "Untitled" }))
        dao.append(id, tracks.map { it.path })
        return id
    }

    suspend fun rename(id: Long, name: String) {
        if (name.isNotBlank()) dao.rename(id, name.trim())
    }

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun add(id: Long, tracks: List<Track>) = dao.append(id, tracks.map { it.path })
    suspend fun remove(itemId: Long) = dao.removeItem(itemId)
    suspend fun moveAfter(id: Long, itemId: Long, afterItemId: Long?) = dao.moveAfter(id, itemId, afterItemId)
}
