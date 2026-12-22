package com.wondle.player.ui.eq

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.wondle.player.R
import com.wondle.player.eq.BUILT_IN_PROFILES
import com.wondle.player.eq.EqBand
import com.wondle.player.eq.EqEngine
import com.wondle.player.eq.EqProfile
import com.wondle.player.eq.EqSettings
import com.wondle.player.eq.EqState
import com.wondle.player.eq.GRAPHIC_FREQUENCIES
import com.wondle.player.eq.MAX_BANDS
import com.wondle.player.eq.graphicBands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class EqActions(
    val setEnabled: (Boolean) -> Unit = {},
    val setLevelMatch: (Boolean) -> Unit = {},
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
    val status = when {
        processing != null -> "$outputLabel  ·  ${formatNumber(processing!! / 1000.0, 1)} kHz"
        else -> outputLabel
    }

    val actions = remember(viewModel) {
        EqActions(
            setEnabled = viewModel.eq::setEnabled,
            setLevelMatch = viewModel.eq::setLevelMatch,
            edit = viewModel.eq::edit,
            select = viewModel.eq::select,
            saveAs = viewModel::saveAs,
            delete = viewModel::delete,
            // Android often doesn't know what type a .txt or .json from elsewhere is, so allow all.
            import = { importer.launch(arrayOf("*/*")) },
            export = {
                toExport = it
                exporter.launch(if (it.size == 1) "${it.single().name}.json" else "Player EQ profiles.json")
            },
            back = onBack,
        )
    }
    EqScreen(state, profiles, engine.sampleRate, status, rememberSpectrum(engine, isPlaying), actions)
}

@Composable
fun EqScreen(
    state: EqState,
    userProfiles: List<EqProfile>,
    sampleRate: Int,
    status: String,
    spectrum: State<FloatArray>,
    actions: EqActions,
) {
    val settings = state.settings
    var simple by rememberSaveable { mutableStateOf(settings.isGraphic) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val selectedBand = selected.coerceAtMost(settings.bands.size - 1)
    var saving by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.imePadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding()) {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp)) {
                    Text("Equalizer", style = MaterialTheme.typography.displayMedium)
                    Text(
                        status,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ProfileRow(state, userProfiles, actions, onSave = { saving = true })
                EqGraph(
                    settings = settings,
                    enabled = state.enabled,
                    sampleRate = sampleRate,
                    selected = if (simple) -1 else selectedBand,
                    onSelect = {
                        selected = it
                        simple = false
                    },
                    onBandChange = { i, band -> actions.edit { it.withBand(i) { band } } },
                    spectrum = spectrum,
                    modifier = Modifier.fillMaxWidth().height(270.dp).padding(vertical = 8.dp),
                )
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(simple, { simple = true }, { Text("Simple") })
                        FilterChip(!simple, { simple = false }, { Text("Parametric") })
                    }
                    if (simple) {
                        SimpleMode(settings, state.enabled, sampleRate, actions)
                    } else {
                        ParametricMode(settings, selectedBand, { selected = it }, actions)
                    }
                    PreampControls(settings, sampleRate, actions)
                    SwitchRow(
                        "Match loudness",
                        "Makes EQ on and off equally loud, for a fair comparison",
                        state.levelMatch,
                        actions.setLevelMatch,
                    )
                }
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(actions.back, Modifier.height(48.dp)) {
                        Icon(painterResource(R.drawable.ic_back), null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Back")
                    }
                    // The A/B switch: big, and under the thumb.
                    Button(
                        { actions.setEnabled(!state.enabled) },
                        Modifier.height(52.dp).width(200.dp),
                        colors = if (state.enabled) {
                            ButtonDefaults.buttonColors()
                        } else {
                            ButtonDefaults.buttonColors(
                                MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface,
                            )
                        },
                    ) { Text(if (state.enabled) "EQ is on" else "EQ is off") }
                }
            }
        }
    }
    if (saving) {
        val suggested = state.profileName?.takeIf { name -> userProfiles.any { it.name == name } }.orEmpty()
        NameDialog("Save profile", suggested, "Save", { saving = false }) {
            saving = false
            actions.saveAs(it)
        }
    }
}

@Composable
private fun ProfileRow(state: EqState, userProfiles: List<EqProfile>, actions: EqActions, onSave: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            (userProfiles + BUILT_IN_PROFILES).forEach { profile ->
                FilterChip(profile.name == state.profileName, { actions.select(profile) }, { Text(profile.name) })
            }
        }
        Box {
            IconButton({ menu = true }, Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_more), "Profile options", Modifier.size(22.dp))
            }
            DropdownMenu(menu, { menu = false }) {
                @Composable
                fun item(text: String, onClick: () -> Unit) =
                    DropdownMenuItem({ Text(text) }, { menu = false; onClick() })
                item("Save as…", onSave)
                item("Import AutoEq or JSON…", actions.import)
                item("Export this curve…") {
                    actions.export(listOf(EqProfile(state.profileName ?: "Custom", state.settings)))
                }
                if (userProfiles.isNotEmpty()) {
                    item("Export all my profiles…") { actions.export(userProfiles) }
                }
                userProfiles.find { it.name == state.profileName }?.let { own ->
                    item("Delete “${own.name}”") { actions.delete(own.name) }
                }
            }
        }
    }
}

@Composable
private fun SimpleMode(settings: EqSettings, enabled: Boolean, sampleRate: Int, actions: EqActions) {
    if (settings.isGraphic) {
        GraphicSliders(settings.bands, enabled) { i, gain ->
            actions.edit { it.withBand(i) { band -> band.copy(gainDb = gain) } }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "This curve uses custom bands, which the sliders can't show exactly.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button({
                val gains = EqEngine.curve(settings, sampleRate, FloatArray(10) { GRAPHIC_FREQUENCIES[it].toFloat() })
                actions.edit { it.copy(bands = graphicBands(gains.map { g -> tidyGain(g.toDouble()) })) }
            }) { Text("Convert to sliders") }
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
private fun PreampControls(settings: EqSettings, sampleRate: Int, actions: EqActions) {
    val applied = remember(settings, sampleRate) { EqEngine.appliedPreampDb(settings, sampleRate) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(
            "Automatic preamp",
            if (settings.autoPreamp) {
                "Now ${formatNumber(applied, 1)} dB, so boosts can't clip"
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
