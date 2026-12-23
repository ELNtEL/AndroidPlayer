package com.wondle.player.ui.eq

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import com.wondle.player.eq.BUILT_IN_PROFILES
import com.wondle.player.eq.EqEngine
import com.wondle.player.eq.EqProfile
import com.wondle.player.eq.EqState
import com.wondle.player.eq.GAIN_RANGE
import com.wondle.player.eq.GRAPHIC_FREQUENCIES
import com.wondle.player.eq.graphicBands
import com.wondle.player.ui.library.EntryMenu
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.DeviceScreen
import com.wondle.player.ui.pixel.EqLayout
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.PixelKey
import com.wondle.player.ui.pixel.at
import com.wondle.player.ui.pixel.drawBand
import com.wondle.player.ui.pixel.drawGraph
import com.wondle.player.ui.pixel.drawHeader
import com.wondle.player.ui.pixel.pixels
import kotlin.math.roundToInt

private val BAND_LABELS = listOf("31", null, "125", null, "500", null, "2K", null, null, "16K")
private val SLIDER_FREQUENCIES = FloatArray(10) { GRAPHIC_FREQUENCIES[it].toFloat() }

/** Ten sliders. The [onExpert] screen has every other setting. */
@Composable
fun GraphicEqScreen(
    state: EqState,
    userProfiles: List<EqProfile>,
    sampleRate: Int,
    output: String,
    rate: String,
    spectrum: State<FloatArray>,
    actions: EqActions,
    onExpert: () -> Unit,
) {
    val grid = LocalGrid.current
    val colors = LocalDevice.current
    val layout = remember(grid) { EqLayout(grid) }
    val settings = state.settings
    val exact = settings.isGraphic
    val gains = remember(settings, sampleRate) {
        if (exact) settings.bands.map { it.gainDb }
        else EqEngine.curve(settings, sampleRate, SLIDER_FREQUENCIES).map { tidyGain(it.toDouble().coerceIn(GAIN_RANGE)) }
    }
    val curve = remember(settings, sampleRate, layout) {
        val last = layout.graph.width - 1f
        EqEngine.curve(settings, sampleRate, FloatArray(layout.graph.width) { fractionToFrequency(it / last).toFloat() })
    }
    var saving by remember { mutableStateOf(false) }
    var converting by remember { mutableStateOf(false) }

    DeviceScreen(
        layout.screen, "EQUALIZER",
        lightOn = state.enabled,
        paint = { drawHeader(colors, layout.lcd, output, rate) },
    ) {
        Box(
            Modifier
                .at(grid.unit, layout.graph)
                .semantics { contentDescription = "Curve: ${state.profileName ?: "your own"}" }
                .pixels(grid.unit) {
                    // Read here, so new sound only draws this again and doesn't recompose the screen.
                    val levels = spectrum.value
                    val count = (width - 2) / 4
                    val bars = FloatArray(count) { i ->
                        val from = i * levels.size / count
                        val until = maxOf(from + 1, (i + 1) * levels.size / count)
                        (from until until).maxOf { (levels[it] + 84) / 84f }
                    }
                    val points = if (!exact) emptyList() else gains.mapIndexed { i, gain ->
                        (frequencyToFraction(GRAPHIC_FREQUENCIES[i]) * (width - 1)).roundToInt() to gain.toFloat()
                    }
                    drawGraph(colors, curve, bars, points)
                },
        )
        BUILT_IN_PROFILES.take(3).forEachIndexed { i, profile ->
            PixelKey(
                layout.presets[i], profile.name, { actions.select(profile) }, text = profile.name,
                lit = state.profileName == profile.name,
            )
        }
        var menu by remember { mutableStateOf(false) }
        val others = userProfiles + BUILT_IN_PROFILES.drop(3)
        PixelKey(layout.presets[3], "More profiles", { menu = true }, text = "MORE", lit = others.any { it.name == state.profileName })
        Box(Modifier.at(grid.unit, layout.presets[3])) {
            EntryMenu(
                menu, { menu = false },
                others.map { (if (it.name == state.profileName) "✓ " else "") + it.name to { actions.select(it) } } +
                    listOf(
                        "Save as…" to { saving = true },
                        "Import AutoEq or JSON…" to actions.import,
                        "Export this curve…" to {
                            actions.export(listOf(EqProfile(state.profileName ?: "Custom", settings)))
                        },
                    ) +
                    (if (userProfiles.isEmpty()) emptyList() else listOf("Export all my profiles…" to { actions.export(userProfiles) })) +
                    userProfiles.filter { it.name == state.profileName }.map { "Delete “${it.name}”" to { actions.delete(it.name) } },
            )
        }
        gains.forEachIndexed { i, gain ->
            BandSlider(
                layout.sliders[i], BAND_LABELS[i], "${formatFrequency(GRAPHIC_FREQUENCIES[i])} band", gain, state.enabled,
                onStart = {
                    if (!exact) converting = true
                    exact
                },
            ) { value -> actions.edit { it.withBand(i) { band -> band.copy(gainDb = value) } } }
        }
        PixelKey(layout.keys[0], "Back to the player", actions.back, text = "BACK")
        PixelKey(
            layout.keys[1], "Equalizer", { actions.setEnabled(!state.enabled) }, KeyStyle.Grey,
            text = if (state.enabled) "EQ ON" else "EQ OFF", lit = state.enabled, state = if (state.enabled) "On" else "Off",
        )
        PixelKey(
            layout.keys[2], "Louder", { actions.setLoud(!state.loud) }, KeyStyle.Grey,
            text = "LOUD", lit = state.loud, state = if (state.loud) "On" else "Off",
        )
        PixelKey(layout.keys[3], "Expert settings", onExpert, KeyStyle.Cream, text = "EXPERT")
    }

    if (saving) SaveDialog(state, userProfiles, { saving = false }, actions.saveAs)
    if (converting) {
        AlertDialog(
            onDismissRequest = { converting = false },
            title = { Text("Use the sliders?") },
            text = { Text("This curve was made with custom bands. The ten sliders can only come close to it.") },
            confirmButton = {
                TextButton({
                    converting = false
                    actions.edit { it.copy(bands = graphicBands(gains)) }
                }) { Text("Use sliders") }
            },
            dismissButton = { TextButton({ converting = false }) { Text("Keep it") } },
        )
    }
}

@Composable
private fun SaveDialog(state: EqState, userProfiles: List<EqProfile>, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val suggested = state.profileName?.takeIf { name -> userProfiles.any { it.name == name } }.orEmpty()
    NameDialog("Save profile", suggested, "Save", onDismiss) {
        onDismiss()
        onSave(it)
    }
}

/** @param onStart returns false if the slider must not move. */
@Composable
private fun BandSlider(
    at: Area,
    label: String?,
    description: String,
    gain: Double,
    on: Boolean,
    onStart: () -> Boolean,
    onChange: (Double) -> Unit,
) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val current by rememberUpdatedState(gain)
    val change by rememberUpdatedState(onChange)
    val start by rememberUpdatedState(onStart)
    val limit = GAIN_RANGE.endInclusive
    fun tidy(value: Double) = (value * 2).roundToInt() / 2.0 // Half a decibel at a time
    Box(
        Modifier
            .at(unit, at)
            .semantics {
                contentDescription = description
                stateDescription = "${formatNumber(gain, 1)} decibels"
                progressBarRangeInfo = ProgressBarRangeInfo(gain.toFloat(), -limit.toFloat()..limit.toFloat(), 47)
                setProgress {
                    if (start()) change(tidy(it.toDouble().coerceIn(GAIN_RANGE)))
                    true
                }
            }
            .pointerInput(at) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    if (!start()) return@awaitEachGesture
                    val from = current
                    val travel = (at.height - 10) / 2 - 4 // The same as in drawBand
                    drag(down.id) {
                        it.consume()
                        val moved = (down.position.y - it.position.y) / (travel * unit)
                        change(tidy((from + moved * limit).coerceIn(GAIN_RANGE)))
                    }
                }
            }
            .pixels(unit) { drawBand(colors, (gain / limit).toFloat(), label, on) },
    )
}
