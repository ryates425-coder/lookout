package com.lookoutbelow.tetris.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Stores the best level to offer as "Continue" (score/board always start fresh). Only increases. */
class SinglePlayerProgressStore(context: Context) {
    private val appContext = context.applicationContext
    private val keySavedLevel = intPreferencesKey("single_saved_start_level")

    val savedStartLevel: Flow<Int> =
        appContext.tetrisPrefs.data.map { prefs ->
            (prefs[keySavedLevel] ?: 0).coerceAtLeast(0)
        }

    /** Persists [level] only if it is strictly greater than the value already stored (missing counts as 0). */
    suspend fun updateContinueLevelIfHigher(level: Int) {
        val v = level.coerceAtLeast(1)
        appContext.tetrisPrefs.edit { prefs ->
            val cur = prefs[keySavedLevel] ?: 0
            if (v > cur) {
                prefs[keySavedLevel] = v
            }
        }
    }

    suspend fun clearSavedLevel() {
        appContext.tetrisPrefs.edit { it.remove(keySavedLevel) }
    }
}
