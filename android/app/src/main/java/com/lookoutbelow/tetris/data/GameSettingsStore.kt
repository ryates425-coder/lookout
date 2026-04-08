package com.lookoutbelow.tetris.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.lookoutbelow.tetris.game.GameConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class GameSettingsStore(context: Context) {
    private val appContext = context.applicationContext

    private val keyGhost = booleanPreferencesKey("ghost_piece_enabled")
    private val keySound = booleanPreferencesKey("sound_enabled")
    private val keyExplodingPercent = intPreferencesKey("exploding_piece_percent")
    private val keyZeroSpecialItemRegen = booleanPreferencesKey("zero_special_item_regen")
    private val keyPreferredStartLevel = intPreferencesKey("preferred_start_level")
    private val keyGravityRampUsesGoalProgress = booleanPreferencesKey("gravity_ramp_uses_goal_progress")
    private val keyGravityRampAggression = intPreferencesKey("gravity_ramp_aggression")

    val showGhostPiece: Flow<Boolean> =
        appContext.tetrisPrefs.data.map { prefs ->
            prefs[keyGhost] ?: false
        }

    val soundEnabled: Flow<Boolean> =
        appContext.tetrisPrefs.data.map { prefs ->
            prefs[keySound] ?: true
        }

    /** 0–100 inclusive. */
    val explodingPiecePercent: Flow<Int> =
        appContext.tetrisPrefs.data.map { prefs ->
            (prefs[keyExplodingPercent] ?: GameConfig.DEFAULT_EXPLODING_PIECE_PERCENT).coerceIn(0, 100)
        }

    /**
     * When true, anti-gravity and undo buttons have no post-use cooldown (only active effect / undo VFX time applies).
     */
    val zeroSpecialItemRegen: Flow<Boolean> =
        appContext.tetrisPrefs.data.map { prefs -> prefs[keyZeroSpecialItemRegen] ?: false }

    /** 1…[GameConfig.SETTINGS_START_LEVEL_MAX]; used when starting a new single-player run. */
    val preferredStartLevel: Flow<Int> =
        appContext.tetrisPrefs.data.map { prefs ->
            (prefs[keyPreferredStartLevel] ?: 1).coerceIn(1, GameConfig.SETTINGS_START_LEVEL_MAX)
        }

    /**
     * When true, in-level ramp progress comes from line + score vs this level’s goals; when false, from active
     * stacking time (progress unit duration scales down each 10 displayed levels).
     */
    val gravityRampUsesGoalProgress: Flow<Boolean> =
        appContext.tetrisPrefs.data.map { prefs -> prefs[keyGravityRampUsesGoalProgress] ?: false }

    /**
     * 0…100. Scales in-level ramp strength and curve (with default ~1× at 50); higher = same progress speeds
     * up drops more. Separate from per-level / per-decade rules in [com.lookoutbelow.tetris.game.GameConfig].
     */
    val gravityRampAggression: Flow<Int> =
        appContext.tetrisPrefs.data.map { prefs ->
            (prefs[keyGravityRampAggression] ?: GameConfig.DEFAULT_GRAVITY_RAMP_AGGRESSION).coerceIn(0, 100)
        }

    suspend fun setShowGhostPiece(value: Boolean) {
        appContext.tetrisPrefs.edit { it[keyGhost] = value }
    }

    suspend fun setSoundEnabled(value: Boolean) {
        appContext.tetrisPrefs.edit { it[keySound] = value }
    }

    suspend fun setExplodingPiecePercent(value: Int) {
        val v = value.coerceIn(0, 100)
        appContext.tetrisPrefs.edit { it[keyExplodingPercent] = v }
    }

    suspend fun setZeroSpecialItemRegen(value: Boolean) {
        appContext.tetrisPrefs.edit { it[keyZeroSpecialItemRegen] = value }
    }

    suspend fun setPreferredStartLevel(value: Int) {
        val v = value.coerceIn(1, GameConfig.SETTINGS_START_LEVEL_MAX)
        appContext.tetrisPrefs.edit { it[keyPreferredStartLevel] = v }
    }

    suspend fun setGravityRampUsesGoalProgress(value: Boolean) {
        appContext.tetrisPrefs.edit { it[keyGravityRampUsesGoalProgress] = value }
    }

    suspend fun setGravityRampAggression(value: Int) {
        val v = value.coerceIn(0, 100)
        appContext.tetrisPrefs.edit { it[keyGravityRampAggression] = v }
    }
}
