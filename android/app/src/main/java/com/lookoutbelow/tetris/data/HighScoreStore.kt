package com.lookoutbelow.tetris.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class HighScoreStore(private val context: Context) {
    private val keyHigh = intPreferencesKey("high_score_single")

    val highScore: Flow<Int> =
        context.tetrisPrefs.data.map { prefs ->
            prefs[keyHigh] ?: 0
        }

    suspend fun updateIfHigher(score: Int) {
        context.tetrisPrefs.edit { prefs ->
            val cur = prefs[keyHigh] ?: 0
            if (score > cur) prefs[keyHigh] = score
        }
    }
}
