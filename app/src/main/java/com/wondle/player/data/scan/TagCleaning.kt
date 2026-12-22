package com.wondle.player.data.scan

private val SUPPORTED_EXTENSIONS =
    setOf("mp3", "m4a", "mp4", "aac", "flac", "ogg", "oga", "opus", "wav")

fun isSupportedAudio(path: String): Boolean =
    path.substringAfterLast('/').substringAfterLast('.', "").lowercase() in SUPPORTED_EXTENSIONS

/** MediaStore reports missing tags as null, blank, or the literal text "<unknown>". */
fun cleanTag(raw: String?): String? =
    raw?.trim()?.takeUnless { it.isEmpty() || it.equals("<unknown>", ignoreCase = true) }

fun titleOrFileName(rawTitle: String?, path: String): String {
    cleanTag(rawTitle)?.let { return it }
    val fileName = path.substringAfterLast('/')
    return fileName.substringBeforeLast('.').ifBlank { fileName }
}

/** MediaStore packs disc and track into one number: 2005 is disc 2, track 5. */
fun splitTrackNumber(raw: Int): Pair<Int, Int> =
    if (raw <= 0) 0 to 0 else raw / 1000 to raw % 1000
