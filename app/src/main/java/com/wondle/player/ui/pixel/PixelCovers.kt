package com.wondle.player.ui.pixel

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wondle.player.data.Cover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

/** The squares that covers in lists are made of. 48 dp, as in a row, is 32 of them. */
private val FINE_PIXEL = 1.5.dp

/** A cover for the player: the picture itself, and the colors it gives the device. */
class BigCover(val source: Pixels, val colors: CoverColors)

/**
 * Loads covers and keeps the ones that were shown last. [load] runs in the background and returns
 * null, or throws, for music without a cover. Such music gets a picture made from its name.
 */
class CoverStore(private val load: (Cover, sizePx: Int) -> Pixels?) {
    private val pictures = object : LruCache<Triple<Cover, String, Int>, ImageBitmap>(24 * 1024) {
        override fun sizeOf(key: Triple<Cover, String, Int>, value: ImageBitmap) = 1 + value.width * value.height / 256 // KB
    }
    private val big = LruCache<Pair<Cover, String>, BigCover>(6)

    // Reading many files at once would only make them wait for each other.
    private val background = Dispatchers.IO.limitedParallelism(3)

    fun cachedPicture(cover: Cover, name: String, size: Int): ImageBitmap? = pictures.get(Triple(cover, name, size))

    fun cachedBig(cover: Cover, name: String): BigCover? = big.get(cover to name)

    /** A cover for lists. A [sharp] one is about [size] pixels large, others have exactly that many. */
    suspend fun picture(cover: Cover, name: String, size: Int, sharp: Boolean): ImageBitmap =
        cachedPicture(cover, name, size) ?: withContext(background) {
            val picture = read(cover, if (sharp) size else size * 3)
            // Made larger first, then shrunk, so its edges are smooth.
            val source = picture ?: patternCover(name, size * 3)
            val shown = (if (sharp && picture != null) picture else shrink(source, size, size)).toBitmap(1).asImageBitmap()
            shown.prepareToDraw() // Moves it to the graphics memory now, not in the middle of scrolling.
            shown.also { if (picture != null || cover.videoId == null) pictures.put(Triple(cover, name, size), it) }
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
private fun rememberPicture(cover: Cover?, name: String, size: Int, sharp: Boolean): ImageBitmap? {
    val store = LocalCovers.current
    val picture by produceState(cover?.let { store.cachedPicture(it, name, size) }, store, cover, name, size) {
        value = cover?.let { store.picture(it, name, size, sharp) }
    }
    return picture
}

/** A cover that is [size] wide, made of small squares unless it is [sharp]. */
@Composable
fun CoverPicture(cover: Cover?, name: String, modifier: Modifier, size: Dp = 48.dp, sharp: Boolean = false) {
    val count = with(LocalDensity.current) { size.roundToPx() / if (sharp) 1 else FINE_PIXEL.roundToPx().coerceAtLeast(1) }
    val picture = rememberPicture(cover, name, count.coerceAtLeast(1), sharp)
    Box(modifier.background(Color(LocalDevice.current.lcdDim))) {
        if (picture != null) Image(
            picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            filterQuality = if (sharp) FilterQuality.Medium else FilterQuality.None, // None keeps the squares hard.
        )
    }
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
