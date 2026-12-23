package com.wondle.player.ui.pixel

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Every color of the device. The hue comes from the cover; how light each part is never changes. */
data class DeviceColors(
    val body: Int,
    val shine: Int,
    val edge: Int,
    val tick: Int,
    val ink: Int,
    val bezel: Int,
    val lcd: Int,
    val lcdInk: Int,
    val main: Int,
    val mainEdge: Int,
    val key: Int,
    val keyEdge: Int,
    val cream: Int = rgb(0xF7F5EC),
    val creamEdge: Int,
    val isDark: Boolean = false,
    /** Rows of '0' and '1' that repeat over the bare case, drawn in [patternInk]. */
    val pattern: List<String> = emptyList(),
    val patternInk: Int = body,
) {
    /** Between the screen and its ink, for things that are off or in the background. */
    val lcdDim: Int get() = mix(lcd, lcdInk, 0.28f)

    companion object {
        /** @param hue in radians. [chroma] 0 gives a grey device. */
        fun of(hue: Double, chroma: Double, darkCase: Boolean = false): DeviceColors {
            val c = if (chroma < GREY) 0.0 else 1.0
            fun color(light: Double, strength: Double) = oklch(light, c * strength, hue)
            val body = if (darkCase) color(0.30, 0.025) else color(0.865, 0.014)
            val edge = if (darkCase) color(0.20, 0.02) else color(0.70, 0.015)
            val cream = rgb(0xF7F5EC)
            return DeviceColors(
                body = body,
                shine = mix(body, WHITE, if (darkCase) 0.18f else 0.6f),
                edge = edge,
                tick = if (darkCase) color(0.52, 0.02) else color(0.63, 0.015),
                ink = if (darkCase) color(0.90, 0.02) else color(0.27, 0.03),
                bezel = if (darkCase) color(0.24, 0.035) else color(0.34, 0.05),
                lcd = color(0.79, 0.055),
                lcdInk = color(0.24, 0.045),
                main = color(if (darkCase) 0.50 else 0.46, maxOf(chroma, 0.10)),
                mainEdge = color(0.33, 0.09),
                key = if (darkCase) color(0.44, 0.03) else color(0.775, 0.035),
                keyEdge = if (darkCase) color(0.34, 0.03) else color(0.64, 0.035),
                creamEdge = mix(cream, color(0.70, 0.015), 0.75f),
                isDark = darkCase,
            )
        }

        /** Teal, used until something plays. */
        fun default(darkCase: Boolean = false) = of(TEAL, 0.07, darkCase)
    }
}

private const val GREY = 0.018
private const val TEAL = 3.21

/** Hues between these look orange or brown on a big key, so the next best color is used instead. */
private val ORANGE = 0.60..1.45

/** A cover reduced to a few colors, and the hue that suits the device best. */
class CoverColors private constructor(private val centers: Array<DoubleArray>, val hue: Double, val chroma: Double) {

    fun device(darkCase: Boolean) = DeviceColors.of(hue, chroma, darkCase)

    /** The middle of the cover in its own few colors, mixed with a regular dot pattern. */
    fun pixelate(source: Pixels, width: Int, height: Int): Pixels {
        val small = shrink(source, width, height)
        val rgbCenters = IntArray(centers.size) { labToRgb(centers[it]) }
        val out = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            val lab = rgbToLab(small[x, y])
            lab[0] += 0.13 * (BAYER[y % 8][x % 8] / 64.0 - 0.5)
            out[y * width + x] = rgbCenters[nearest(centers, lab)]
        }
        return Pixels(width, height, out)
    }

    companion object {
        fun of(cover: Pixels): CoverColors {
            val points = shrink(cover, 48, 48).colors.map(::rgbToLab)
            val (centers, share) = cluster(points, 6)
            val chroma = DoubleArray(centers.size) { hypot(centers[it][1], centers[it][2]) }
            val hue = DoubleArray(centers.size) { atan2(centers[it][2], centers[it][1]) }
            if (centers.indices.sumOf { chroma[it] * share[it] } < GREY) return CoverColors(centers, 0.0, 0.0)
            // Light yellows turn brown when darkened for a key, so prefer colors that are mid-dark already.
            val best = centers.indices.filter { hue[it] !in ORANGE && chroma[it] > 0.03 }
                .maxByOrNull { sqrt(share[it]) * chroma[it] * exp(-((centers[it][0] - 0.48) / 0.17).pow(2)) }
                ?.takeIf { share[it] > 0.01 }
                ?: return CoverColors(centers, 0.0, 0.0)
            return CoverColors(centers, hue[best], chroma[best])
        }
    }
}

/** Averages blocks of the picture, after cutting it to the wanted shape around the middle. */
fun shrink(source: Pixels, width: Int, height: Int): Pixels {
    val scale = minOf(source.width / width.toDouble(), source.height / height.toDouble())
    val left = (source.width - width * scale) / 2
    val top = (source.height - height * scale) / 2
    val out = IntArray(width * height)
    for (y in 0 until height) for (x in 0 until width) {
        val x0 = (left + x * scale).toInt().coerceIn(0, source.width - 1)
        val y0 = (top + y * scale).toInt().coerceIn(0, source.height - 1)
        val x1 = (left + (x + 1) * scale).toInt().coerceIn(x0 + 1, source.width)
        val y1 = (top + (y + 1) * scale).toInt().coerceIn(y0 + 1, source.height)
        var r = 0
        var g = 0
        var b = 0
        for (j in y0 until y1) for (i in x0 until x1) {
            val c = source[i, j]
            r += c shr 16 and 0xFF
            g += c shr 8 and 0xFF
            b += c and 0xFF
        }
        val n = (x1 - x0) * (y1 - y0)
        out[y * width + x] = rgb((r / n shl 16) or (g / n shl 8) or (b / n))
    }
    return Pixels(width, height, out)
}

/** K-means: finds [count] typical colors, and the share of the picture near each. */
private fun cluster(points: List<DoubleArray>, count: Int): Pair<Array<DoubleArray>, DoubleArray> {
    val centers = mutableListOf(points.minBy { it[0] }.copyOf())
    while (centers.size < count) centers += points.maxBy { p -> centers.minOf { distance(it, p) } }.copyOf()
    val result = centers.toTypedArray()
    val sizes = IntArray(count)
    repeat(20) {
        val sums = Array(count) { DoubleArray(3) }
        sizes.fill(0)
        for (p in points) {
            val i = nearest(result, p)
            sizes[i]++
            for (k in 0..2) sums[i][k] += p[k]
        }
        for (i in 0 until count) if (sizes[i] > 0) for (k in 0..2) result[i][k] = sums[i][k] / sizes[i]
    }
    return result to DoubleArray(count) { sizes[it] / points.size.toDouble() }
}

private fun distance(a: DoubleArray, b: DoubleArray): Double {
    val x = a[0] - b[0]
    val y = a[1] - b[1]
    val z = a[2] - b[2]
    return x * x + y * y + z * z
}

private fun nearest(centers: Array<DoubleArray>, point: DoubleArray): Int {
    var best = 0
    var bestDistance = Double.MAX_VALUE
    for (i in centers.indices) {
        val d = distance(centers[i], point)
        if (d < bestDistance) {
            best = i
            bestDistance = d
        }
    }
    return best
}

// OKLab describes colors the way eyes see them, so "equally light" really looks equally light.
private val LINEAR = DoubleArray(256) {
    val c = it / 255.0
    if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

private fun rgbToLab(color: Int): DoubleArray {
    val r = LINEAR[color shr 16 and 0xFF]
    val g = LINEAR[color shr 8 and 0xFF]
    val b = LINEAR[color and 0xFF]
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return doubleArrayOf(
        0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
    )
}

private fun labToLinear(lab: DoubleArray): DoubleArray {
    val l = (lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2]).pow(3)
    val m = (lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2]).pow(3)
    val s = (lab[0] - 0.0894841775 * lab[1] - 1.2914855480 * lab[2]).pow(3)
    return doubleArrayOf(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
    )
}

private fun labToRgb(lab: DoubleArray): Int {
    var color = 0
    for (c in labToLinear(lab)) {
        val v = c.coerceIn(0.0, 1.0)
        val encoded = if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055
        color = (color shl 8) or (encoded * 255 + 0.5).toInt()
    }
    return rgb(color)
}

/** Weakens the color until the screen can show it, but keeps its lightness. */
private fun oklch(light: Double, chroma: Double, hue: Double): Int {
    var c = chroma
    while (true) {
        val lab = doubleArrayOf(light, c * cos(hue), c * sin(hue))
        if (c < 0.002 || labToLinear(lab).all { it in -0.001..1.001 }) return labToRgb(lab)
        c *= 0.95
    }
}

private val BAYER = arrayOf(
    intArrayOf(0, 32, 8, 40, 2, 34, 10, 42), intArrayOf(48, 16, 56, 24, 50, 18, 58, 26),
    intArrayOf(12, 44, 4, 36, 14, 46, 6, 38), intArrayOf(60, 28, 52, 20, 62, 30, 54, 22),
    intArrayOf(3, 35, 11, 43, 1, 33, 9, 41), intArrayOf(51, 19, 59, 27, 49, 17, 57, 25),
    intArrayOf(15, 47, 7, 39, 13, 45, 5, 37), intArrayOf(63, 31, 55, 23, 61, 29, 53, 21),
)

/** A cover for music that has none. The same name always gives the same picture. */
fun patternCover(name: String, size: Int = 96): Pixels {
    val seed = (name.lowercase().hashCode() * -1640531527) ushr 8
    // Skips orange here too, so songs without a cover never end up with a grey device.
    val hue = (1.6 + (seed % 97) / 97.0 * 5.0).let { if (it > PI) it - 2 * PI else it }
    val far = oklch(0.32, 0.06, hue)
    val middle = oklch(0.56, 0.10, hue)
    val near = oklch(0.85, 0.06, hue + 2.2)
    val shape = seed / 97 % 6
    val out = IntArray(size * size) { i ->
        val x = (i % size + 0.5) / size * 8
        val y = (i / size + 0.5) / size * 8
        when (shape) {
            0 -> { // Hills
                val wave = sin(x * PI / 2.5)
                if (y > 5.5 + wave * 0.7) near else if (y > 3 + wave * 0.7) middle else far
            }
            1 -> hypot(x - 4, y - 4).let { if (it > 3.2) far else if (x > 4) near else middle } // Half moon
            2 -> if (hypot(x - 4, y - 8) < 4) near else if (hypot(x - 4, y - 4) < 4 && y < 4) middle else far // Two suns
            3 -> { // Bars
                val top = doubleArrayOf(3.0, 1.0, 4.5)[(x / 8 * 3).toInt().coerceAtMost(2)]
                val inside = x / 8 * 3 % 1 in 0.25..0.75
                if (!inside || y < top) far else if (y < top + 0.7) near else middle
            }
            4 -> if (y > 8 - (x - 3) * 1.5 && y > 3.5 + (x - 6) * 1.5) near else if (y > 8 - x * 1.7 && y > 2 + (x - 3.5) * 1.7) middle else far // Peaks
            else -> hypot(x, 8 - y).let { if (it < 4) near else if (it < 7) middle else far } // Ripple
        }
    }
    return Pixels(size, size, out)
}
