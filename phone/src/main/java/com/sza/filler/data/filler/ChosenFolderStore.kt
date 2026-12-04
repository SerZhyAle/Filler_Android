package com.sza.filler.data.filler

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// This product's own (FILLER-0097, owner decision of 2026-12-03): the folder picked on the main screen outlives the
// process. FastMediaSorter keeps the pick only in the saved instance state, so its Filler starts on app-owned
// Downloads again; FILLER-0097 proposes the same change to FastMediaSorter in a hand-off note.

/** The folder last picked on the main screen. Whether it can still be filled is the reader's question. */
interface ChosenFolderStore {
    suspend fun read(): String?

    suspend fun save(location: String)
}

/** One value in app-private preferences; a stale one is harmless, because every reader checks the folder first. */
class PreferencesChosenFolderStore(private val context: Context) : ChosenFolderStore {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }

    override suspend fun read(): String? = withContext(Dispatchers.IO) {
        preferences.getString(KEY_LOCATION, null)
    }

    override suspend fun save(location: String) = withContext(Dispatchers.IO) {
        preferences.edit().putString(KEY_LOCATION, location).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "filler_chosen_folder"
        const val KEY_LOCATION = "location"
    }
}
