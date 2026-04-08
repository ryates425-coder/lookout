package com.lookoutbelow.tetris.data

/**
 * Wall-clock deadlines ([System.currentTimeMillis]) for special-item button regen and anti-grav effect.
 * Values of `0` mean “ready / inactive”. Persisted so closing the app does not reset cooldowns.
 */
data class SpecialItemCooldownDeadlines(
    val antiGravLightCooldownUntilWallMs: Long = 0L,
    val antiGravHeavyCooldownUntilWallMs: Long = 0L,
    /** When anti-grav item buff ends (wall ms). */
    val antiGravEffectUntilWallMs: Long = 0L,
    val undoLastLockCooldownUntilWallMs: Long = 0L,
    val floodFillCooldownUntilWallMs: Long = 0L,
    val rowRemovePickSingleCooldownUntilWallMs: Long = 0L,
    val rowRemovePickBandCooldownUntilWallMs: Long = 0L,
    val bottomStrip1CooldownUntilWallMs: Long = 0L,
    val bottomStrip4CooldownUntilWallMs: Long = 0L,
    val boardClearCooldownUntilWallMs: Long = 0L,
)
