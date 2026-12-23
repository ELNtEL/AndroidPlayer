package com.wondle.player.ui.eq

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.wondle.player.eq.EqBand
import com.wondle.player.eq.EqEngine
import com.wondle.player.eq.EqProfile
import com.wondle.player.eq.EqSettings
import com.wondle.player.eq.EqState
import com.wondle.player.eq.MAX_BANDS
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.PaperScreen
import com.wondle.player.ui.pixel.PixelKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class EqActions(
    val setEnabled: (Boolean) -> Unit = {},
    val setLevelMatch: (Boolean) -> Unit = {},
    val setLoud: (Boolean) -> Unit = {},
    val edit: ((EqSettings) -> EqSettings) -> Unit = {},
    val select: (EqProfile) -> Unit = {},
    val saveAs: (String) -> Unit = {},
    val delete: (String) -> Unit = {},
    val import: () -> Unit = {},
    val export: (List<EqProfile>) -> Unit = {},
    val back: () -> Unit = {},
)

private val QUIET = FloatArray(SPECTRUM_COLUMNS) { -120f }

/** Analyses the sound about 30 times a second, only while this screen is visible. */
@Composable
private fun rememberSpectrum(engine: EqEngine, isPlaying: Boolean): State<FloatArray> {
    val owner = LocalLifecycleOwner.current
    return produceState(QUIET, engine, isPlaying) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            engine.setSpectrumActive(isPlaying)
            try {
                while (isPlaying || value.any { it > -90f }) {
                    val shown = value
                    value = withContext(Dispatchers.Default) {
                        val fresh = FloatArray(SPECTRUM_COLUMNS) { -120f }
                        if (isPlaying) engine.spectrum(fresh)
                        // Rise at once, fall smoothly.
                        FloatArray(SPECTRUM_COLUMNS) { maxOf(fresh[it], shown[it] - 2.2f) }
                    }
                    delay(30)
                }
            } finally {
                engine.setSpectrumActive(false)
            }
        }
    }
}

@Composable
fun EqRoute(viewModel: EqViewModel, engine: EqEngine, outputLabel: String, isPlaying: Boolean, onBack: () -> Unit) {
    val state by viewModel.eq.state.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.import(uri)
    }
    var toExport by remember { mutableStateOf(emptyList<EqProfile>()) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && toExport.isNotEmpty()) viewModel.export(uri, toExport)
    }

    // Shows whether audio is really passing through the engine, and at which sample rate.
    val processing by produceState<Int?>(null, isPlaying) {
        var last = engine.framesProcessed
        while (true) {
            delay(1_000)
            val now = engine.framesProcessed
            value = if (now != last) engine.sampleRate else null
            last = now
        }
    }
    val rate = processing?.let { "${formatNumber(it / 1000.0, 1)} kHz" }.orEmpty()

    val actions = remember(viewModel) {
        EqActions(
            setEnabled = viewModel.eq::setEnabled,
            setLevelMatch = viewModel.eq::setLevelMatch,
            setLoud = viewModel.eq::setLoud,
            edit = viewModel.eq::edit,
            select = viewModel.eq::select,
            saveAs = viewModel::saveAs,
            delete = viewModel::delete,
            // Android often doesn't know what type a .txt or .json from elsewhere is, so allow all.
            import = { importer.launch(arrayOf("*/*")) },
            export = {
                toExport = it
                exporter.launch(if (it.size == 1) "${it.single().name}.json" else "PixMedia EQ profiles.json")
            },
            back = onBack,
        )
    }
    var expert by rememberSaveable { mutableStateOf(false) }
    BackHandler(expert) { expert = false }
    val spectrum = rememberSpectrum(engine, isPlaying)
    if (expert) {
        ExpertEqScreen(state, engine.sampleRate, rate, spectrum, actions) { expert = false }
    } else {
        GraphicEqScreen(state, profiles, engine.sampleRate, outputLabel, rate, spectrum, actions) { expert = true }
    }
}

/** Every setting of the equalizer: free bands, preamp and loudness. */
@Composable
fun ExpertEqScreen(
    state: EqState,
    sampleRate: Int,
    rate: String,
    spectrum: State<FloatArray>,
    actions: EqActions,
    onBack: () -> Unit,
) {
    val settings = state.settings
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val selectedBand = selected.coerceAtMost(settings.bands.size - 1)

    PaperScreen(
        "EQUALIZER", "Expert", 2, rate,
        keys = { places ->
            PixelKey(places[0], "Back to the sliders", onBack, text = "BACK")
            PixelKey(
                places[1], "Equalizer", { actions.setEnabled(!state.enabled) }, KeyStyle.Grey,
                text = if (state.enabled) "EQ ON" else "EQ OFF", lit = state.enabled,
                state = if (state.enabled) "On" else "Off",
            )
        },
    ) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
            EqGraph(
                settings = settings,
                enabled = state.enabled,
                sampleRate = sampleRate,
                selected = selectedBand,
                onSelect = { selected = it },
                onBandChange = { i, band -> actions.edit { it.withBand(i) { band } } },
                spectrum = spectrum,
                modifier = Modifier.fillMaxWidth().height(210.dp).padding(vertical = 8.dp),
            )
            Column(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ParametricMode(settings, selectedBand, { selected = it }, actions)
                PreampControls(state, sampleRate, actions)
                SwitchRow(
                    "Match loudness",
                    "Makes EQ on and off equally loud, for a fair comparison",
                    state.levelMatch,
                    actions.setLevelMatch,
                )
            }
        }
    }
}

@Composable
private fun ParametricMode(settings: EqSettings, selected: Int, onSelect: (Int) -> Unit, actions: EqActions) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        settings.bands.forEachIndexed { i, band ->
            FilterChip(i == selected, { onSelect(i) }, { Text("${i + 1}  ${band.type.short}") })
        }
        if (settings.bands.size < MAX_BANDS) {
            TextButton({
                actions.edit { it.copy(bands = it.bands + EqBand()) }
                onSelect(settings.bands.size)
            }) { Text("Add band") }
        }
    }
    val band = settings.bands.getOrNull(selected)
    if (band == null) {
        Text("No bands. Add one to start shaping the sound.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        BandEditor(
            selected,
            band,
            onChange = { changed -> actions.edit { it.withBand(selected) { changed } } },
            onDelete = { actions.edit { it.copy(bands = it.bands.filterIndexed { i, _ -> i != selected }) } },
        )
    }
}

@Composable
private fun PreampControls(state: EqState, sampleRate: Int, actions: EqActions) {
    val settings = state.settings
    val applied = remember(state, sampleRate) { EqEngine.appliedPreampDb(state, sampleRate) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(
            "Automatic preamp",
            if (settings.autoPreamp) {
                "Now ${formatNumber(applied, 1)} dB, so boosts can't " + if (state.loud) "make it too loud" else "clip"
            } else {
                "Off: the limiter catches any peaks"
            },
            settings.autoPreamp,
        ) { on -> actions.edit { it.copy(autoPreamp = on, preampDb = if (on) it.preampDb else tidyGain(applied)) } }
        if (!settings.autoPreamp) {
            NumberField(
                "Preamp (dB)", settings.preampDb, 1,
                { value -> actions.edit { it.copy(preampDb = value) } }, Modifier.width(150.dp),
            )
        }
    }
}

@Composable
fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(80) }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton({ onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
