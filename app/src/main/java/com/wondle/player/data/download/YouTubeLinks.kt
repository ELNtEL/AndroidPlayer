package com.wondle.player.data.download

// The part before the host must not be a letter, digit or dash, so "notyoutube.com" is refused.
private val YOUTUBE_VIDEO = Regex(
    """(?<![A-Za-z0-9-])(?:youtube(?:-nocookie)?\.com/(?:watch\?(?:[^\s#]*&)?v=|shorts/|live/|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""",
)

/**
 * Finds the 11-character video ID in a link, or in shared text that contains one. Null if there is
 * none. Only this ID is ever passed on, so shared text can't add options to the yt-dlp command.
 */
fun youTubeVideoId(text: String): String? = YOUTUBE_VIDEO.find(text)?.groupValues?.get(1)

fun youTubeUrl(videoId: String) = "https://www.youtube.com/watch?v=$videoId"

/** yt-dlp is told to name files "Title [videoId].ext". This gets the title back. */
fun titleFromFileName(name: String): String =
    name.substringAfterLast('/').substringBeforeLast(" [").ifBlank { name }

/** yt-dlp prints the file name before it starts, which is the first time the title is known. */
fun titleFromOutput(line: String): String? =
    line.substringAfter("[download] Destination: ", "").trim().ifEmpty { null }?.let(::titleFromFileName)

/** The error in yt-dlp's output. Its warnings are normal, so they are ignored. */
private fun errorIn(output: String?): String = output.orEmpty().lines().firstOrNull { it.startsWith("ERROR:") }
    ?.removePrefix("ERROR:")?.trim() ?: output.orEmpty().trim()

fun isConnectionProblem(output: String?): Boolean {
    val error = errorIn(output)
    return listOf("resolve host", "failed to resolve", "network is unreachable", "no address associated", "timed out")
        .any { error.contains(it, ignoreCase = true) }
}

/** Turns yt-dlp's error output into one sentence. [what] is what was being tried. */
fun describeFailure(output: String?, what: String = "The download"): String {
    val error = errorIn(output)
    fun has(vararg texts: String) = texts.any { error.contains(it, ignoreCase = true) }
    return when {
        isConnectionProblem(output) -> "Couldn't reach YouTube. Check your connection."
        has("confirm your age") -> "This video needs a signed-in account, so it can't be used here."
        has("sign in to confirm") -> "YouTube is refusing this connection. Try again later."
        has("private video", "video unavailable", "not available", "removed") -> "This video isn't available."
        has("no space left", "ENOSPC") -> "Your phone's storage is full."
        error.isEmpty() -> "$what failed."
        else -> "$what failed: ${error.take(140)}"
    }
}
