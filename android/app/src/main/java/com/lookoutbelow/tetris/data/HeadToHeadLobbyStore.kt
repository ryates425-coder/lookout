package com.lookoutbelow.tetris.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class HeadToHeadLobbyStore(context: Context) {
    private val appContext = context.applicationContext

    private val keyDisplayName = stringPreferencesKey("h2h_display_name")
    private val keyInstanceId = stringPreferencesKey("h2h_instance_id")

    val displayName: Flow<String> =
        appContext.tetrisPrefs.data.map { prefs ->
            prefs[keyDisplayName]?.trim().orEmpty()
        }

    suspend fun setDisplayName(value: String) {
        val v = value.trim().take(24)
        appContext.tetrisPrefs.edit { it[keyDisplayName] = v }
    }

    suspend fun ensureInstanceId(): String {
        val cur = appContext.tetrisPrefs.data.first()[keyInstanceId]?.trim().orEmpty()
        if (cur.isNotEmpty()) return cur
        val u = UUID.randomUUID().toString()
        appContext.tetrisPrefs.edit { it[keyInstanceId] = u }
        return u
    }
}
