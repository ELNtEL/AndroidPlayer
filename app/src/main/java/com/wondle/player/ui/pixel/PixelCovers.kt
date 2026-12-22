package com.wondle.player.ui.pixel

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import com.wondle.player.data.Cover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

/** A cover for the player: the picture itself, and the colors it gives the device. */
class BigCover(val source: Pixels, val colors: CoverColors)

/**
 * Loads covers and keeps small pixel versions of them. [load] runs in the background and returns
 * null, or throws, for music without a cover. Such music gets a picture made from its name.
 */
class CoverStore(private val load: (Cover, sizePx: Int) -> Pixels?) {
    private val small = LruCache<Triple<Cover, String, Int>, Pixels>(400)
    private val big = LruCache<Pair<Cover, String>, BigCover>(6)

    // Reading many files at once would only make them wait for each other.
    private val background = Dispatchers.IO.limitedParallelism(3)

    fun cachedSmall(cover: Cover, name: String, size: Int): Pixels? = small.get(Triple(cover, name, size))

    fun cachedBig(cover: Cover, name: String): BigCover? = big.get(cover to name)

    suspend fun small(cover: Cover, name: String, size: Int): Pixels =
        cachedSmall(cover, name, size) ?: withContext(background) {
            val picture = read(cover, size * 4)
            shrink(picture ?: patternCover(name), size, size).also {
                // A picture from the internet may still come when the connection is back.
                if (picture != null || cover.videoId == null) small.put(Triple(cover, name, size), it)
            }
        }

    suspend fun big(cover: Cover, name: String): BigCover =
        cachedBig(cover, name) ?: withContext(background) {
            val picture = read(cover, 320)
            val source = picture ?: patternCover(name)
            BigCover(source, CoverColors.of(source)).also {
                if (picture != null || cover.videoId == null) big.put(cover to name, it)
            }
        }

    private fun read(cover: Cover, sizePx: Int): Pixels? = try {
        load(cover, sizePx)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // No cover, or a damaged file.
    }
}

/** Screens drawn without the app around them, as in tests, show the made-up covers. */
val LocalCovers = staticCompositionLocalOf { CoverStore { _, _ -> null } }

@Composable
fun rememberSmallCover(cover: Cover?, name: String, size: Int): Pixels? {
    val store = LocalCovers.current
    val pixels by produceState(cover?.let { store.cachedSmall(it, name, size) }, store, cover, name, size) {
        value = cover?.let { store.small(it, name, size) }
    }
    return pixels
}

/** Keeps showing the last cover until the next one is ready, so the device doesn't flash. */
@Composable
fun rememberBigCover(cover: Cover?, name: String): BigCover? {
    val store = LocalCovers.current
    val big by produceState(cover?.let { store.cachedBig(it, name) }, store, cover, name) {
        value = cover?.let { store.big(it, name) }
    }
    return big
}

fun Bitmap.toPixels(): Pixels {
    // Bitmaps kept in graphics memory can't be read directly.
    val readable = if (config == Bitmap.Config.ARGB_8888) this else copy(Bitmap.Config.ARGB_8888, false)
    val colors = IntArray(readable.width * readable.height)
    readable.getPixels(colors, 0, readable.width, 0, 0, readable.width, readable.height)
    return Pixels(readable.width, readable.height, colors)
}

/** Every pixel becomes a hard-edged square of [scale] x [scale]. */
fun Pixels.toBitmap(scale: Int): Bitmap {
    val small = Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888)
    return Bitmap.createScaledBitmap(small, width * scale, height * scale, /* filter = */ false)
}

/** Draws text with the phone's fonts and turns it into pixels, for scripts we have no letters for. */
fun systemTextMask(text: String, height: Int): Mask {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = WHITE
        typeface = Typeface.DEFAULT_BOLD
        textSize = height * 1.05f
    }
    val width = ceil(paint.measureText(text)).toInt().coerceIn(1, 4_000)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).drawText(text, 0f, height * 0.78f, paint)
    val pixels = bitmap.toPixels()
    bitmap.recycle()
    return Mask(width, height, BooleanArray(width * height) { (pixels.colors[it] ushr 24) > 105 })
}
