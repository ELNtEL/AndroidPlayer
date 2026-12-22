package com.wondle.player.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wondle.player.playback.SleepSetting

@Composable
fun SleepTimerDialog(
    setting: SleepSetting,
    remainingMs: Long?,
    onMinutes: (Int) -> Unit,
    onEndOfSong: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    @Composable
    fun choice(text: String, action: () -> Unit) =
        TextButton({ action(); onDismiss() }, Modifier.fillMaxWidth()) { Text(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep timer") },
        text = {
            Column {
                when (setting) {
                    SleepSetting.Off -> Text("Fades out and pauses after:")
                    SleepSetting.EndOfSong -> Text("Pausing at the end of this song")
                    is SleepSetting.At -> Text("Pausing in about ${((remainingMs ?: 0) + 59_999) / 60_000} min")
                }
                for (minutes in listOf(10, 20, 30, 45, 60, 90)) choice("$minutes minutes") { onMinutes(minutes) }
                choice("End of this song", onEndOfSong)
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
        dismissButton = {
            if (setting != SleepSetting.Off) TextButton({ onCancelTimer(); onDismiss() }) { Text("Turn off") }
        },
    )
}
