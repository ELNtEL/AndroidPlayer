package com.wondle.player

import com.wondle.player.eq.ENGINE_HEADER
import com.wondle.player.eq.EqState
import com.wondle.player.eq.MAX_BANDS
import com.wondle.player.eq.Tone
import com.wondle.player.ui.pixel.AddLayout
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.CoverColors
import com.wondle.player.ui.pixel.EqLayout
import com.wondle.player.ui.pixel.Grid
import com.wondle.player.ui.pixel.LibraryLayout
import com.wondle.player.ui.pixel.PixelFont
import com.wondle.player.ui.pixel.PixelText
import com.wondle.player.ui.pixel.Pixels
import com.wondle.player.ui.pixel.PlayerLayout
import com.wondle.player.ui.pixel.QueueLayout
import com.wondle.player.ui.pixel.patternCover
import com.wondle.player.ui.pixel.rgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The parts of the pixel interface that need no phone. */
class PixelTest {
    private fun plain(color: Int) = Pixels(48, 48, IntArray(48 * 48) { rgb(color) })

    @Test fun `text is cut, wrapped and simplified`() {
        assertEquals("OU EST L'ETE? -", PixelText.simplify("Où est l’été? –"))
        val cut = PixelText.fit("Everything Blooms in the Garden", PixelFont.Small, 60)
        assertTrue(cut, cut.endsWith("..") && PixelText.width(cut, PixelFont.Small) <= 60)
        assertEquals("Short", PixelText.fit("Short", PixelFont.Small, 60))
        val lines = PixelText.wrap("Copy songs to your phone, for example into the Music folder.", PixelFont.Small, 94)
        assertTrue("$lines", lines.size > 1 && lines.all { PixelText.width(it, PixelFont.Small) <= 94 })
        assertEquals("Copy songs to your phone, for example into the Music folder.", lines.joinToString(" "))
    }

    @Test fun `the device is never orange`() {
        assertEquals(0.0, CoverColors.of(plain(0xE8772E)).chroma, 0.0) // Only orange: a grey device
        val half = Pixels(48, 48, IntArray(48 * 48) { rgb(if (it % 48 < 34) 0xE8772E else 0x2B5F9E) })
        val colors = CoverColors.of(half)
        assertTrue("${colors.hue}", colors.chroma > 0 && colors.hue < 0) // Blue
        assertEquals(0.0, CoverColors.of(plain(0x808080)).chroma, 0.0)
        assertNotEquals(colors.device(false).body, colors.device(true).body)
    }

    @Test fun `made-up covers stay the same`() {
        assertTrue(patternCover("Blue").colors.contentEquals(patternCover("blue").colors))
        assertFalse(patternCover("Blue").colors.contentEquals(patternCover("Trips").colors))
        for (name in listOf("", "日本", "a".repeat(500))) assertEquals(96, patternCover(name).width)
    }

    @Test fun `everything fits on every phone`() {
        // Width, height, status bar and navigation bar in pixels.
        val phones = listOf(
            listOf(1080, 2400, 90, 60), listOf(720, 1280, 48, 96), listOf(1440, 3200, 140, 0),
            listOf(480, 854, 38, 72), listOf(2000, 1800, 60, 60), listOf(1080, 1920, 72, 144),
        )
        for ((width, height, top, bottom) in phones) {
            val grid = Grid.of(width, height, top, bottom)
            fun check(what: String, areas: List<Area>) {
                for (a in areas) {
                    assertTrue("$what $a on ${width}x$height", a.x >= 0 && a.right <= grid.columns && a.width > 0 && a.height > 0)
                    assertTrue("$what $a on ${width}x$height", a.y >= grid.top && a.bottom <= grid.bottom)
                }
                for (a in areas) for (b in areas) {
                    if (a === b) continue
                    val apart = a.right <= b.x || b.right <= a.x || a.bottom <= b.y || b.bottom <= a.y
                    assertTrue("$what: $a touches $b on ${width}x$height", apart)
                }
            }
            PlayerLayout(grid).run { check("player", tones + playKeys + bottomKeys + dial + screen) }
            PlayerLayout(grid, 41).run {
                check("player with something below it", tones + playKeys + bottomKeys + dial + screen)
                assertEquals(grid.bottom - grid.top > 250, end != null)
                assertTrue(end == null || end.y >= bottomKeys[0].bottom && text.height >= 27 && picture.height >= 20)
            }
            LibraryLayout(grid, true).run { check("library", strip + mini + miniKey + screen) }
            for (mini in listOf(true, false)) LibraryLayout(grid, mini).run {
                assertTrue(tallScreen.bottom > screen.bottom && tallScreen.bottom <= grid.bottom)
                // The end of the screen's frame hides the keys completely.
                assertEquals(strip[0].bottom, tallScreen.bottom)
            }
            PlayerLayout(grid).run { assertTrue("$text", text.height >= 27 && text.bottom < lcd.bottom && text.y > picture.bottom) }
            QueueLayout(grid).run { check("queue", keys + screen) }
            EqLayout(grid).run { check("equalizer", presets + keys + screen) }
            AddLayout(grid).run { check("add", keys + paste + screen) }
        }
    }

    @Test fun `tone sliders work on top of the curve`() {
        val flat = EqState().toNative()
        val toned = EqState(tone = Tone(low = 4.0, mid = 0.0, high = -2.5)).toNative()
        val first = ENGINE_HEADER + MAX_BANDS * 5
        assertTrue(flat.copyOf(first).contentEquals(toned.copyOf(first))) // The curve itself didn't change
        assertEquals(listOf(1.0, 0.0, 1.0), List(3) { toned[first + it * 5] })
        assertEquals(listOf(4.0, 0.0, -2.5), List(3) { toned[first + it * 5 + 3] })
        assertEquals(Tone(6.0, -6.0, 0.0), Tone(99.0, -99.0, Double.NaN).clamped())
    }
}
