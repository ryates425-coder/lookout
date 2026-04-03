package com.lookoutbelow.tetris.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "tetris_prefs")

class HighScoreStore(private val context: Context) {
    private val keyHigh = intPreferencesKey("high_score_single")

    val highScore: Flow<Int> =
        context.dataStore.data.map { prefs ->
            prefs[keyHigh] ?: 0
        }

    suspend fun updateIfHigher(score: Int) {
        context.dataStore.edit { prefs ->
            val cur = prefs[keyHigh] ?: 0
            if (score > cur) prefs[keyHigh] = score
        }
    }
}
