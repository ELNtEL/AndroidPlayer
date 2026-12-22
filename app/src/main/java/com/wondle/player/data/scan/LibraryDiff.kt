package com.wondle.player.data.scan

import com.wondle.player.data.db.Track

data class LibraryDiff(val upserts: List<Track>, val removedIds: List<Long>) {
    val isEmpty: Boolean get() = upserts.isEmpty() && removedIds.isEmpty()
}

/** Only changed rows are written, so an unchanged rescan costs no database writes or redraws. */
fun diffLibrary(existing: List<Track>, scanned: List<Track>): LibraryDiff {
    val existingById = existing.associateBy { it.id }
    val scannedIds = scanned.mapTo(HashSet(scanned.size)) { it.id }
    return LibraryDiff(
        upserts = scanned.filter { existingById[it.id] != it },
        removedIds = existing.map { it.id }.filterNot { it in scannedIds },
    )
}
