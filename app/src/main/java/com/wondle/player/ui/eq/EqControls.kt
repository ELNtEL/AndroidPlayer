package com.wondle.player.ui.eq

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wondle.player.eq.EqBand
import com.wondle.player.eq.FilterType
import com.wondle.player.eq.GRAPHIC_FREQUENCIES
import java.util.Locale

fun formatNumber(value: Double, decimals: Int): String {
    val text = String.format(Locale.ROOT, "%.${decimals}f", value)
    return if ('.' in text) text.trimEnd('0').trimEnd('.').let { if (it == "-0") "0" else it } else text
}

fun formatFrequency(hz: Double): String =
    if (hz >= 1_000) "${formatNumber(hz / 1_000, 1)}k" else formatNumber(hz, 0)

/** Accepts a comma or a point, and applies the value on Done or when leaving the field. */
@Composable
fun NumberField(
    label: String,
    value: Double,
    decimals: Int,
    onChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var draft by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    fun commit() {
        draft?.trim()?.replace(',', '.')?.replace('−', '-')?.toDoubleOrNull()?.takeIf { it.isFinite() }?.let(onChange)
        draft = null
    }
    OutlinedTextField(
        value = draft ?: formatNumber(value, decimals),
        onValueChange = { draft = it.take(9) },
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        enabled = enabled,
        // Some number keypads have no minus key, so ask for the full one.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier = modifier.onFocusChanged { if (!it.isFocused && draft != null) commit() },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BandEditor(index: Int, band: EqBand, onChange: (EqBand) -> Unit, onDelete: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Band ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onDelete) { Text("Delete") }
            Switch(
                band.enabled, { onChange(band.copy(enabled = it)) },
                Modifier.semantics { contentDescription = "Band ${index + 1} on" },
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterType.entries.forEach { type ->
                FilterChip(band.type == type, { onChange(band.copy(type = type)) }, { Text(type.label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField("Freq (Hz)", band.frequency, 1, { onChange(band.copy(frequency = it)) }, Modifier.weight(1.15f))
            NumberField("Gain (dB)", band.gainDb, 1, { onChange(band.copy(gainDb = it)) }, Modifier.weight(1f), band.type.hasGain)
            NumberField("Q", band.q, 2, { onChange(band.copy(q = it)) }, Modifier.weight(0.85f))
        }
    }
}

/** The simple mode: ten sliders over the same engine. */
@Composable
fun GraphicSliders(bands: List<EqBand>, enabled: Boolean, onGainChange: (Int, Double) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        bands.forEachIndexed { i, band ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatNumber(band.gainDb, 1), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                VerticalSlider(band.gainDb, enabled, "${formatFrequency(GRAPHIC_FREQUENCIES[i])} hertz") { onGainChange(i, it) }
                Text(
                    formatFrequency(GRAPHIC_FREQUENCIES[i]),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun VerticalSlider(gainDb: Double, enabled: Boolean, label: String, onChange: (Double) -> Unit) {
    val gain by rememberUpdatedState(gainDb)
    val change by rememberUpdatedState(onChange)
    val colors = MaterialTheme.colorScheme
    val accent = if (enabled) colors.primary else colors.outline
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(210.dp)
            .semantics {
                contentDescription = label
                stateDescription = "${formatNumber(gainDb, 1)} decibels"
                progressBarRangeInfo = ProgressBarRangeInfo(gainDb.toFloat(), -12f..12f, 47)
                setProgress {
                    change(tidyGain(it.toDouble()))
                    true
                }
            }
            .pointerInput(Unit) {
                val margin = 14.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    // Relative, so touching the track doesn't make the sound jump.
                    val startGain = gain
                    verticalDrag(down.id) {
                        val delta = (down.position.y - it.position.y) / (size.height - 2 * margin) * 24
                        change(tidyGain((startGain + delta).coerceIn(-12.0, 12.0)))
                        it.consume()
                    }
                }
            },
    ) {
        val margin = 14.dp.toPx()
        val x = size.width / 2
        val middle = size.height / 2
        val y = middle - (gainDb / 12).toFloat() * (middle - margin)
        drawLine(colors.surfaceVariant, Offset(x, margin), Offset(x, size.height - margin), 4.dp.toPx(), StrokeCap.Round)
        drawLine(accent, Offset(x, middle), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
        val half = minOf(11.dp.toPx(), size.width * 0.42f)
        drawLine(accent, Offset(x - half, y), Offset(x + half, y), 6.dp.toPx(), StrokeCap.Round)
    }
}
