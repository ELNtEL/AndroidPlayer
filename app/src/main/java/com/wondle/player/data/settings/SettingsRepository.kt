package com.wondle.player.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wondle.player.data.FolderRules
import com.wondle.player.data.SongSort
import com.wondle.player.data.SortField
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** DataStore is a small key-value file for settings, read as a Flow. */
val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("settings")

class SettingsRepository(private val store: DataStore<Preferences>) {
    private object Keys {
        val darkCase = booleanPreferencesKey("true_black") // Its name in older versions
        val sortField = stringPreferencesKey("sort_field")
        val sortDescending = booleanPreferencesKey("sort_descending")
        val includedFolders = stringSetPreferencesKey("included_folders")
        val excludedFolders = stringSetPreferencesKey("excluded_folders")
    }

    private val prefs = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val darkCase: Flow<Boolean> = prefs.map { it[Keys.darkCase] ?: false }.distinctUntilChanged()

    val songSort: Flow<SongSort> = prefs.map { p ->
        SongSort(
            field = SortField.entries.find { it.name == p[Keys.sortField] } ?: SortField.Title,
            descending = p[Keys.sortDescending] ?: false,
        )
    }.distinctUntilChanged()

    val folderRules: Flow<FolderRules> = prefs.map(::readRules).distinctUntilChanged()

    suspend fun setDarkCase(enabled: Boolean) {
        store.edit { it[Keys.darkCase] = enabled }
    }

    suspend fun setSongSort(sort: SongSort) {
        store.edit {
            it[Keys.sortField] = sort.field.name
            it[Keys.sortDescending] = sort.descending
        }
    }

    suspend fun setFolderIncluded(path: String, included: Boolean) {
        store.edit {
            val rules = readRules(it).withFolder(path, included)
            it[Keys.includedFolders] = rules.included
            it[Keys.excludedFolders] = rules.excluded
        }
    }

    private fun readRules(p: Preferences) = FolderRules(
        included = p[Keys.includedFolders].orEmpty(),
        excluded = p[Keys.excludedFolders].orEmpty(),
    )
}
