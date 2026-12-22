package com.wondle.player.data

import android.content.Context
import android.database.ContentObserver
import android.provider.MediaStore
import android.util.Log
import com.wondle.player.data.db.Track
import com.wondle.player.data.db.TrackDao
import com.wondle.player.data.scan.AudioScanner
import com.wondle.player.data.scan.diffLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class ScanState { NotScanned, Scanning, Done, Failed }

class LibraryRepository(
    private val dao: TrackDao,
    private val scanner: AudioScanner,
    private val hasPermission: () -> Boolean,
    private val onMoved: suspend (oldPath: String, newPath: String) -> Unit = { _, _ -> },
) {
    val tracks: Flow<List<Track>> = dao.observeAll()

    private val _scanState = MutableStateFlow(ScanState.NotScanned)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    private val scanLock = Mutex()

    suspend fun rescan() = scanLock.withLock {
        // Without permission Android returns an empty list, not an error. Treating that as
        // "all files deleted" would wipe the library.
        if (!hasPermission()) return@withLock
        _scanState.value = ScanState.Scanning
        try {
            val scanned = scanner.scan()
            // Permission can be revoked while the scan runs, so check again before deleting rows.
            if (!hasPermission()) {
                _scanState.value = ScanState.NotScanned
                return@withLock
            }
            val existing = dao.getAll()
            val diff = diffLibrary(existing, scanned)
            // Playlists remember files by path, so follow files that were moved or renamed.
            val oldPaths = existing.associate { it.id to it.path }
            for (track in diff.upserts) {
                val old = oldPaths[track.id]
                if (old != null && old != track.path) onMoved(old, track.path)
            }
            if (!diff.isEmpty) dao.apply(diff.upserts, diff.removedIds)
            _scanState.value = ScanState.Done
        } catch (e: CancellationException) {
            _scanState.value = ScanState.NotScanned
            throw e
        } catch (e: Exception) {
            Log.w("LibraryRepository", "Scan failed", e)
            _scanState.value = ScanState.Failed
        }
    }
}

/** Emits when Android's media index changes, for example after files are copied or deleted. */
fun mediaStoreChanges(context: Context): Flow<Unit> = callbackFlow {
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            trySend(Unit)
        }
    }
    context.contentResolver.registerContentObserver(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer,
    )
    awaitClose { context.contentResolver.unregisterContentObserver(observer) }
}.conflate()
