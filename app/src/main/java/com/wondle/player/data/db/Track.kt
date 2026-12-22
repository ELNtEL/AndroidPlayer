package com.wondle.player.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One audio file. A Kotlin `data class` generates equals/hashCode/copy from its fields, which
 * is how [com.wondle.player.data.scan.diffLibrary] detects changed files.
 *
 * `String?` means "may be null": here, the tag is missing from the file.
 */
@Entity(tableName = "tracks")
data class Track(
    @PrimaryKey val id: Long,
    val path: String,
    val folder: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val albumId: Long,
    val durationMs: Long,
    val discNumber: Int,
    val trackNumber: Int,
    val year: Int,
    val sizeBytes: Long,
    val dateAdded: Long,
    val dateModified: Long,
) {
    /** Android could not read a length: usually a truncated, corrupt or empty file. */
    val looksDamaged: Boolean get() = durationMs <= 0 || sizeBytes <= 0
}
