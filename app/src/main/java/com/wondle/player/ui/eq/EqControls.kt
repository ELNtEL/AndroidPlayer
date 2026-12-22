package com.wondle.player.ui.eq

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wondle.player.eq.EqBand
import com.wondle.player.eq.FilterType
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
