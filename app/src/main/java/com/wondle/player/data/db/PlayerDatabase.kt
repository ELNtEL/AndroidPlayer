package com.wondle.player.data.db

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A DAO is an interface of SQL queries. Room checks the SQL and writes the code at build time. */
@Dao
interface TrackDao {
    /** Emits the full list now, and again whenever the table changes. */
    @Query("SELECT * FROM tracks")
    fun observeAll(): Flow<List<Track>>

    @Query("SELECT * FROM tracks")
    suspend fun getAll(): List<Track>

    @Upsert
    suspend fun upsert(tracks: List<Track>)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    /** One transaction, so the UI never sees a half-updated library. */
    @Transaction
    suspend fun apply(upserts: List<Track>, removedIds: List<Long>) {
        // SQLite limits the number of bound variables per statement (999 on older versions).
        removedIds.chunked(500).forEach { deleteByIds(it) }
        if (upserts.isNotEmpty()) upsert(upserts)
    }
}

// When the schema changes, the version goes up and a migration keeps the existing data.
@Database(
    entities = [
        Track::class, QueueEntry::class, PlaybackState::class,
        Playlist::class, PlaylistItem::class, SavedProfile::class, OutputEq::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class PlayerDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun queueDao(): QueueDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun eqDao(): EqDao
}
