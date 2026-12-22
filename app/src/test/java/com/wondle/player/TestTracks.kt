package com.wondle.player

import com.wondle.player.data.db.Track

fun track(
    id: Long,
    title: String = "Song $id",
    artist: String? = "Artist",
    album: String? = "Album",
    folder: String = "/storage/emulated/0/Music",
    durationMs: Long = 200_000,
    trackNumber: Int = 0,
    albumId: Long = 1,
    dateAdded: Long = id,
    sizeBytes: Long = 5_000_000,
) = Track(
    id = id, path = "$folder/$id.flac", folder = folder, title = title, artist = artist, album = album,
    albumArtist = null, albumId = albumId, durationMs = durationMs, discNumber = 1, trackNumber = trackNumber,
    year = 2020, sizeBytes = sizeBytes, dateAdded = dateAdded, dateModified = 1,
)
