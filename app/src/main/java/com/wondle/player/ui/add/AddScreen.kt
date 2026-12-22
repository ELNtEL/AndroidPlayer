package com.wondle.player.ui.add

import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.wondle.player.data.download.Download
import com.wondle.player.data.download.youTubeVideoId
import com.wondle.player.ui.library.EntryMenu
import com.wondle.player.ui.pixel.AddLayout
import com.wondle.player.ui.pixel.Align
import com.wondle.player.ui.pixel.CoverColors
import com.wondle.player.ui.pixel.DeviceScreen
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.PixelFont
import com.wondle.player.ui.pixel.PixelKey
import com.wondle.player.ui.pixel.PixelText
import com.wondle.player.ui.pixel.Pixels
import com.wondle.player.ui.pixel.at
import com.wondle.player.ui.pixel.dottedLine
import com.wondle.player.ui.pixel.drawArriving
import com.wondle.player.ui.pixel.drawBlocks
import com.wondle.player.ui.pixel.drawHeader
import com.wondle.player.ui.pixel.pixelHeight
import com.wondle.player.ui.pixel.pixels
import com.wondle.player.ui.pixel.toPixels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val WAITING_ROW = 15

/** The video's small picture from YouTube. Null without one: the screen just stays noisy. */
private suspend fun loadThumbnail(videoId: String): Pixels? = withContext(Dispatchers.IO) {
    try {
        val connection = URL("https://i.ytimg.com/vi/$videoId/mqdefault.jpg").openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            connection.inputStream.use(BitmapFactory::decodeStream)?.toPixels()
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        null
    }
}

private fun copiedText(context: Context): String {
    val clip = context.getSystemService(ClipboardManager::class.java).primaryClip ?: return ""
    return if (clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(context).toString().take(2_000)
}

/** Paste a link, and watch the song arrive. Leaving this screen does not stop the downloads. */
@Composable
fun AddScreen(
    downloads: List<Download>,
    onDownload: (videoId: String) -> Boolean,
    onCancel: (videoId: String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val grid = LocalGrid.current
    val colors = LocalDevice.current
    val layout = remember(grid) { AddLayout(grid) }
    val current = downloads.firstOrNull()
    var problem by remember { mutableStateOf<String?>(null) }

    val thumbnail by produceState<Pixels?>(null, current?.videoId, layout) {
        value = null
        val picture = current?.let { loadThumbnail(it.videoId) } ?: return@produceState
        value = withContext(Dispatchers.Default) {
            CoverColors.of(picture).pixelate(picture, layout.picture.width, layout.picture.height)
        }
    }
    // The static moves while something is happening.
    var noise by remember { mutableIntStateOf(0) }
    val busy = current != null
    LaunchedEffect(busy) {
        while (busy) {
            delay(160)
            noise++
        }
    }
    val percent = current?.percent ?: 0
    val title = when {
        problem != null -> problem!!
        current == null -> "No signal"
        else -> current.title ?: "Finding the song"
    }
    val status = when {
        problem != null -> "Copy one in YouTube, then paste"
        current == null -> "Copy a YouTube link, then paste"
        !current.started -> "Waiting"
        current.percent == null -> "This can take a minute"
        else -> "$percent%"
    }

    DeviceScreen(
        layout.screen, "YOUTUBE",
        lightOn = busy,
        paint = {
            val lcd = layout.lcd
            val middle = lcd.x + lcd.width / 2
            drawHeader(colors, lcd, "Add a song", if (downloads.size > 1) "${downloads.size} songs" else "")
            drawArriving(colors, layout.picture, thumbnail, percent / 100f, noise)
            val y = layout.picture.bottom
            text(title, middle, y + 5, colors.lcdInk, PixelFont.Big, Align.Center, lcd.width - 6)
            if (busy) drawBlocks(colors, lcd.x + 5, y + 17, 16, 5, percent / 100f)
            val lines = PixelText.wrap(status, PixelFont.Small, lcd.width - 10)
            lines.forEachIndexed { i, line ->
                text(line, middle, y + (if (busy) 25 else 17) + i * 8, colors.lcdInk, align = Align.Center)
            }
            if (downloads.size > 1) dottedLine(colors, lcd, layout.waiting.y - 1)
        },
    ) {
        Box(
            Modifier.at(grid.unit, layout.picture).semantics {
                contentDescription = "$title. $status"
                liveRegion = LiveRegionMode.Polite
            },
        )
        LazyColumn(Modifier.at(grid.unit, layout.waiting)) {
            items(downloads.drop(1), key = { it.videoId }) { WaitingRow(it) { onCancel(it.videoId) } }
        }
        PixelKey(
            layout.paste, "Paste a YouTube link",
            {
                val videoId = youTubeVideoId(copiedText(context))
                problem = when {
                    videoId == null -> "No link copied"
                    !onDownload(videoId) -> "Already on its way"
                    else -> null
                }
            },
            KeyStyle.Main, text = "PASTE LINK", font = PixelFont.Big,
        )
        PixelKey(layout.keys[0], "Back to the library", onBack, text = "BACK")
        PixelKey(
            layout.keys[1], "Cancel this download", { current?.let { onCancel(it.videoId) } }, KeyStyle.Cream,
            text = "CANCEL", enabled = busy,
        )
    }
    // A notice about the last paste makes room for the download again.
    LaunchedEffect(problem) {
        if (problem != null) {
            delay(4_000)
            problem = null
        }
    }
}

@Composable
private fun WaitingRow(download: Download, onCancel: () -> Unit) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val title = download.title ?: "youtu.be/${download.videoId}"
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier
            .pixelHeight(unit, WAITING_ROW)
            .semantics { contentDescription = "Waiting: $title" }
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Options", role = Role.Button) { open = true }
            .pixels(unit) {
                text(title, 4, 5, colors.lcdInk, maxWidth = width - 44)
                text("Waiting", width - 4, 5, colors.lcdInk, align = Align.End)
            },
    ) { EntryMenu(open, { open = false }, listOf("Don't download this" to onCancel)) }
}
