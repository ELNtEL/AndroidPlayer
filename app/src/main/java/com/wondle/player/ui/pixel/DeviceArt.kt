package com.wondle.player.ui.pixel

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** A place on the pixel grid. */
data class Area(val x: Int, val y: Int, val width: Int, val height: Int) {
    val right: Int get() = x + width
    val bottom: Int get() = y + height
}

const val CONTENT_WIDTH = 118
const val KEY_HEIGHT = 16
const val PLAY_KEY_HEIGHT = 18
const val ROW_HEIGHT = 17
const val MENU_ROW_HEIGHT = 16
const val TILE_WIDTH = 32
const val TILE_HEIGHT = 43
const val HEADER_HEIGHT = 12
const val ROW_COVER = 13
const val TILE_COVER = 28
const val MINI_HEIGHT = 24
const val DIAL_SIZE = 48
const val TONE_HEIGHT = 16
private const val GAP = 4

/** Fits the device to a phone: [unit] is how many real pixels one big pixel takes. */
class Grid(val unit: Int, val columns: Int, val rows: Int, val top: Int, val bottom: Int) {
    val left: Int = (columns - CONTENT_WIDTH) / 2

    /** The shell's screen, filling everything above [below]. */
    fun screenAbove(below: Int) = Area(left, top, CONTENT_WIDTH, below - GAP - top)

    /** [count] keys side by side, as wide as the screen. */
    fun keyRow(y: Int, count: Int, height: Int = KEY_HEIGHT): List<Area> {
        val width = (CONTENT_WIDTH - (count - 1) * 3) / count
        return List(count) { Area(left + it * (width + 3), y, width, height) }
    }

    /** Space for the speaker holes, which only appear if the phone is tall enough. */
    private val grille = if (bottom - top > 250) 11 else 0
    val grilleY: Int? get() = if (grille > 0) bottom - 6 else null
    val lastRow: Int = bottom - grille - KEY_HEIGHT

    companion object {
        fun of(widthPx: Int, heightPx: Int, topInsetPx: Int, bottomInsetPx: Int): Grid {
            // Whole numbers only: every big pixel must have the same size.
            val unit = minOf(widthPx / 124, heightPx / 222).coerceAtLeast(1)
            fun up(px: Int) = (px + unit - 1) / unit
            val rows = up(heightPx)
            return Grid(unit, up(widthPx), rows, maxOf(5, up(topInsetPx) + 2), rows - maxOf(5, up(bottomInsetPx) + 2))
        }
    }
}

/** The part of a screen that shows things, inside its frame. */
fun lcdOf(screen: Area, label: Boolean = true) =
    Area(screen.x + 6, screen.y + 6, screen.width - 12, screen.height - 12 - if (label) 9 else 0)

class PlayerLayout(grid: Grid) {
    val bottomKeys = grid.keyRow(grid.lastRow, 3)
    val playKeys = grid.keyRow(grid.lastRow - GAP - 1 - PLAY_KEY_HEIGHT, 3, PLAY_KEY_HEIGHT)
    val dial = Area(grid.left + 1, playKeys[0].y - GAP - DIAL_SIZE, DIAL_SIZE, DIAL_SIZE)
    val tones = List(3) { Area(grid.left + 54, dial.y + it * TONE_HEIGHT, 64, TONE_HEIGHT) }
    val screen = grid.screenAbove(dial.y)
    val lcd = lcdOf(screen)
    val picture = Area(lcd.x + 2, lcd.y + 11, 102, (lcd.height - 36).coerceAtLeast(20))
}

class LibraryLayout(grid: Grid, miniPlayer: Boolean) {
    private val miniY = grid.bottom - MINI_HEIGHT
    val mini = Area(grid.left, miniY, 99, MINI_HEIGHT)
    val miniKey = Area(grid.left + 101, miniY + 3, 17, 18)
    private val stripY = (if (miniPlayer) miniY - GAP else grid.bottom) - KEY_HEIGHT
    val strip = List(7) { Area(grid.left + it * 17, stripY, 16, KEY_HEIGHT) }
    val screen = grid.screenAbove(stripY)
    val lcd = lcdOf(screen)
    val list = Area(lcd.x, lcd.y + HEADER_HEIGHT, lcd.width, lcd.height - HEADER_HEIGHT - 1)
}

class QueueLayout(grid: Grid) {
    val keys = grid.keyRow(grid.lastRow, 3)
    val screen = grid.screenAbove(grid.lastRow)
    val lcd = lcdOf(screen)
    val list = Area(lcd.x, lcd.y + HEADER_HEIGHT + 32, lcd.width, lcd.height - HEADER_HEIGHT - 33)
}

class EqLayout(grid: Grid) {
    val keys = grid.keyRow(grid.lastRow, 3)
    private val sliderHeight = ((grid.lastRow - grid.top) / 4).coerceIn(44, 70)
    private val slidersY = grid.lastRow - GAP - sliderHeight
    val sliders = List(10) { Area(grid.left + (it * 11.7f).roundToInt(), slidersY, 12, sliderHeight) }
    val presets = grid.keyRow(slidersY - GAP - KEY_HEIGHT, 4)
    val screen = grid.screenAbove(presets[0].y)
    val lcd = lcdOf(screen)
    val graph = Area(lcd.x, lcd.y + HEADER_HEIGHT, lcd.width, lcd.height - HEADER_HEIGHT - 1)
}

class AddLayout(grid: Grid) {
    val keys = grid.keyRow(grid.lastRow, 2)
    val paste = Area(grid.left, grid.lastRow - GAP - 1 - PLAY_KEY_HEIGHT, CONTENT_WIDTH, PLAY_KEY_HEIGHT)
    val screen = grid.screenAbove(paste.y)
    val lcd = lcdOf(screen)
    private val waitingHeight = 32
    val pictureSize = (lcd.height - HEADER_HEIGHT - waitingHeight - 44).coerceIn(24, 90)
    val picture = Area(lcd.x + (lcd.width - pictureSize) / 2, lcd.y + HEADER_HEIGHT + 4, pictureSize, pictureSize)
    val waiting = Area(lcd.x, lcd.bottom - waitingHeight, lcd.width, waitingHeight - 1)
}

// ---- The shell

fun PixelCanvas.drawCase(c: DeviceColors, grilleY: Int?) {
    rect(0, 0, width, height, c.body)
    for (y in 0 until height) {
        set(0, y, c.shine)
        if (y % 2 == 0) set(1, y, c.shine)
        for (k in 0..3) if (k > 1 || (k + y) % 2 == 0) set(width - 4 + k, y, c.edge)
    }
    for (x in 0 until width) for (k in 0..4) if (k > 2 || (x + k) % 2 == 0) set(x, height - 5 + k, c.edge)
    if (grilleY != null) {
        for (row in 0..1) for (i in 0 until 12) rect(width / 2 - 23 + i * 4, grilleY + row * 4, 2, 2, c.edge)
    }
}

/** @param label is printed on the frame. Without one, the frame is thinner. */
fun PixelCanvas.drawScreen(c: DeviceColors, at: Area, label: String?, lightOn: Boolean = true) {
    val lcd = lcdOf(at, label != null)
    box(at.x, at.y, at.width, at.height, c.lcdInk, 4)
    box(at.x + 1, at.y + 1, at.width - 2, at.height - 2, c.bezel, 4)
    rect(at.x + 5, at.y + 2, at.width - 10, 1, mix(c.bezel, WHITE, 0.28f))
    box(lcd.x - 1, lcd.y - 1, lcd.width + 2, lcd.height + 2, c.lcdInk)
    box(lcd.x, lcd.y, lcd.width, lcd.height, c.lcd)
    if (label != null) {
        val print = mix(c.bezel, WHITE, 0.62f)
        val y = at.bottom - 10
        text(label, at.x + 8, y, print, maxWidth = 60)
        text("STEREO", at.right - 16, y, print, align = Align.End)
        rect(at.right - 12, y, 5, 5, c.lcdInk)
        rect(at.right - 11, y + 1, 3, 3, if (lightOn) mix(c.main, WHITE, 0.35f) else c.bezel)
        if (lightOn) set(at.right - 11, y + 1, WHITE)
    }
}

fun PixelCanvas.drawHeader(c: DeviceColors, lcd: Area, title: String, right: String = "", back: Boolean = false) {
    rect(lcd.x + 1, lcd.y + 1, lcd.width - 2, HEADER_HEIGHT - 2, c.lcdInk)
    if (back) icon(Icon.Back, lcd.x + 4, lcd.y + 2, c.lcd)
    val rightWidth = PixelText.width(right, PixelFont.Small)
    text(title, lcd.x + if (back) 12 else 4, lcd.y + 4, c.lcd, maxWidth = lcd.width - rightWidth - if (back) 22 else 14)
    text(right, lcd.right - 4, lcd.y + 4, c.lcd, align = Align.End)
}

// ---- Keys

enum class KeyStyle { Main, Cream, Grey }

/** Fills the whole canvas with one key and returns how far its label moves when it is down. */
fun PixelCanvas.drawKey(c: DeviceColors, style: KeyStyle, down: Boolean): Int {
    val (face, side) = when (style) {
        KeyStyle.Main -> c.main to c.mainEdge
        KeyStyle.Cream -> c.cream to c.creamEdge
        KeyStyle.Grey -> c.key to c.keyEdge
    }
    val h = height - 4
    if (down) {
        box(0, 2, width, h + 2, c.lcdInk)
        box(1, 3, width - 2, h, face)
        rect(3, 3, width - 6, 2, side)
        return 2
    }
    box(0, 0, width, h + 4, c.lcdInk)
    box(1, 1, width - 2, h + 2, side)
    box(1, 1, width - 2, h - 1, face)
    rect(4, 1, width - 8, 1, mix(face, WHITE, 0.55f))
    rect(1, 4, 1, h - 7, mix(face, WHITE, 0.4f))
    for (x in 4 until width - 4) if (x % 2 == 1) set(x, h - 2, side)
    return 0
}

fun DeviceColors.labelOn(style: KeyStyle): Int = when (style) {
    KeyStyle.Main -> cream
    KeyStyle.Cream -> lcdInk
    KeyStyle.Grey -> ink
}

fun PixelCanvas.drawTextKey(c: DeviceColors, label: String, style: KeyStyle, down: Boolean, font: PixelFont = PixelFont.Small) {
    val moved = drawKey(c, style, down)
    text(label, width / 2, moved + (height - 4 - font.height) / 2, c.labelOn(style), font, Align.Center, width - 4)
}

fun PixelCanvas.drawIconKey(c: DeviceColors, icon: Icon, style: KeyStyle, down: Boolean) {
    val moved = drawKey(c, style, down)
    icon(icon, (width - icon.width) / 2, moved + (height - 4 - icon.height) / 2, c.labelOn(style))
}

// ---- Dial and sliders

/** The dial turns from 150 degrees left of the top to 150 degrees right of it. */
const val DIAL_SWEEP = 300f
private const val DIAL_MARKS = 21

fun PixelCanvas.drawDial(c: DeviceColors, fraction: Float) {
    val middle = DIAL_SIZE / 2
    fun point(fraction: Float, distance: Int): Pair<Int, Int> {
        val angle = Math.toRadians((-DIAL_SWEEP / 2 + fraction * DIAL_SWEEP).toDouble())
        return (middle + distance * sin(angle)).roundToInt() to (middle - distance * cos(angle)).roundToInt()
    }
    for (i in 0 until DIAL_MARKS) {
        val mark = i / (DIAL_MARKS - 1f)
        val (x, y) = point(mark, 22)
        if (mark <= fraction + 0.001f) {
            rect(x - 1, y - 1, 3, 3, c.lcdInk)
            rect(x - 1, y - 1, 2, 2, if (c.isDark) mix(c.main, WHITE, 0.35f) else c.main)
        } else {
            rect(x - 1, y - 1, 2, 2, c.tick)
        }
    }
    fun checker(x: Int, y: Int) = (x + y) and 1 == 0
    disc(middle + 1, middle + 2, 17) { x, y -> if (checker(x, y)) c.edge else null }
    disc(middle, middle, 17) { _, _ -> c.lcdInk }
    disc(middle, middle, 16) { x, y ->
        when {
            x + y < -13 -> WHITE
            x + y < 7 -> c.cream
            checker(x, y) || x + y > 17 -> c.creamEdge
            else -> c.cream
        }
    }
    disc(middle, middle, 12) { _, _ -> c.creamEdge }
    val face = mix(c.cream, c.creamEdge, 0.2f)
    disc(middle, middle, 11) { x, y -> if (x + y > -10 || checker(x, y)) face else c.creamEdge }
    val (x, y) = point(fraction, 7)
    box(x - 2, y - 2, 5, 5, c.lcdInk, 1)
    rect(x - 1, y - 1, 3, 3, c.main)
    set(x - 1, y - 1, mix(c.main, WHITE, 0.6f))
}

/** One of the three flat sliders. [position] is -1..1. */
fun PixelCanvas.drawTone(c: DeviceColors, label: String, position: Float, value: String, on: Boolean) {
    val y = 5
    text(label, 0, y, c.ink)
    rect(TONE_TRACK_X, y + 1, TONE_TRACK_WIDTH, 4, c.lcdInk)
    rect(TONE_TRACK_X + 1, y + 2, TONE_TRACK_WIDTH - 2, 2, c.bezel)
    for (x in TONE_TRACK_X + 2 until TONE_TRACK_X + TONE_TRACK_WIDTH step 5) rect(x, y + 7, 1, 2, c.tick)
    val x = TONE_TRACK_X + TONE_TRACK_WIDTH / 2 + (position * (TONE_TRACK_WIDTH / 2 - 3)).roundToInt()
    box(x - 4, y - 3, 9, 11, c.lcdInk)
    rect(x - 3, y - 2, 7, 8, c.cream)
    rect(x - 3, y - 2, 7, 1, WHITE)
    rect(x - 3, y + 5, 7, 2, c.creamEdge)
    rect(x, y - 1, 1, 6, if (on) c.main else c.tick)
    text(value, width, y, if (on) c.ink else c.tick, align = Align.End)
}

const val TONE_TRACK_X = 16
const val TONE_TRACK_WIDTH = 34

/** One of the ten upright sliders. [position] is -1..1. */
fun PixelCanvas.drawBand(c: DeviceColors, position: Float, label: String?, on: Boolean) {
    val track = height - 10
    val middle = track / 2
    rect(5, 0, 3, track, c.lcdInk)
    rect(2, middle, 2, 1, c.tick)
    rect(9, middle, 2, 1, c.tick)
    val y = middle - (position * (middle - 4)).roundToInt()
    box(3, y - 3, 7, 7, c.lcdInk, 1)
    rect(4, y - 2, 5, 4, c.cream)
    rect(4, y + 2, 5, 1, c.creamEdge)
    rect(4, y, 5, 1, if (on) c.main else c.tick)
    if (label != null) text(label, 6, height - 6, c.ink, align = Align.Center)
}

// ---- Things on the screen

fun PixelCanvas.drawPlayerText(
    c: DeviceColors, lcd: Area, track: String, eqOn: Boolean, title: String, skip: Int, artist: String, time: String,
) {
    text(track, lcd.x + 2, lcd.y + 3, c.lcdInk)
    val eqX = lcd.right - 2
    text(if (eqOn) "EQ" else "EQ OFF", eqX, lcd.y + 3, c.lcdInk, align = Align.End)
    if (eqOn) intArrayOf(2, 4, 3, 5).forEachIndexed { i, h -> rect(eqX - 17 + i * 2, lcd.y + 8 - h, 1, h, c.lcdInk) }
    text(title, lcd.x + 2, lcd.bottom - 21, c.lcdInk, PixelFont.Big, maxWidth = lcd.width - 4, skip = skip)
    val timeWidth = PixelText.width(time, PixelFont.Small)
    text(artist, lcd.x + 2, lcd.bottom - 9, c.lcdInk, maxWidth = lcd.width - timeWidth - 10)
    text(time, lcd.right - 2, lcd.bottom - 9, c.lcdInk, align = Align.End)
}

/**
 * A line in a list: picture or icon, two lines of text, and something on the right.
 * [selected] turns the colors around, for the song that is playing.
 */
fun PixelCanvas.drawRow(
    c: DeviceColors,
    title: String,
    subtitle: String,
    right: String = "",
    selected: Boolean = false,
    cover: Pixels? = null,
    icon: Icon? = null,
    number: String? = null,
    handle: Boolean = false,
    lifted: Boolean = false,
    barWidth: Int = 6,
) {
    val end = width - barWidth
    val front = if (selected) c.lcd else c.lcdInk
    if (selected) rect(1, 0, end - 2, height, c.lcdInk) else if (lifted) rect(1, 0, end - 2, height, c.lcdDim)
    when {
        cover != null -> image(cover, 4, 2, c.lcdInk)
        icon != null -> icon(icon, 7, 5, front)
        number != null -> text(number, 11, 6, front, align = Align.Center)
    }
    val reserved = if (handle) 10 else if (selected) 9 else 3
    text(title, 20, 2, front, PixelFont.Big, maxWidth = end - 20 - reserved)
    val rightWidth = if (right.isEmpty()) 0 else PixelText.width(right, PixelFont.Small) + 4
    val rightEnd = end - if (handle) 10 else 3
    text(subtitle, 20, 10, front, maxWidth = rightEnd - 20 - rightWidth)
    text(right, rightEnd, 10, front, align = Align.End)
    if (handle) icon(Icon.Drag, end - 8, 6, front) else if (selected) icon(Icon.Play, end - 7, 2, front)
}

/** One line with a value on the right, for the menu on the player. */
fun PixelCanvas.drawMenuRow(c: DeviceColors, label: String, value: String, down: Boolean) {
    if (down) rect(1, 0, width - 2, height, c.lcdInk)
    val front = if (down) c.lcd else c.lcdInk
    text(label, 6, (height - 7) / 2, front, PixelFont.Big, maxWidth = width - 40)
    text(value, width - 6, (height - 5) / 2, front, align = Align.End)
    for (x in 4 until width - 4 step 2) set(x, height - 1, c.lcdDim)
}

fun PixelCanvas.drawTile(c: DeviceColors, cover: Pixels?, title: String) {
    rect(1, 1, TILE_COVER + 2, TILE_COVER + 2, c.lcdInk)
    if (cover != null) image(cover, 2, 2) else rect(2, 2, TILE_COVER, TILE_COVER, c.lcdDim)
    text(title, 2, TILE_COVER + 6, c.lcdInk, maxWidth = TILE_WIDTH - 3)
}

/** The current song at the top of the queue. */
fun PixelCanvas.drawQueueTop(c: DeviceColors, lcd: Area, cover: Pixels?, title: String, artist: String, left: String) {
    val y = lcd.y + HEADER_HEIGHT + 3
    if (cover != null) image(cover, lcd.x + 4, y, c.lcdInk)
    text("NOW PLAYING", lcd.x + 31, y, c.lcdInk)
    text(title, lcd.x + 31, y + 7, c.lcdInk, PixelFont.Big, maxWidth = lcd.width - 34)
    text(left, lcd.right - 4, y + 17, c.lcdInk, align = Align.End)
    text(artist, lcd.x + 31, y + 17, c.lcdInk, maxWidth = lcd.width - 40 - PixelText.width(left, PixelFont.Small))
    dottedLine(c, lcd, y + 26)
}

fun PixelCanvas.dottedLine(c: DeviceColors, lcd: Area, y: Int) {
    for (x in lcd.x until lcd.right step 2) set(x, y, c.lcdInk)
}

/** [bars] are 0..1 and [curve] is in dB, with one value for each column of the canvas. */
fun PixelCanvas.drawGraph(c: DeviceColors, curve: FloatArray, bars: FloatArray, points: List<Pair<Int, Float>>) {
    val zero = height / 2
    val perDb = (zero - 5) / 12f
    fun y(db: Float) = (zero - db.coerceIn(-13f, 13f) * perDb).roundToInt()
    for (db in intArrayOf(12, 6, 0, -6, -12)) {
        for (x in 0 until width step if (db == 0) 1 else 2) set(x, y(db.toFloat()), c.lcdDim)
    }
    bars.forEachIndexed { i, level ->
        val h = (level.coerceIn(0f, 1f) * (height - 6)).roundToInt()
        for (j in 0 until h) if (j % 3 < 2) rect(1 + i * 4, height - 2 - j, 3, 1, c.lcdDim)
    }
    var last = y(curve[0])
    for (x in 0 until width) {
        val at = y(curve[x])
        rect(x, minOf(at, last), 1, maxOf(at, last) - minOf(at, last) + 2, c.lcdInk)
        last = at
    }
    for ((x, db) in points) {
        box(x - 3, y(db) - 2, 7, 7, c.lcdInk)
        box(x - 2, y(db) - 1, 5, 5, c.lcd)
    }
    text("+12", width - 2, y(12f) + 2, c.lcdInk, align = Align.End)
    text("-12", width - 2, y(-12f) - 6, c.lcdInk, align = Align.End)
}

/** The cover appears from the top while the rest is still static. */
fun PixelCanvas.drawArriving(c: DeviceColors, at: Area, cover: Pixels?, fraction: Float, noise: Int) {
    rect(at.x - 1, at.y - 1, at.width + 2, at.height + 2, c.lcdInk)
    val done = (fraction * at.height).toInt()
    var random = noise * 7_919 + 13
    for (y in 0 until at.height) for (x in 0 until at.width) {
        random = random * 1_103_515_245 + 12_345
        val color = when {
            y < done && cover != null -> cover[x, y]
            (random ushr 16) % 10 < 6 -> c.lcdInk
            else -> c.lcd
        }
        set(at.x + x, at.y + y, color)
    }
    if (done in 1 until at.height) {
        rect(at.x - 3, at.y + done, at.width + 6, 1, c.lcdInk)
        icon(Icon.Play, at.x - 8, at.y + done - 3, c.lcdInk)
    }
}

fun PixelCanvas.drawBlocks(c: DeviceColors, x: Int, y: Int, count: Int, size: Int, fraction: Float) {
    for (i in 0 until count) rect(x + i * (size + 1), y, size, minOf(size, 4), if (i < fraction * count) c.lcdInk else c.lcdDim)
}

fun PixelCanvas.drawMiniPlayer(c: DeviceColors, cover: Pixels?, title: String, skip: Int, fraction: Float) {
    drawScreen(c, Area(0, 0, width, height), null)
    if (cover != null) image(cover, 8, 7, c.lcdInk)
    text(title, 22, 7, c.lcdInk, maxWidth = width - 30, skip = skip)
    drawBlocks(c, 22, 13, 14, 4, fraction)
}

// ---- The notifications

/** The cover on the device's screen, as Android shows it in the notification and on the lock screen. */
fun notificationCover(colors: CoverColors, source: Pixels, size: Int = 64): Pixels =
    PixelCanvas(size, size).apply {
        image(colors.pixelate(source, size, size), 0, 0)
        for (y in 0 until size step 2) for (x in 0 until size) set(x, y, mix(pixels[x, y], BLACK, 0.10f))
    }.pixels

/** The download notification: a small screen with the song arriving on it. The [tall] one has a picture. */
fun PixelCanvas.drawDownload(
    c: DeviceColors, cover: Pixels?, title: String, status: String, fraction: Float?, tall: Boolean,
) {
    drawScreen(c, Area(0, 0, width, height), null)
    val lcd = lcdOf(Area(0, 0, width, height), false)
    val x = if (tall) lcd.x + lcd.height + 5 else lcd.x + 4
    val end = lcd.right - 4
    if (tall) drawArriving(c, Area(lcd.x + 5, lcd.y + 3, lcd.height - 6, lcd.height - 6), cover, fraction ?: 0f, 1)
    val statusWidth = PixelText.width(status, PixelFont.Small)
    if (tall) {
        text(title, x, lcd.y + 4, c.lcdInk, PixelFont.Big, maxWidth = end - x)
        text(status, x, lcd.y + 15, c.lcdInk, maxWidth = end - x)
        drawBlocks(c, x, lcd.bottom - 8, (end - x) / 6, 5, fraction ?: 0f)
    } else {
        text(title, x, lcd.y + 1, c.lcdInk, maxWidth = end - x - statusWidth - 5)
        text(status, end, lcd.y + 1, c.lcdInk, align = Align.End)
        drawBlocks(c, x, lcd.bottom - 5, (end - x) / 5, 4, fraction ?: 0f)
    }
    for (y in lcd.y until lcd.bottom step 2) for (px in lcd.x until lcd.right) set(px, y, mix(pixels[px, y], BLACK, 0.07f))
}
