package com.lookoutbelow.tetris.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

internal val Context.tetrisPrefs by preferencesDataStore(name = "tetris_prefs")
