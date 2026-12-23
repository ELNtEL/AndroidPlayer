package com.wondle.player

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.wondle.player.eq.BUILT_IN_PROFILES
import com.wondle.player.eq.EqBand
import com.wondle.player.eq.EqProfile
import com.wondle.player.eq.EqSettings
import com.wondle.player.eq.EqState
import com.wondle.player.eq.FilterType
import com.wondle.player.ui.eq.EqActions
import com.wondle.player.ui.eq.ExpertEqScreen
import com.wondle.player.ui.eq.GraphicEqScreen
import com.wondle.player.ui.eq.SPECTRUM_COLUMNS
import com.wondle.player.ui.eq.fractionToFrequency
import com.wondle.player.ui.eq.frequencyToFraction
import com.wondle.player.ui.pixel.DeviceColors
import com.wondle.player.ui.pixel.DeviceHost
import com.wondle.player.ui.theme.PlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class EqScreenTest {
    @get:Rule val rule = createComposeRule()
    private var state by mutableStateOf(EqState())

    @Before fun load() = DesktopEq.load()

    private val headphones = EqSettings(
        listOf(
            EqBand(FilterType.LowShelf, 105.0, 5.5, 0.7),
            EqBand(FilterType.Peak, 200.0, -3.0, 0.9),
            EqBand(FilterType.Peak, 1_500.0, 4.0, 2.0),
            EqBand(FilterType.HighShelf, 9_000.0, -4.0, 0.7),
        ),
    )

    private fun show(name: String, expert: Boolean) {
        val spectrum = mutableStateOf(FloatArray(SPECTRUM_COLUMNS) { -30f - it * 0.35f + 8 * sin(it * 0.6f) })
        val colors = DeviceColors.default()
        val actions = EqActions(
            setEnabled = { state = state.copy(enabled = it) },
            setLoud = { state = state.copy(loud = it) },
            edit = { state = state.copy(settings = it(state.settings).clamped(), profileName = null) },
            select = { state = state.copy(settings = it.settings, profileName = it.name) },
        )
        rule.setContent {
            PlayerTheme(colors) {
                DeviceHost(colors) {
                    if (expert) {
                        ExpertEqScreen(state, 48_000, "48 kHz", spectrum, actions) {}
                    } else {
                        GraphicEqScreen(
                            state, listOf(EqProfile("HD 600", headphones)), 48_000, "Galaxy Buds", "48 kHz", spectrum, actions,
                        ) {}
                    }
                }
            }
        }
        capture(name)
    }

    private fun capture(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val graph get() = rule.onNodeWithContentDescription("Equalizer curve", substring = true)

    @Test fun `graph frequencies are logarithmic`() {
        assertEquals(0f, frequencyToFraction(20.0), 1e-6f)
        assertEquals(1f, frequencyToFraction(20_000.0), 1e-6f)
        assertEquals(632.456, fractionToFrequency(0.5f), 0.01)
    }

    @Test fun `sliders, presets and bypass`() {
        state = EqState(BUILT_IN_PROFILES[4].settings, profileName = "Loudness")
        show("eq", expert = false)
        rule.onNodeWithContentDescription("Bass").performClick()
        assertEquals("Bass", state.profileName)
        rule.onNodeWithContentDescription("1k band").performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, -height / 20f)) }
            up()
        }
        assertTrue("${state.settings.bands[5]}", state.settings.bands[5].gainDb in 5.0..9.0)
        assertTrue(state.settings.isGraphic)
        rule.onNodeWithContentDescription("Equalizer").performClick()
        assertFalse(state.enabled)
        rule.onNodeWithContentDescription("Louder").performClick()
        assertTrue(state.loud)
        capture("eq_loud")
    }

    @Test fun `sliders ask before replacing a custom curve`() {
        state = EqState(headphones, profileName = "HD 600")
        show("eq_custom_curve", expert = false)
        rule.onNodeWithContentDescription("1k band").performTouchInput {
            down(center)
            moveBy(Offset(0f, -height / 4f))
            up()
        }
        assertEquals(headphones, state.settings)
        rule.onNodeWithText("Use sliders").performClick()
        assertTrue(state.settings.isGraphic)
    }

    @Test fun `dragging and pinching on the graph`() {
        state = EqState(headphones, profileName = "HD 600")
        show("eq_expert", expert = true)
        graph.performTouchInput {
            // Take band 3 from 1.5 kHz, +4 dB to 3 kHz, -2 dB.
            down(Offset(frequencyToFraction(1_500.0) * width, height * (0.5f - 4f / 30)))
            repeat(10) { moveBy(Offset((frequencyToFraction(3_000.0) - frequencyToFraction(1_500.0)) * width / 10, height * 6f / 30 / 10)) }
            up()
        }
        val band = state.settings.bands[2]
        assertEquals(3_000.0, band.frequency, 30.0)
        assertEquals(-2.0, band.gainDb, 0.15)
        assertEquals(2.0, band.q, 0.0)
        assertEquals(headphones.bands[0], state.settings.bands[0])

        graph.performTouchInput {
            // Away from every point, so this changes the selected band.
            down(0, Offset(width * 0.42f, height * 0.9f))
            down(1, Offset(width * 0.52f, height * 0.9f))
            moveTo(0, Offset(width * 0.37f, height * 0.9f))
            moveTo(1, Offset(width * 0.57f, height * 0.9f))
            up(0)
            up(1)
        }
        assertEquals(1.0, state.settings.bands[2].q, 0.1)
        assertEquals(band.frequency, state.settings.bands[2].frequency, 0.0)
    }

    @Test fun `typing exact values, adding and deleting bands`() {
        state = EqState(headphones)
        show("eq_typing", expert = true)
        fun field(label: String) = rule.onNode(hasSetTextAction() and hasText(label))
        field("Freq (Hz)").performScrollTo().performTextReplacement("123,4")
        field("Freq (Hz)").performImeAction()
        assertEquals(123.4, state.settings.bands[0].frequency, 0.0)
        field("Gain (dB)").performTextReplacement("-99")
        field("Gain (dB)").performImeAction()
        assertEquals(-12.0, state.settings.bands[0].gainDb, 0.0)
        field("Q").performTextReplacement("abc")
        field("Q").performImeAction()
        assertEquals(0.7, state.settings.bands[0].q, 0.0)
        field("Q").assertTextContains("0.7")

        rule.onNodeWithText("Add band").performScrollTo().performClick()
        assertEquals(5, state.settings.bands.size)
        rule.onNodeWithText("Band 5").performScrollTo().assertIsDisplayed()
        repeat(5) { rule.onNodeWithText("Delete").performScrollTo().performClick() }
        assertEquals(0, state.settings.bands.size)
        rule.onNodeWithText("No bands", substring = true).assertIsDisplayed()
        capture("eq_empty")
    }
}
