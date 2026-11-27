package com.squishy.mynotesapp.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class NoteLayout { GRID, LIST }

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val layoutKey = stringPreferencesKey("note_layout")
    private val hideActionedKey = booleanPreferencesKey("hide_actioned")

    val noteLayout: Flow<NoteLayout> = context.settingsDataStore.data.map { prefs ->
        prefs[layoutKey]?.let { runCatching { NoteLayout.valueOf(it) }.getOrNull() } ?: NoteLayout.GRID
    }

    suspend fun setNoteLayout(layout: NoteLayout) {
        context.settingsDataStore.edit { it[layoutKey] = layout.name }
    }

    /** Hide notes that have been ticked off. Off by default. */
    val hideActioned: Flow<Boolean> = context.settingsDataStore.data.map { it[hideActionedKey] ?: false }

    suspend fun setHideActioned(hide: Boolean) {
        context.settingsDataStore.edit { it[hideActionedKey] = hide }
    }
}
