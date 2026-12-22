package com.wondle.player.data.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [title] and [percent] are null until they are known. */
data class Download(
    val videoId: String,
    val title: String? = null,
    val percent: Int? = null,
    val started: Boolean = false,
)

/** The title that was saved, and whether it was in the library before. */
data class SavedSong(val title: String, val alreadyThere: Boolean = false)

fun interface AudioDownloader {
    /** Saves the audio of one video. Cancelling the coroutine stops the download. */
    suspend fun download(videoId: String, onProgress: (title: String?, percent: Int?) -> Unit): SavedSong
}

/**
 * Songs waiting to be downloaded, handled one at a time. The first item is the current one.
 * Call everything here from the main thread; only progress may arrive from another one.
 */
class DownloadQueue(
    private val downloader: AudioDownloader,
    private val describeError: (Exception) -> String,
    private val onMessage: (String) -> Unit,
) {
    private val _items = MutableStateFlow<List<Download>>(emptyList())
    val items: StateFlow<List<Download>> = _items.asStateFlow()

    private var current: Job? = null

    /** False if this video is already waiting. */
    fun add(videoId: String, title: String? = null): Boolean {
        if (_items.value.any { it.videoId == videoId }) return false
        _items.update { it + Download(videoId, title) }
        return true
    }

    fun cancel(videoId: String) {
        val job = current
        if (job != null && _items.value.firstOrNull()?.videoId == videoId) job.cancel() else remove(videoId)
    }

    /** Works through the queue, including songs added meanwhile, and returns when it is empty. */
    suspend fun runAll() {
        try {
            while (true) {
                val next = _items.value.firstOrNull() ?: return
                coroutineScope {
                    current = launch { run(next.videoId) }
                }
                current = null
                remove(next.videoId)
            }
        } finally {
            // Only has songs left if Android stopped the service.
            current = null
            _items.value = emptyList()
        }
    }

    private suspend fun run(videoId: String) {
        change(videoId) { it.copy(started = true) }
        try {
            val saved = downloader.download(videoId) { title, percent ->
                change(videoId) { it.copy(title = title ?: it.title, percent = percent ?: it.percent) }
            }
            onMessage(if (saved.alreadyThere) "Already on your phone: ${saved.title}" else "Downloaded: ${saved.title}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onMessage(describeError(e))
        }
    }

    private fun change(videoId: String, transform: (Download) -> Download) =
        _items.update { list -> list.map { if (it.videoId == videoId) transform(it) else it } }

    private fun remove(videoId: String) = _items.update { list -> list.filterNot { it.videoId == videoId } }
}
