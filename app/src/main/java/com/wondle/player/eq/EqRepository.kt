package com.wondle.player.eq

import android.util.Log
import com.wondle.player.data.db.EqDao
import com.wondle.player.data.db.OutputEq
import com.wondle.player.data.db.SavedProfile
import com.wondle.player.playback.AudioOutput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject

/**
 * The current equalizer settings. Every change goes straight to the engine and is saved for the
 * output in use, so the speaker, wired headphones and each Bluetooth device keep their own.
 * Use from the main thread.
 */
class EqRepository(
    private val dao: EqDao,
    private val applyToEngine: (EqState) -> Unit,
    outputs: StateFlow<AudioOutput>,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    val userProfiles: Flow<List<EqProfile>> = dao.observeProfiles().map { saved ->
        saved.mapNotNull { row ->
            try {
                EqProfile(row.name, EqFiles.settingsFromJson(JSONObject(row.json)))
            } catch (e: JSONException) {
                Log.w("EqRepository", "Skipping unreadable profile", e)
                null
            }
        }
    }

    private var outputKey: String? = null
    private var pendingSave: Job? = null

    init {
        applyToEngine(_state.value)
        scope.launch {
            outputs.distinctUntilChangedBy { it.key }.collect { switchTo(it.key) }
        }
    }

    private suspend fun switchTo(key: String) {
        // Finish saving for the old output first, or a last-second change would be lost.
        val unsaved = pendingSave?.isActive == true
        pendingSave?.cancel()
        val previous = outputKey
        if (unsaved && previous != null) dao.saveForOutput(OutputEq(previous, EqFiles.stateToJson(_state.value)))
        outputKey = key
        val saved = dao.forOutput(key)?.let {
            try {
                EqFiles.stateFromJson(it.json)
            } catch (e: JSONException) {
                Log.w("EqRepository", "Unreadable settings for this output", e)
                null
            }
        }
        // A new output starts flat: a curve made for one pair of headphones doesn't suit another.
        _state.value = saved ?: EqState()
        applyToEngine(_state.value)
    }

    private fun change(newState: EqState) {
        if (newState == _state.value) return
        _state.value = newState
        applyToEngine(newState)
        pendingSave?.cancel()
        pendingSave = scope.launch {
            delay(400) // Dragging a band changes it many times a second.
            val key = outputKey ?: return@launch
            dao.saveForOutput(OutputEq(key, EqFiles.stateToJson(_state.value)))
        }
    }

    fun setEnabled(enabled: Boolean) = change(_state.value.copy(enabled = enabled))

    fun setLevelMatch(on: Boolean) = change(_state.value.copy(levelMatch = on))

    fun setLoud(on: Boolean) = change(_state.value.copy(loud = on))

    fun setTone(tone: Tone) = change(_state.value.copy(tone = tone.clamped()))

    fun edit(edit: (EqSettings) -> EqSettings) {
        val settings = edit(_state.value.settings).clamped()
        if (settings != _state.value.settings) change(_state.value.copy(settings = settings, profileName = null))
    }

    fun select(profile: EqProfile) =
        change(_state.value.copy(settings = profile.settings, profileName = profile.name))

    /** Saves the current settings. Built-in names are reserved, so those get a suffix. */
    suspend fun saveAs(name: String): String {
        val clean = name.trim().ifEmpty { "My profile" }
        val free = if (BUILT_IN_PROFILES.any { it.name.equals(clean, ignoreCase = true) }) "$clean (mine)" else clean
        dao.saveProfile(SavedProfile(free, EqFiles.settingsToJson(_state.value.settings).toString()))
        change(_state.value.copy(profileName = free))
        return free
    }

    suspend fun delete(name: String) {
        dao.deleteProfile(name)
        if (_state.value.profileName == name) change(_state.value.copy(profileName = null))
    }

    /** Adds imported profiles without overwriting any existing one, and selects the first. */
    suspend fun addImported(profiles: List<EqProfile>, existing: List<EqProfile>): EqProfile {
        val taken = (existing + BUILT_IN_PROFILES).mapTo(HashSet()) { it.name.lowercase() }
        val added = profiles.map { profile ->
            var name = profile.name
            var n = 2
            while (!taken.add(name.lowercase())) name = "${profile.name} (${n++})"
            dao.saveProfile(SavedProfile(name, EqFiles.settingsToJson(profile.settings).toString()))
            profile.copy(name = name)
        }
        select(added.first())
        return added.first()
    }
}
