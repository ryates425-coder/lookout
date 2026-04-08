package com.lookoutbelow.tetris.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Persists all special-item regen deadlines and anti-grav effect end time (wall clock).
 */
class SpecialItemCooldownsStore(context: Context) {
    private val appContext = context.applicationContext

    private val kLight = longPreferencesKey("si_anti_grav_light_cd_until_wall_ms")
    private val kHeavy = longPreferencesKey("si_anti_grav_heavy_cd_until_wall_ms")
    private val kEffect = longPreferencesKey("si_anti_grav_effect_until_wall_ms")
    private val kUndo = longPreferencesKey("si_undo_last_lock_cd_until_wall_ms")
    private val kFlood = longPreferencesKey("si_flood_fill_cd_until_wall_ms")
    private val kRowSingle = longPreferencesKey("si_row_remove_single_cd_until_wall_ms")
    private val kRowBand = longPreferencesKey("si_row_remove_band_cd_until_wall_ms")
    private val kStrip1 = longPreferencesKey("si_bottom_strip_1_cd_until_wall_ms")
    private val kStrip4 = longPreferencesKey("si_bottom_strip_4_cd_until_wall_ms")
    private val kBoardClear = longPreferencesKey("board_clear_cooldown_until_wall_ms")

    val deadlines: Flow<SpecialItemCooldownDeadlines> =
        appContext.tetrisPrefs.data.map { p ->
            SpecialItemCooldownDeadlines(
                antiGravLightCooldownUntilWallMs = p[kLight] ?: 0L,
                antiGravHeavyCooldownUntilWallMs = p[kHeavy] ?: 0L,
                antiGravEffectUntilWallMs = p[kEffect] ?: 0L,
                undoLastLockCooldownUntilWallMs = p[kUndo] ?: 0L,
                floodFillCooldownUntilWallMs = p[kFlood] ?: 0L,
                rowRemovePickSingleCooldownUntilWallMs = p[kRowSingle] ?: 0L,
                rowRemovePickBandCooldownUntilWallMs = p[kRowBand] ?: 0L,
                bottomStrip1CooldownUntilWallMs = p[kStrip1] ?: 0L,
                bottomStrip4CooldownUntilWallMs = p[kStrip4] ?: 0L,
                boardClearCooldownUntilWallMs = p[kBoardClear] ?: 0L,
            )
        }

    suspend fun setAll(d: SpecialItemCooldownDeadlines) {
        appContext.tetrisPrefs.edit { e ->
            e[kLight] = d.antiGravLightCooldownUntilWallMs
            e[kHeavy] = d.antiGravHeavyCooldownUntilWallMs
            e[kEffect] = d.antiGravEffectUntilWallMs
            e[kUndo] = d.undoLastLockCooldownUntilWallMs
            e[kFlood] = d.floodFillCooldownUntilWallMs
            e[kRowSingle] = d.rowRemovePickSingleCooldownUntilWallMs
            e[kRowBand] = d.rowRemovePickBandCooldownUntilWallMs
            e[kStrip1] = d.bottomStrip1CooldownUntilWallMs
            e[kStrip4] = d.bottomStrip4CooldownUntilWallMs
            e[kBoardClear] = d.boardClearCooldownUntilWallMs
        }
    }
}
