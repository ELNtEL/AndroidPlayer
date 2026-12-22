package com.wondle.player.ui.download

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wondle.player.R
import com.wondle.player.data.download.Download
import com.wondle.player.data.download.youTubeVideoId

/** Paste a link, and follow the downloads. Closing it does not stop them. */
@Composable
fun DownloadDialog(
    downloads: List<Download>,
    onDownload: (videoId: String) -> Unit,
    onCancel: (videoId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var link by rememberSaveable { mutableStateOf("") }
    val videoId = youTubeVideoId(link)
    val wrong = link.isNotBlank() && videoId == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add from YouTube") },
        text = {
            Column {
                OutlinedTextField(
                    link, { link = it.take(2_000) }, Modifier.fillMaxWidth(),
                    label = { Text("Link") },
                    supportingText = {
                        Text(if (wrong) "That isn't a link to a video" else "Saved in Music/Player")
                    },
                    isError = wrong,
                    singleLine = true,
                )
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(downloads, key = { it.videoId }) { DownloadRow(it) { onCancel(it.videoId) } }
                }
            }
        },
        confirmButton = {
            TextButton(
                {
                    videoId?.let(onDownload)
                    link = ""
                },
                enabled = videoId != null,
            ) { Text("Download") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Close") } },
    )
}

@Composable
private fun DownloadRow(download: Download, onCancel: () -> Unit) {
    val percent = download.percent
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                download.title ?: "youtu.be/${download.videoId}",
                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    !download.started -> "Waiting"
                    percent == null -> "Getting ready. This can take a minute."
                    else -> "$percent%"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            if (download.started) {
                if (percent == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
                }
            }
        }
        IconButton(onCancel, Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_close), "Cancel download", Modifier.size(20.dp))
        }
    }
}
