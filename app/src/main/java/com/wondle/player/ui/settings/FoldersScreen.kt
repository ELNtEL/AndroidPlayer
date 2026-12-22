package com.wondle.player.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wondle.player.data.FolderNode
import com.wondle.player.data.FolderState
import com.wondle.player.data.ScanState
import com.wondle.player.ui.countOf
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.PaperScreen
import com.wondle.player.ui.pixel.PixelKey

@Composable
fun FoldersScreen(
    state: FoldersUiState,
    onToggle: (FolderNode) -> Unit,
    onDarkCaseChange: (Boolean) -> Unit,
    onRescan: () -> Unit,
    onBack: () -> Unit,
) {
    val scanning = state.scan == ScanState.Scanning
    PaperScreen(
        "SETTINGS", "Settings", 2,
        keys = { places ->
            PixelKey(places[0], "Back", onBack, text = "BACK")
            PixelKey(
                places[1], "Scan again", onRescan, KeyStyle.Cream, text = if (scanning) "SCANNING" else "SCAN AGAIN",
                enabled = !scanning,
            )
        },
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            item(key = "appearance") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(state.darkCase, role = Role.Switch, onValueChange = onDarkCaseChange)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Dark case", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Easier on the eyes at night",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(state.darkCase, onCheckedChange = null)
                }
            }
            item(key = "folders") {
                Column(Modifier.padding(horizontal = 14.dp)) {
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outline)
                    Text("Folders", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Choose which ones belong to your library. Your files are never changed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.folders, key = { it.path }) { node -> FolderRow(node) { onToggle(node) } }
        }
    }
}

@Composable
private fun FolderRow(node: FolderNode, onToggle: () -> Unit) {
    val toggleState = when (node.state) {
        FolderState.Included -> ToggleableState.On
        FolderState.Excluded -> ToggleableState.Off
        FolderState.Mixed -> ToggleableState.Indeterminate
    }
    Row(
        Modifier
            .fillMaxWidth()
            .triStateToggleable(toggleState, role = Role.Checkbox, onClick = onToggle)
            .padding(start = (14 + 14 * node.depth.coerceAtMost(6)).dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                node.name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (node.state == FolderState.Excluded) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                countOf(node.trackCount, "song"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TriStateCheckbox(toggleState, onClick = null)
    }
}
