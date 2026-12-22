package com.wondle.player.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wondle.player.R
import com.wondle.player.data.FolderNode
import com.wondle.player.data.FolderState
import com.wondle.player.data.ScanState
import com.wondle.player.ui.countOf

@Composable
fun FoldersScreen(
    state: FoldersUiState,
    onToggle: (FolderNode) -> Unit,
    onTrueBlackChange: (Boolean) -> Unit,
    onRescan: () -> Unit,
    onBack: () -> Unit,
    miniPlayer: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = 12.dp,
            ),
        ) {
            item(key = "header") {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 16.dp)) {
                    Text("Settings", style = MaterialTheme.typography.displayMedium)
                    Text(
                        "Choose which folders belong to your library. Your files are never changed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.folders, key = { it.path }) { node -> FolderRow(node) { onToggle(node) } }
            item(key = "appearance") {
                Column {
                    HorizontalDivider(
                        Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(state.trueBlack, role = Role.Switch, onValueChange = onTrueBlackChange)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("True black", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Pure black background, for OLED screens",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(state.trueBlack, onCheckedChange = null)
                    }
                }
            }
        }
        miniPlayer()
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
                TextButton(onBack, Modifier.height(48.dp)) {
                    Icon(painterResource(R.drawable.ic_back), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Back")
                }
                Spacer(Modifier.weight(1f))
                val scanning = state.scan == ScanState.Scanning
                TextButton(onRescan, Modifier.height(48.dp), enabled = !scanning) {
                    Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (scanning) "Scanning…" else "Scan again")
                }
            }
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
            .padding(start = (20 + 18 * node.depth.coerceAtMost(6)).dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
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
