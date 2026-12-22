package com.wondle.player.ui.eq

import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wondle.player.PlayerApp
import com.wondle.player.eq.EqFiles
import com.wondle.player.eq.EqProfile
import com.wondle.player.eq.EqRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val MAX_IMPORT_BYTES = 1_000_000

class EqViewModel(private val app: PlayerApp) : ViewModel() {
    val eq: EqRepository = app.eq
    val profiles: StateFlow<List<EqProfile>> =
        app.eq.userProfiles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveAs(name: String) {
        viewModelScope.launch { app.showMessage("Saved “${eq.saveAs(name)}”") }
    }

    fun delete(name: String) {
        viewModelScope.launch {
            eq.delete(name)
            app.showMessage("Deleted “$name”")
        }
    }

    // The Uris come from Android's file picker, which grants access to just the chosen file.
    fun import(uri: Uri) {
        viewModelScope.launch {
            try {
                val imported = withContext(Dispatchers.IO) { EqFiles.import(readText(uri), nameOf(uri)) }
                val first = eq.addImported(imported.profiles, profiles.value)
                val what = if (imported.profiles.size == 1) "Imported “${first.name}”" else "Imported ${imported.profiles.size} profiles"
                app.showMessage((listOf(what) + imported.warnings).joinToString("; "))
            } catch (e: IllegalArgumentException) {
                app.showMessage(e.message ?: "This file couldn't be read")
            } catch (_: IOException) {
                app.showMessage("This file couldn't be read")
            } catch (_: SecurityException) {
                app.showMessage("Android didn't allow access to this file")
            }
        }
    }

    fun export(uri: Uri, exported: List<EqProfile>) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val stream = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No stream")
                    stream.use { it.write(EqFiles.export(exported).toByteArray()) }
                }
                app.showMessage("Exported ${exported.size} ${if (exported.size == 1) "profile" else "profiles"}")
            } catch (_: IOException) {
                app.showMessage("The file couldn't be written")
            } catch (_: SecurityException) {
                app.showMessage("Android didn't allow writing there")
            }
        }
    }

    private fun readText(uri: Uri): String {
        val stream = app.contentResolver.openInputStream(uri) ?: throw IOException("No stream")
        val bytes = stream.use { input ->
            val buffer = ByteArray(MAX_IMPORT_BYTES + 1)
            var size = 0
            while (size < buffer.size) {
                val n = input.read(buffer, size, buffer.size - size)
                if (n < 0) break
                size += n
            }
            buffer.copyOf(size)
        }
        require(bytes.size <= MAX_IMPORT_BYTES) { "This file is too large to be an equalizer profile" }
        return bytes.decodeToString()
    }

    private fun nameOf(uri: Uri): String =
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "Imported"
}
