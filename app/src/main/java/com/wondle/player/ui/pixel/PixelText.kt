package com.wondle.player.ui.pixel

import java.text.Normalizer

/** Which pixels of a piece of text are on. */
class Mask(val width: Int, val height: Int, val on: BooleanArray)

/** Letters are drawn by hand, on a grid 5 or 7 pixels high. */
enum class PixelFont(val height: Int, glyphs: List<String>) {
    Small(5, SMALL_GLYPHS),
    Big(7, BIG_GLYPHS);

    /** Rows of '0' and '1' for each character. */
    val glyphs: Map<Char, List<String>> = glyphs.associate { it.first() to it.drop(1).split('/') }
}

object PixelText {
    /**
     * Draws text that the hand-made letters can't show, such as Arabic, with the phone's own fonts.
     * Set by the app. Without it, unknown characters become a question mark.
     */
    @Volatile
    var fallback: ((text: String, height: Int) -> Mask)? = null

    private val cache = object : LinkedHashMap<Pair<String, PixelFont>, Mask>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, PixelFont>, Mask>) = size > 600
    }

    private val MARKS = Regex("\\p{Mn}+")
    private val SAME_LOOK = mapOf(
        '’' to "'", '‘' to "'", '`' to "'", '´' to "'", '“' to "\"", '”' to "\"", '«' to "\"", '»' to "\"",
        '–' to "-", '—' to "-", '−' to "-", '·' to "-", '•' to "-", '…' to "..", '｜' to "|", '／' to "/", '：' to ":",
        '？' to "?", '＂' to "\"", 'Œ' to "OE", 'Æ' to "AE", 'Ø' to "O", 'Ł' to "L", 'Đ' to "D", '\u00a0' to " ", '\t' to " ",
        '{' to "(", '}' to ")", '\\' to "/", '^' to "", '♪' to "", '×' to "X", '&' to "&",
    )

    /** Capitals without accents, the way old displays wrote them. */
    fun simplify(text: String): String = buildString {
        for (c in MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").uppercase()) append(SAME_LOOK[c] ?: c)
    }

    fun mask(text: String, font: PixelFont): Mask {
        val key = text to font
        synchronized(cache) { cache[key] }?.let { return it }
        val made = draw(text, font)
        synchronized(cache) { cache[key] = made }
        return made
    }

    fun width(text: String, font: PixelFont): Int = mask(text, font).width

    /** The longest start of the text that fits, with dots if anything was cut. */
    fun fit(text: String, font: PixelFont, maxWidth: Int): String {
        if (width(text, font) <= maxWidth) return text
        var low = 0
        var high = text.length
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (width(text.take(middle).trimEnd(' ', ',') + "..", font) <= maxWidth) low = middle else high = middle - 1
        }
        return text.take(low).trimEnd(' ', ',') + ".."
    }

    /** Breaks a text into lines at its spaces. */
    fun wrap(text: String, font: PixelFont, maxWidth: Int): List<String> {
        val lines = mutableListOf<String>()
        for (word in text.split(' ')) {
            val longer = lines.lastOrNull()?.let { "$it $word" }
            if (longer != null && width(longer, font) <= maxWidth) lines[lines.lastIndex] = longer else lines += word
        }
        return lines
    }

    private fun draw(text: String, font: PixelFont): Mask {
        val simple = simplify(text)
        val other = fallback
        if (other != null && simple.any { it !in font.glyphs }) return other(text, font.height + 3)
        val rows = simple.map { font.glyphs[it] ?: font.glyphs.getValue('?') }
        val width = (rows.sumOf { it[0].length + 1 } - 1).coerceAtLeast(0)
        val on = BooleanArray(width * font.height)
        var x = 0
        for (glyph in rows) {
            glyph.forEachIndexed { y, row -> row.forEachIndexed { i, bit -> if (bit == '1') on[y * width + x + i] = true } }
            x += glyph[0].length + 1
        }
        return Mask(width, font.height, on)
    }
}

// The character, then its rows from top to bottom.
private val SMALL_GLYPHS get() = listOf(
    "A010/101/111/101/101",
    "B110/101/110/101/110",
    "C011/100/100/100/011",
    "D110/101/101/101/110",
    "E111/100/110/100/111",
    "F111/100/110/100/100",
    "G011/100/101/101/011",
    "H101/101/111/101/101",
    "I111/010/010/010/111",
    "J001/001/001/101/010",
    "K101/101/110/101/101",
    "L100/100/100/100/111",
    "M10001/11011/10101/10001/10001",
    "N1001/1101/1011/1001/1001",
    "O111/101/101/101/111",
    "P110/101/110/100/100",
    "Q0110/1001/1001/1010/0101",
    "R110/101/110/101/101",
    "S011/100/010/001/110",
    "T111/010/010/010/010",
    "U101/101/101/101/111",
    "V101/101/101/101/010",
    "W10001/10001/10101/11011/10001",
    "X101/101/010/101/101",
    "Y101/101/010/010/010",
    "Z111/001/010/100/111",
    "0111/101/101/101/111",
    "1010/110/010/010/111",
    "2110/001/010/100/111",
    "3110/001/010/001/110",
    "4101/101/111/001/001",
    "5111/100/110/001/110",
    "6011/100/111/101/111",
    "7111/001/010/010/010",
    "8111/101/111/101/111",
    "9111/101/111/001/110",
    ":0/1/0/1/0",
    "-000/000/111/000/000",
    "+000/010/111/010/000",
    "/001/001/010/100/100",
    " 00/00/00/00/00",
    ".0/0/0/0/1",
    "'1/1/0/0/0",
    "%101/001/010/100/101",
    "&010/101/010/101/011",
    ",00/00/00/01/10",
    ">100/110/111/110/100",
    "!1/1/1/0/1",
    "?110/001/010/000/010",
    "(01/10/10/10/01",
    ")10/01/01/01/10",
    "[11/10/10/10/11",
    "]11/01/01/01/11",
    "\"101/101/000/000/000",
    "#10100/11111/01010/11111/00101",
    "*101/010/101/000/000",
    "=000/111/000/111/000",
    ";01/00/01/01/10",
    "_000/000/000/000/111",
    "@0110/1011/1011/1000/0110",
    "\$011/110/011/110/010",
    "<001/010/100/010/001",
    "~0000/0101/1010/0000/0000",
    "|1/1/1/1/1",
)

private val BIG_GLYPHS get() = listOf(
    "A0110/1001/1001/1111/1001/1001/1001",
    "B1110/1001/1001/1110/1001/1001/1110",
    "C0111/1000/1000/1000/1000/1000/0111",
    "D1110/1001/1001/1001/1001/1001/1110",
    "E1111/1000/1000/1110/1000/1000/1111",
    "F1111/1000/1000/1110/1000/1000/1000",
    "G0111/1000/1000/1011/1001/1001/0111",
    "H1001/1001/1001/1111/1001/1001/1001",
    "I111/010/010/010/010/010/111",
    "L1000/1000/1000/1000/1000/1000/1111",
    "M10001/11011/10101/10101/10001/10001/10001",
    "N1001/1101/1101/1011/1011/1001/1001",
    "O0110/1001/1001/1001/1001/1001/0110",
    "P1110/1001/1001/1110/1000/1000/1000",
    "R1110/1001/1001/1110/1100/1010/1001",
    "S0111/1000/1000/0110/0001/0001/1110",
    "T11111/00100/00100/00100/00100/00100/00100",
    "U1001/1001/1001/1001/1001/1001/0110",
    "V10001/10001/10001/10001/01010/01010/00100",
    "Y10001/10001/01010/00100/00100/00100/00100",
    " 00/00/00/00/00/00/00",
    ",00/00/00/00/00/01/10",
    "J0001/0001/0001/0001/0001/1001/0110",
    "K1001/1001/1010/1100/1010/1001/1001",
    "Q0110/1001/1001/1001/1001/1010/0101",
    "W10001/10001/10001/10101/10101/11011/10001",
    "X1001/1001/0110/0110/0110/1001/1001",
    "Z1111/0001/0010/0100/1000/1000/1111",
    ".0/0/0/0/0/0/1",
    "'1/1/0/0/0/0/0",
    "&0100/1010/1010/0100/1011/1010/0101",
    "-000/000/000/111/000/000/000",
    "00110/1001/1001/1001/1001/1001/0110",
    "1010/110/010/010/010/010/111",
    "20110/1001/0001/0010/0100/1000/1111",
    "31110/0001/0001/0110/0001/0001/1110",
    "41001/1001/1001/1111/0001/0001/0001",
    "51111/1000/1110/0001/0001/0001/1110",
    "60110/1000/1000/1110/1001/1001/0110",
    "71111/0001/0010/0010/0100/0100/0100",
    "80110/1001/1001/0110/1001/1001/0110",
    "90110/1001/1001/0111/0001/0001/0110",
    "!1/1/1/1/1/0/1",
    "?0110/1001/0001/0010/0010/0000/0010",
    "(01/10/10/10/10/10/01",
    ")10/01/01/01/01/01/10",
    "[11/10/10/10/10/10/11",
    "]11/01/01/01/01/01/11",
    "\"101/101/000/000/000/000/000",
    "#01010/01010/11111/01010/11111/01010/01010",
    "*000/101/010/101/000/000/000",
    "=000/000/111/000/111/000/000",
    ";00/01/00/00/00/01/10",
    ":0/0/1/0/0/1/0",
    "_000/000/000/000/000/000/111",
    "@01110/10001/10111/10101/10111/10000/01110",
    "\$00100/01111/10100/01110/00101/11110/00100",
    "<001/001/010/100/010/001/001",
    ">100/100/010/001/010/100/100",
    "~00000/00000/01000/10101/00010/00000/00000",
    "|1/1/1/1/1/1/1",
    "/001/001/010/010/010/100/100",
    "+000/000/010/111/010/000/000",
    "%1001/0001/0010/0010/0100/1000/1001",
)
