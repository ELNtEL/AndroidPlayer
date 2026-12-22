package com.wondle.player.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One of the user's own profiles, stored in the same JSON that export uses. */
@Entity(tableName = "eq_profiles")
data class SavedProfile(@PrimaryKey val name: String, val json: String)

/** The equalizer as it was last set for one audio output. */
@Entity(tableName = "output_eq")
data class OutputEq(@PrimaryKey val outputKey: String, val json: String)

@Dao
interface EqDao {
    @Query("SELECT * FROM eq_profiles ORDER BY name COLLATE NOCASE")
    fun observeProfiles(): Flow<List<SavedProfile>>

    @Upsert
    suspend fun saveProfile(profile: SavedProfile)

    @Query("DELETE FROM eq_profiles WHERE name = :name")
    suspend fun deleteProfile(name: String)

    @Query("SELECT * FROM output_eq WHERE outputKey = :key")
    suspend fun forOutput(key: String): OutputEq?

    @Upsert
    suspend fun saveForOutput(eq: OutputEq)
}
