package com.wondle.player.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlin.random.Random

/** The chosen song first, then everything else in random order. */
fun <T> shuffledFrom(items: List<T>, startIndex: Int, random: Random = Random): List<T> =
    listOf(items[startIndex]) + items.filterIndexed { i, _ -> i != startIndex }.shuffled(random)

/**
 * Restores the order from before shuffling. Songs added since then stay behind whichever song
 * they currently follow, so "play next" still means next.
 */
fun unshuffled(current: List<String>, original: List<String>): List<String> {
    val place = HashMap<String, Int>(original.size)
    original.forEachIndexed { i, id -> place[id] = i }
    val followers = LinkedHashMap<String?, MutableList<String>>()
    var previous: String? = null
    for (id in current) {
        if (id in place) previous = id else followers.getOrPut(previous) { mutableListOf() } += id
    }
    return buildList(current.size) {
        followers[null]?.let(::addAll)
        for (id in current.filter { it in place }.sortedBy { place[it] }) {
            add(id)
            followers[id]?.let(::addAll)
        }
    }
}

/**
 * Shuffles by really reordering the queue, rather than using the player's hidden shuffle order.
 * The queue on screen is then exactly what will play, and dragging a song works the same way
 * whether or not shuffle is on.
 */
class QueueManager(private val player: Player, private val random: Random = Random) {
    /** mediaIds in their unshuffled order, or null when shuffle is off. */
    var originalOrder: List<String>? = null
        private set

    val isShuffled: Boolean get() = originalOrder != null

    fun items(): List<MediaItem> = List(player.mediaItemCount) { player.getMediaItemAt(it) }

    fun setShuffled(shuffled: Boolean) {
        if (shuffled == isShuffled) return
        val items = items()
        val current = player.currentMediaItemIndex
        if (shuffled) {
            originalOrder = items.map { it.mediaId }
            if (items.isNotEmpty()) rearrange(shuffledFrom(items, current, random))
        } else {
            val byId = items.associateBy { it.mediaId }
            val order = unshuffled(items.map { it.mediaId }, originalOrder.orEmpty())
            originalOrder = null
            if (items.isNotEmpty()) rearrange(order.map(byId::getValue))
        }
    }

    /** Orders a brand-new queue before it reaches the player. Returns the queue and start index. */
    fun arrangeNew(items: List<MediaItem>, startIndex: Int): Pair<List<MediaItem>, Int> {
        if (!isShuffled || items.isEmpty()) return items to startIndex
        originalOrder = items.map { it.mediaId }
        return shuffledFrom(items, startIndex.coerceIn(items.indices), random) to 0
    }

    fun restore(items: List<MediaItem>, index: Int, positionMs: Long, original: List<String>?) {
        originalOrder = original
        player.setMediaItems(items, index, positionMs)
    }

    /** Replaces everything around the current song, which keeps playing without a break. */
    private fun rearrange(target: List<MediaItem>) {
        val playing = player.currentMediaItem ?: return
        val split = target.indexOfFirst { it.mediaId == playing.mediaId }
        player.removeMediaItems(player.currentMediaItemIndex + 1, player.mediaItemCount)
        player.removeMediaItems(0, player.currentMediaItemIndex)
        player.addMediaItems(target.subList(split + 1, target.size))
        player.addMediaItems(0, target.subList(0, split))
    }
}
