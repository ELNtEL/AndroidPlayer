package com.wondle.player.ui.permission

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.PaperScreen
import com.wondle.player.ui.pixel.PixelKey

/** @param blocked Android will no longer show its dialog, so only system settings can grant access. */
@Composable
fun PermissionScreen(blocked: Boolean, onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    PaperScreen(
        "PLAYER", "Hello", 1,
        keys = { places ->
            PixelKey(
                places[0], if (blocked) "Open settings" else "Allow access", if (blocked) onOpenSettings else onRequest,
                KeyStyle.Main, text = if (blocked) "OPEN SETTINGS" else "ALLOW ACCESS",
            )
        },
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Let's find\nyour music", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                if (blocked) {
                    "Access is turned off. In settings, open Permissions and allow music and audio (called storage on older phones)."
                } else {
                    "PixMedia needs to read the audio files on this phone. It never changes them, and only goes online for songs you add from YouTube."
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
