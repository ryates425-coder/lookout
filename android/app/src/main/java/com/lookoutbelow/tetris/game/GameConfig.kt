package com.lookoutbelow.tetris.game

import kotlin.math.pow
import kotlin.math.roundToLong

object GameConfig {
    const val COLS = 10
    /** Includes hidden rows at top for spawning */
    const val ROWS = 22
    const val HIDDEN_ROWS = 2
    const val VISIBLE_ROWS = ROWS - HIDDEN_ROWS

    /** Upper bound for the settings “starting level” picker (progression itself is unbounded). */
    const val SETTINGS_START_LEVEL_MAX = 50

    const val LOCK_DELAY_MS = 500L

    /** Full-screen celebration + gameplay freeze duration after clearing level goals. */
    const val LEVEL_CELEBRATION_MS = 2500L

    /** Freeze + VFX before rows removed by an exploding piece line clear. */
    const val EXPLODING_LINE_CLEAR_ANIM_MS = 720L

    /** Freeze + VFX for standard (non-exploding) line clears. */
    const val NORMAL_LINE_CLEAR_ANIM_MS = 380L

    /** Same VFX duration as a normal line clear while incoming versus garbage flashes before it applies. */
    const val VERSUS_GARBAGE_LINE_ANIM_MS = NORMAL_LINE_CLEAR_ANIM_MS

    /** Duration of anti-gravity item effect (ms). */
    const val ANTI_GRAV_ITEM_DURATION_MS = 12_000L

    /** Button cooldown after using light anti-grav (33%): until the item can be used again. */
    const val ANTI_GRAV_LIGHT_COOLDOWN_MS = 60_000L

    /** Button cooldown after using heavy anti-grav (75%). */
    const val ANTI_GRAV_HEAVY_COOLDOWN_MS = 120_000L

    /** Cooldown before “undo last lock” can be used again (8 minutes). */
    const val UNDO_LAST_LOCK_COOLDOWN_MS = 480_000L

    /** Cooldown after using flood fill (30 minutes). */
    const val FLOOD_FILL_COOLDOWN_MS = 1_800_000L

    /** Board cell type id written into empty cells by flood fill (O piece color). */
    const val FLOOD_FILL_BLOCK_ID: Int = 2

    /** Cooldown after “remove bottom 1 row” (5 minutes). */
    const val BOTTOM_STRIP_1_COOLDOWN_MS = 300_000L

    /** Cooldown after “remove bottom 4 rows” (10 minutes). */
    const val BOTTOM_STRIP_4_COOLDOWN_MS = 600_000L

    /** Cooldown after “pick one row to remove” (10 minutes). */
    const val ROW_REMOVE_PICK_SINGLE_COOLDOWN_MS = 600_000L

    /** Cooldown after “pick row + up to three below” (20 minutes). */
    const val ROW_REMOVE_PICK_BAND_COOLDOWN_MS = 1_200_000L

    /** Regenerate time for the full board-clear tool (wall clock; persisted). */
    const val BOARD_CLEAR_REGEN_WALL_MS = 18L * 60L * 60L * 1000L

    /** Line-clear style VFX duration for the full board wipe (longer than normal clears). */
    const val BOARD_CLEAR_LINE_CLEAR_ANIM_MS = 1_100L

    /** Undo sequence: current piece flies off the top. */
    const val UNDO_SEQ_ACTIVE_EXIT_MS = 420L

    /** Then locked piece to undo flies off the top (still on board until this phase). */
    const val UNDO_SEQ_LOCKED_EXIT_MS = 480L

    /** Then that piece falls back into locked cells. */
    const val UNDO_SEQ_LOCKED_ENTER_MS = 540L

    /** Board-row count used with cell size so “off screen” exit reads clearly. */
    const val UNDO_SEQ_EXIT_ROW_UNITS = ROWS + 8

    /** Rows above final lock height for the re-lock fall-in animation. */
    const val UNDO_SEQ_ENTER_LIFT_ROWS = 14

    /** Gravity interval multiplier while light anti-grav is active (1 / (1 − 0.33)). */
    const val ANTI_GRAV_LIGHT_INTERVAL_MULT = 1f / (1f - 0.33f)

    /** Gravity interval multiplier while heavy anti-grav is active (1 / (1 − 0.75)). */
    const val ANTI_GRAV_HEAVY_INTERVAL_MULT = 1f / 0.25f

    /**
     * XOR mixed into the match seed for a second [PortableRandom] stream (exploding piece flags only).
     * The main bag randomizer is unchanged so piece order stays identical across platforms / LAN.
     */
    const val EXPLODING_RNG_SEED_XOR: Long = 1234567890123456789L

    /**
     * XOR mixed into the match seed for level 11–40 start garbage only (must not use [explodingRng]).
     */
    const val LEVEL_START_GARBAGE_RNG_XOR: Long = 0x6EEB_47F1_9A2B_C8D3L

    /**
     * Default exploding spawn chance (0–100) when no user preference is saved.
     * Formerly matched ~1/50 ≈ 2%.
     */
    const val DEFAULT_EXPLODING_PIECE_PERCENT = 2

    /** 1…10; goals repeat every 10 displayed levels (11 same as 1, 12 as 2, …). */
    private fun levelGoalTier(level: Int): Int {
        val l = level.coerceAtLeast(1)
        return ((l - 1) % 10) + 1
    }

    /** Each non–decade-open level is 10% faster than the previous (drop interval ÷ this). */
    private const val LEVEL_TO_LEVEL_SPEEDUP = 1.10

    /**
     * First level of each decade (11, 21, …): drop interval = level (L−10) start interval ÷ this
     * (matches “gravity of level 10 prior × 1.25” in speed terms).
     */
    private const val DECADE_OPEN_SPEEDUP = 1.25

    /** Base in-level ramp strength; multiplied by [IN_LEVEL_RAMP_STRENGTH_PER_DECADE] each 10 levels. */
    private const val IN_LEVEL_RAMP_STRENGTH_BASE = 0.40f

    /** In-level ramp strength multiplier per completed 10-level block (0 = levels 1–10, 1 = 11–20, …). */
    private const val IN_LEVEL_RAMP_STRENGTH_PER_DECADE = 1.15f

    /** Lines cleared since the last level-up required (with [levelScoreGoal]) to advance. */
    fun levelLineGoal(level: Int): Int {
        val tier = levelGoalTier(level)
        return (6 + tier * 2).coerceAtMost(50)
    }

    /** Score gained since the last level-up required (with [levelLineGoal]) to advance. */
    fun levelScoreGoal(level: Int): Int {
        val tier = levelGoalTier(level)
        return 700 + (tier - 1) * 1100
    }

    /** NES-style frames per cell at tier; converted to ms via × 16.67. */
    private fun gravityTierFrames(tier: Int): Int =
        when (tier.coerceIn(1, 10)) {
            1 -> 48
            2 -> 43
            3 -> 38
            4 -> 33
            5 -> 28
            6 -> 23
            7 -> 18
            8 -> 13
            9 -> 8
            else -> 6
        }

    /** Drop interval at the start of a tier (same 1…10 pattern every 10 displayed levels). */
    fun gravityTierMs(tier: Int): Long = (gravityTierFrames(tier) * 16.67).roundToLong()

    /**
     * Drop interval at the **start** of [level] (in-level progress 0): level 1 = tier 1;
     * then ÷[LEVEL_TO_LEVEL_SPEEDUP] each level; each decade open (11, 21, …) ÷[DECADE_OPEN_SPEEDUP]
     * from the anchor 10 levels below.
     */
    fun levelStartDropIntervalMs(level: Int): Double {
        val l = level.coerceAtLeast(1)
        val g1 = gravityTierMs(1).toDouble()
        val decadeIdx = (l - 1) / 10
        val offsetInDecade = (l - 1) % 10
        return g1 /
            DECADE_OPEN_SPEEDUP.pow(decadeIdx.toDouble()) /
            LEVEL_TO_LEVEL_SPEEDUP.pow(offsetInDecade.toDouble())
    }

    /** Same as [levelStartDropIntervalMs] rounded (legacy helper). */
    fun gravityMs(level: Int): Long = levelStartDropIntervalMs(level).roundToLong()

    private fun inLevelRampStrength(level: Int, aggression: Int): Float {
        val decade = ((level.coerceAtLeast(1) - 1) / 10)
        val base =
            IN_LEVEL_RAMP_STRENGTH_BASE * IN_LEVEL_RAMP_STRENGTH_PER_DECADE.pow(decade.toFloat())
        val agg = (50f + aggression.coerceIn(0, 100)) / 100f
        return base * agg
    }

    /** Base ramp window for levels 1–10; shorter on higher 10-level blocks (see [levelGravityRampDurationMs]). */
    const val LEVEL_GRAVITY_RAMP_DURATION_BASE_MS = 50_000L

    /** Floor so in-level ramp does not collapse to instant speed at very high level. */
    const val LEVEL_GRAVITY_RAMP_DURATION_MIN_MS = 14_000L

    /**
     * Each successive block of 10 displayed levels (1–10, 11–20, …) multiplies ramp duration by
     * this factor; values below 1 shorten the window (faster time-based ramp).
     */
    const val LEVEL_GRAVITY_RAMP_PER_BLOCK_SCALE = 0.80

    /** Default [gravityRampShapeGamma] / time-window tuning for [gravityRampAggression]. */
    const val DEFAULT_GRAVITY_RAMP_AGGRESSION = 50

    /**
     * Exponent applied to in-level ramp progress before the drop-interval curve. Lower = more aggressive.
     */
    fun gravityRampShapeGamma(aggression: Int): Float {
        val a = aggression.coerceIn(0, 100)
        return (0.98f - 0.0074f * a).coerceIn(0.42f, 0.98f)
    }

    /** Scales the time-based progress unit (see [levelGravityRampDurationMs]). */
    fun gravityRampDurationMultiplier(aggression: Int): Float {
        val t = aggression.coerceIn(0, 100) / 100f
        return 1.12f - t * 0.42f
    }

    /**
     * Time mode: ms of active stacking per 1.0 unit of ramp progress (shrinks with each 10-level block).
     * Progress has no cap; [gravityMsWithinLevel] also speeds up further with level/decade.
     */
    fun levelGravityRampDurationMs(level: Int, aggression: Int): Long {
        val block = ((level.coerceAtLeast(1) - 1) / 10)
        val baseDur =
            LEVEL_GRAVITY_RAMP_DURATION_BASE_MS *
                LEVEL_GRAVITY_RAMP_PER_BLOCK_SCALE.pow(block.toDouble())
        val mult = gravityRampDurationMultiplier(aggression)
        val dur = (baseDur * mult.toDouble()).toLong()
        return dur.coerceAtLeast(LEVEL_GRAVITY_RAMP_DURATION_MIN_MS)
    }

    /**
     * Drop interval = [levelStartDropInterval] / (1 + strength × progress^γ); strength grows each 10 levels.
     * [rampProgress] from time or goals (unbounded); floored at 1 ms.
     */
    fun gravityMsWithinLevel(level: Int, rampProgress: Float, aggression: Int): Long {
        val start = levelStartDropIntervalMs(level).coerceAtLeast(1.0)
        val rate = inLevelRampStrength(level, aggression).toDouble().coerceAtLeast(0.0)
        val gamma = gravityRampShapeGamma(aggression)
        val pRaw = if (rampProgress.isFinite()) maxOf(0f, rampProgress) else 0f
        val p = pRaw.toDouble().pow(gamma.toDouble())
        val mult = 1.0 + rate * p
        return (start / mult).roundToLong().coerceAtLeast(1L)
    }
}
