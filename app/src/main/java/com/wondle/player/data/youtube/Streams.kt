package com.wondle.player.data.youtube

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

/** Where the sound of a video is, until [expiresAtMs]. */
data class AudioStream(val url: String, val headers: Map<String, String>, val expiresAtMs: Long)

/** The message is a sentence for the user. */
class StreamException(message: String, val noConnection: Boolean = false, cause: Throwable? = null) : IOException(message, cause)

fun interface StreamSource {
    /** Takes a few seconds, and throws an IOException if it doesn't work. */
    fun findStream(videoId: String): AudioStream
}

private val EXPIRES = Regex("[?&]expire=(\\d{1,12})(?:&|$)")
private const val HOUR_MS = 60 * 60 * 1_000L

/** Reads "address {headers}", the way [YtDlp] asks for it. Only YouTube's own servers are accepted. */
fun parseStream(output: String, nowMs: Long = System.currentTimeMillis()): AudioStream? {
    val line = output.lineSequence().firstOrNull { it.startsWith("https://") } ?: return null
    val url = line.substringBefore(' ')
    val host = try {
        URI(url).host
    } catch (_: URISyntaxException) {
        null
    }
    if (host == null || !host.endsWith(".googlevideo.com")) return null
    val headers = try {
        val json = JSONObject(line.substringAfter(' ', "{}"))
        json.keys().asSequence().associateWith { json.getString(it) }
    } catch (_: JSONException) {
        emptyMap()
    }
    val expires = EXPIRES.find(url)?.groupValues?.get(1)?.toLong()?.times(1_000) ?: (nowMs + HOUR_MS)
    return AudioStream(url, headers, expires)
}

/** Remembers addresses, because finding one is slow. They stop working after some hours. */
class StreamCache(private val source: StreamSource, private val now: () -> Long = System::currentTimeMillis) {
    private val streams = object : LinkedHashMap<String, AudioStream>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, AudioStream>) = size > 50
    }

    private val lookups = ConcurrentHashMap<String, ReentrantLock>()

    /** If someone else is already looking for this address, this waits for their answer. */
    fun get(videoId: String): AudioStream {
        known(videoId)?.let { return it }
        val lookup = lookups.getOrPut(videoId) { ReentrantLock() }
        lookup.lockInterruptibly()
        try {
            return known(videoId) ?: source.findStream(videoId).also { synchronized(streams) { streams[videoId] = it } }
        } finally {
            lookup.unlock()
        }
    }

    private fun known(videoId: String): AudioStream? =
        synchronized(streams) { streams[videoId] }?.takeIf { it.expiresAtMs - now() > 5 * 60_000 }

    fun forget(videoId: String) {
        synchronized(streams) { streams.remove(videoId) }
    }
}
