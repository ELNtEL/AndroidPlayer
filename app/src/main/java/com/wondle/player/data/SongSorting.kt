package com.wondle.player.data

import com.wondle.player.data.db.Track
import java.text.CollationKey
import java.text.Collator

enum class SortField(val label: String) {
    Title("Title"),
    Artist("Artist"),
    Album("Album"),
    DateAdded("Date added"),
    Duration("Length"),
}

data class SongSort(val field: SortField = SortField.Title, val descending: Boolean = false)

/** Sorts text the way the phone's language does ("É" next to "E"). Missing tags always go last. */
fun sortSongs(tracks: List<Track>, sort: SongSort): List<Track> {
    val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }

    fun <K : Comparable<K>> byKey(tieBreak: Comparator<Track>?, key: (Track) -> K?): List<Track> {
        // Keys are computed once per track, not once per comparison.
        val (present, missing) = tracks.map { it to key(it) }.partition { it.second != null }
        val order = Comparator<Pair<Track, K?>> { a, b -> a.second!!.compareTo(b.second!!) }
            .let { if (sort.descending) it.reversed() else it }
        val tie = tieBreak ?: compareBy { it.id }
        return present.sortedWith(order.then { a, b -> tie.compare(a.first, b.first) }).map { it.first } +
            missing.map { it.first }.sortedWith(tie)
    }

    fun text(value: String?): CollationKey? = value?.let(collator::getCollationKey)
    val albumOrder = compareBy<Track>({ it.albumId }, { it.discNumber }, { it.trackNumber }, { it.id })

    return when (sort.field) {
        SortField.Title -> byKey(null) { text(it.title) }
        SortField.Artist -> byKey(albumOrder) { text(it.artist) }
        SortField.Album -> byKey(albumOrder) { text(it.album) }
        SortField.DateAdded -> byKey(null) { it.dateAdded }
        SortField.Duration -> byKey(null) { it.durationMs }
    }
}

/** Text shown in the fast-scroll bubble. */
fun sectionLabel(track: Track, field: SortField): String? {
    val text = when (field) {
        SortField.Title -> track.title
        SortField.Artist -> track.artist
        SortField.Album -> track.album
        SortField.DateAdded, SortField.Duration -> return null
    } ?: return "?"
    val first = text.first()
    return if (first.isLetter()) first.uppercase() else "#"
}
