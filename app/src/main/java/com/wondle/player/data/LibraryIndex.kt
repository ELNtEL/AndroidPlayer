package com.wondle.player.data

import com.wondle.player.data.db.Track
import java.text.Collator
import java.text.Normalizer

data class Album(val id: Long, val title: String?, val artist: String?, val year: Int, val tracks: List<Track>)

/** A null name collects the songs that have no artist tag. */
data class Artist(val name: String?, val tracks: List<Track>, val albumCount: Int)

data class Folder(val path: String, val tracks: List<Track>) {
    val name: String get() = path.substringAfterLast('/')
}

data class SearchResults(
    val query: String = "",
    val songs: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
) {
    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

private val ALBUM_ORDER = compareBy<Track>({ it.discNumber }, { it.trackNumber }, { it.title }, { it.id })
private val MARKS = Regex("\\p{Mn}+")

/** Lower case without accents, so "bjork" finds "Björk". */
fun searchable(text: String): String =
    MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()

/** Albums, artists, folders and search over one list of tracks. Build it off the main thread. */
class LibraryIndex(tracks: List<Track>) {
    private val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }

    val albums: List<Album> = tracks.groupBy { it.albumId }.map { (id, songs) ->
        val artists = songs.map { it.albumArtist ?: it.artist }.distinct()
        Album(
            id = id,
            title = songs.firstNotNullOfOrNull { it.album },
            artist = if (artists.size == 1) artists.single() else "Various artists",
            year = songs.maxOf { it.year },
            tracks = songs.sortedWith(ALBUM_ORDER),
        )
    }.sortedByText { it.title }

    // Grouped without regard to case, because tags are often inconsistent.
    val artists: List<Artist> = tracks.groupBy { it.artist?.lowercase() }.values.map { songs ->
        Artist(
            name = songs.first().artist,
            tracks = songs.sortedWith(compareBy<Track> { it.year }.thenBy { it.albumId }.then(ALBUM_ORDER)),
            albumCount = songs.distinctBy { it.albumId }.size,
        )
    }.sortedByText { it.name }

    val folders: List<Folder> = tracks.groupBy { it.folder }
        .map { (path, songs) -> Folder(path, songs.sortedBy { it.path.lowercase() }) }
        .sortedByText { it.name }

    private val songText = tracks.map { it to searchable(listOfNotNull(it.title, it.artist, it.album).joinToString("\n")) }
    private val albumText = albums.map { it to searchable(listOfNotNull(it.title, it.artist).joinToString("\n")) }
    private val artistText = artists.map { it to searchable(it.name.orEmpty()) }

    /** Every word must appear somewhere. Matches at the start of the title or name come first. */
    fun search(query: String): SearchResults {
        val words = searchable(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return SearchResults(query)
        fun <T> List<Pair<T, String>>.matching(limit: Int): List<T> =
            filter { (_, text) -> words.all { it in text } }
                .sortedBy { (_, text) -> if (text.startsWith(words.first())) 0 else 1 }
                .take(limit).map { it.first }
        return SearchResults(query, songText.matching(200), albumText.matching(20), artistText.matching(20))
    }

    private fun <T> List<T>.sortedByText(text: (T) -> String?): List<T> =
        map { it to text(it)?.let(collator::getCollationKey) }
            .sortedWith { a, b ->
                val x = a.second
                val y = b.second
                if (x == null || y == null) compareValues(x == null, y == null) else x.compareTo(y)
            }
            .map { it.first }
}
