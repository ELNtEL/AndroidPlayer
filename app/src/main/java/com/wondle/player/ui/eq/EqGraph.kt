package com.wondle.player.ui.eq

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wondle.player.eq.EqBand
import com.wondle.player.eq.EqEngine
import com.wondle.player.eq.EqSettings
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

const val SPECTRUM_COLUMNS = 96
private const val RANGE_DB = 15f
private const val POINTS = 480
private val CURVE_FREQUENCIES = FloatArray(POINTS) { fractionToFrequency(it / (POINTS - 1f)).toFloat() }

/** 20 Hz to 20 kHz on a log scale, where each octave takes the same width. */
fun frequencyToFraction(frequency: Double): Float = (log10(frequency / 20) / 3).toFloat()
fun fractionToFrequency(fraction: Float): Double = 20 * 10.0.pow(fraction * 3.0)

/** Three significant digits, so dragging gives tidy values such as 1,230 Hz. */
fun tidyFrequency(frequency: Double): Double {
    val step = 10.0.pow(kotlin.math.floor(log10(frequency)) - 2)
    return (frequency / step).roundToInt() * step
}

/** Rounds to 0.1 dB and catches on 0. */
fun tidyGain(gain: Double): Double = if (abs(gain) < 0.2) 0.0 else (gain * 10).roundToInt() / 10.0

@Composable
fun EqGraph(
    settings: EqSettings,
    enabled: Boolean,
    sampleRate: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    onBandChange: (Int, EqBand) -> Unit,
    spectrum: State<FloatArray>,
    modifier: Modifier = Modifier,
) {
    val curve = remember(settings.bands, sampleRate) { EqEngine.curve(settings, sampleRate, CURVE_FREQUENCIES) }
    val selectedCurve = remember(settings.bands, sampleRate, selected) {
        settings.bands.getOrNull(selected)?.let { EqEngine.curve(EqSettings(listOf(it)), sampleRate, CURVE_FREQUENCIES) }
    }
    val current by rememberUpdatedState(settings)
    val currentSelected by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val changeBand by rememberUpdatedState(onBandChange)

    val colors = MaterialTheme.colorScheme
    val accent = if (enabled) colors.primary else colors.outline
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant, fontSize = 10.sp)
    val handleStyle = MaterialTheme.typography.labelMedium

    Canvas(
        modifier
            .semantics { contentDescription = "Equalizer curve. Bands can also be edited below." }
            .pointerInput(Unit) {
                fun handle(band: EqBand) = Offset(
                    frequencyToFraction(band.frequency) * size.width,
                    size.height * (0.5f - (if (band.type.hasGain) band.gainDb.toFloat() else 0f) / (2 * RANGE_DB)),
                )
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val grabbed = current.bands.indices
                        .minByOrNull { (handle(current.bands[it]) - down.position).getDistance() }
                        ?.takeIf { (handle(current.bands[it]) - down.position).getDistance() < 40.dp.toPx() }
                    if (grabbed != null) {
                        select(grabbed)
                        down.consume()
                    }
                    val start = grabbed?.let { current.bands[it] }
                    var moved = false
                    var pinchStart = 0f
                    var pinchQ = 1.0
                    while (true) {
                        val pressed = awaitPointerEvent().changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            // Fingers apart make the band wider, which means a lower Q.
                            val index = grabbed ?: currentSelected
                            val band = current.bands.getOrNull(index)
                            val distance = (pressed[0].position - pressed[1].position).getDistance().coerceAtLeast(1f)
                            if (pinchStart == 0f && band != null) {
                                pinchStart = distance
                                pinchQ = band.q
                            } else if (band != null) {
                                val q = (pinchQ * pinchStart / distance * 100).roundToInt() / 100.0
                                changeBand(index, band.copy(q = q))
                            }
                            pressed.forEach { it.consume() }
                        } else if (start != null && pinchStart == 0f) {
                            val delta = pressed[0].position - down.position
                            // A small dead zone, so tapping a point doesn't nudge it.
                            if (moved || delta.getDistance() > viewConfiguration.touchSlop / 2) {
                                moved = true
                                val x = (frequencyToFraction(start.frequency) + delta.x / size.width).coerceIn(0f, 1f)
                                val gain = start.gainDb - delta.y / size.height * 2 * RANGE_DB
                                changeBand(
                                    grabbed,
                                    start.copy(
                                        frequency = tidyFrequency(fractionToFrequency(x)),
                                        gainDb = if (start.type.hasGain) tidyGain(gain) else start.gainDb,
                                        q = current.bands.getOrNull(grabbed)?.q ?: start.q,
                                    ),
                                )
                            }
                            pressed[0].consume()
                        }
                    }
                }
            },
    ) {
        fun y(db: Float) = size.height * (0.5f - db / (2 * RANGE_DB))

        for (db in listOf(-12, -6, 0, 6, 12)) {
            drawLine(
                if (db == 0) colors.outline else colors.outlineVariant,
                Offset(0f, y(db.toFloat())), Offset(size.width, y(db.toFloat())), 1.dp.toPx(),
            )
            if (db != 0) {
                drawText(measurer, if (db > 0) "+$db" else "$db", Offset(4.dp.toPx(), y(db.toFloat()) + 1.dp.toPx()), axisStyle)
            }
        }
        for ((frequency, label) in listOf(50.0 to "50", 100.0 to "100", 200.0 to "200", 500.0 to "500", 1e3 to "1k", 2e3 to "2k", 5e3 to "5k", 1e4 to "10k")) {
            val x = frequencyToFraction(frequency) * size.width
            drawLine(colors.outlineVariant, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            drawText(measurer, label, Offset(x + 3.dp.toPx(), size.height - 15.dp.toPx()), axisStyle)
        }

        // Read here, while drawing, so new spectrum data redraws the graph without recomposing it.
        val columnWidth = size.width / SPECTRUM_COLUMNS
        spectrum.value.forEachIndexed { i, db ->
            val height = ((db + 84f) / 84f).coerceIn(0f, 1f) * size.height * 0.9f
            if (height > 0) {
                drawRoundRect(
                    colors.onSurfaceVariant.copy(alpha = 0.22f),
                    Offset(i * columnWidth + columnWidth * 0.15f, size.height - height),
                    Size(columnWidth * 0.7f, height),
                    CornerRadius(columnWidth * 0.3f),
                )
            }
        }

        clipRect {
            fun path(values: FloatArray) = Path().apply {
                values.forEachIndexed { i, db ->
                    val x = i / (POINTS - 1f) * size.width
                    val at = y(db.coerceIn(-60f, 60f))
                    if (i == 0) moveTo(x, at) else lineTo(x, at)
                }
            }
            fun Path.closedToZero() = apply {
                lineTo(size.width, y(0f))
                lineTo(0f, y(0f))
                close()
            }
            selectedCurve?.let { drawPath(path(it).closedToZero(), accent.copy(alpha = 0.16f)) }
            drawPath(path(curve), accent, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
        }

        settings.bands.forEachIndexed { i, band ->
            val center = Offset(frequencyToFraction(band.frequency) * size.width, y(if (band.type.hasGain) band.gainDb.toFloat() else 0f))
            val isSelected = i == selected
            val radius = (if (isSelected) 13.dp else 10.dp).toPx()
            val fill = when {
                !band.enabled -> colors.surfaceVariant
                isSelected -> accent
                else -> colors.surfaceContainerHigh
            }
            drawCircle(fill, radius, center)
            drawCircle(if (band.enabled) accent else colors.outline, radius, center, style = Stroke(1.5.dp.toPx()))
            val text = measurer.measure(
                "${i + 1}",
                handleStyle.copy(color = if (isSelected && band.enabled) colors.onPrimary else colors.onSurface),
            )
            drawText(text, topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f))
        }
    }
}
