package com.wondle.player.ui.pixel

/** A small picture. Colors are 0xAARRGGBB. */
class Pixels(val width: Int, val height: Int, val colors: IntArray = IntArray(width * height)) {
    operator fun get(x: Int, y: Int): Int = colors[y * width + x]
}

fun rgb(value: Int): Int = value or (0xFF shl 24)

/** Moves color [a] towards [b]. 0 is a, 1 is b. */
fun mix(a: Int, b: Int, amount: Float): Int {
    fun channel(shift: Int): Int {
        val x = a shr shift and 0xFF
        val y = b shr shift and 0xFF
        return (x + (y - x) * amount + 0.5f).toInt() shl shift
    }
    return rgb(channel(16) or channel(8) or channel(0))
}

const val WHITE = -1
const val BLACK = 0xFF shl 24

enum class Align { Start, Center, End }

/** Draws big pixels into memory. Everything on screen is made from these few shapes. */
class PixelCanvas(val width: Int, val height: Int) {
    val pixels = Pixels(width, height)

    fun set(x: Int, y: Int, color: Int) {
        if (x in 0 until width && y in 0 until height) pixels.colors[y * width + x] = color
    }

    fun rect(x: Int, y: Int, w: Int, h: Int, color: Int) {
        for (j in y until y + h) for (i in x until x + w) set(i, j, color)
    }

    /** A rectangle with stepped corners. */
    fun box(x: Int, y: Int, w: Int, h: Int, color: Int, corner: Int = 2) {
        val steps = CORNERS[corner]
        for (j in 0 until h) {
            val inset = steps.getOrElse(minOf(j, h - 1 - j)) { 0 }
            rect(x + inset, y + j, w - 2 * inset, 1, color)
        }
    }

    /** [color] gets the distance from the middle and may return null to leave a pixel as it is. */
    inline fun disc(cx: Int, cy: Int, radius: Int, color: (dx: Int, dy: Int) -> Int?) {
        for (dy in -radius..radius) for (dx in -radius..radius) {
            if (dx * dx + dy * dy <= radius * radius + radius * 0.6f) color(dx, dy)?.let { set(cx + dx, cy + dy, it) }
        }
    }

    /** Shows [maxWidth] pixels of the text, starting [skip] pixels in, if a limit is given. */
    fun text(
        text: String,
        x: Int,
        y: Int,
        color: Int,
        font: PixelFont = PixelFont.Small,
        align: Align = Align.Start,
        maxWidth: Int = Int.MAX_VALUE,
        skip: Int = 0,
    ) {
        val mask = PixelText.mask(if (skip == 0) PixelText.fit(text, font, maxWidth) else text, font)
        val left = when (align) {
            Align.Start -> x
            Align.Center -> x - mask.width / 2
            Align.End -> x - mask.width
        }
        val top = y - (mask.height - font.height) / 2 // Fallback text is a little taller.
        for (j in 0 until mask.height) for (i in 0 until minOf(maxWidth, mask.width - skip)) {
            if (i + skip >= 0 && mask.on[j * mask.width + i + skip]) set(left + i, top + j, color)
        }
    }

    fun icon(icon: Icon, x: Int, y: Int, color: Int) {
        icon.rows.forEachIndexed { j, row -> row.forEachIndexed { i, bit -> if (bit == '1') set(x + i, y + j, color) } }
    }

    fun image(image: Pixels, x: Int, y: Int, frame: Int? = null) {
        if (frame != null) rect(x - 1, y - 1, image.width + 2, image.height + 2, frame)
        for (j in 0 until image.height) for (i in 0 until image.width) set(x + i, y + j, image[i, j])
    }

    private companion object {
        val CORNERS = listOf(listOf(), listOf(1), listOf(2, 1), listOf(3, 2, 1), listOf(4, 2, 1, 1))
    }
}

enum class Icon(rows: String) {
    Songs("0011111 0010001 0010001 0010001 0110011 1110111 0100010"),
    Albums("0011100 0111110 1110111 1100011 1110111 0111110 0011100"),
    Artists("0011100 0111110 0111110 0011100 0111110 1111111 1111111"),
    Folders("1110000 1111111 1000001 1011101 1011101 1000001 1111111"),
    Playlists("1011111 0000000 1011111 0000000 1011111 0000000 1011111"),
    Find("0111000 1000100 1000100 1000100 0111100 0000110 0000011"),
    Add("0001000 0001000 0101010 0011100 0001000 0000000 1111111"),
    Play("1000 1100 1110 1111 1110 1100 1000"),
    Back("0001 0011 0111 1111 0111 0011 0001"),
    Previous("11000001 11000011 11000111 11011111 11011111 11000111 11000011 11000001"),
    Next("10000011 11000011 11100011 11111011 11111011 11100011 11000011 10000011"),
    BigPlay("1100000 1111000 1111110 1111111 1111111 1111110 1111000 1100000"),
    Pause("111000111 111000111 111000111 111000111 111000111 111000111 111000111 111000111"),
    Plus("0001000 0001000 0001000 1111111 0001000 0001000 0001000"),
    More("11011011 11011011"),
    Drag("11111 00000 11111 00000 11111"),
    ;

    val rows: List<String> = rows.split(' ')
    val width: Int get() = rows[0].length
    val height: Int get() = rows.size
}
