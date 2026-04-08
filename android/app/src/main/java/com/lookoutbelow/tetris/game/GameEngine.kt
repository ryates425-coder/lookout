package com.lookoutbelow.tetris.game

import android.os.SystemClock
import com.lookoutbelow.tetris.data.SpecialItemCooldownDeadlines

enum class GameSoundEvent {
    MOVE,
    ROTATE,
    DROP,
    LOCK,
    LINE_CLEAR,
    TETRIS,
    GAME_OVER,
    LEVEL_UP,
    UNDO,
    FLOOD_FILL,
    /** Bottom-row strip tool (no scoring). */
    ROW_STRIP,
}

/** One special-item button: fixed slot (not consumed); [cooldownRemainingMs] is 0 when ready to tap. */
data class SpecialItemSlotState(
    val kind: SpecialItemKind,
    val cooldownRemainingMs: Long,
)

/** Cells drawn during “undo last lock” reverse-rise animation (board data already cleared). */
data class UndoLastLockAnimCell(
    val row: Int,
    val col: Int,
    val typeId: Int,
    val exploding: Boolean,
)

/** Read-only snapshot for rendering */
data class GameViewState(
    val board: IntArray,
    /** Same length as [board]; locked cells placed from an exploding piece stay marked until cleared. */
    val boardExploding: BooleanArray,
    val currentType: TetrominoType?,
    /** True for the active piece if it will place exploding minos when locked. */
    val currentPieceExploding: Boolean,
    val currentRotation: Int,
    val currentRow: Int,
    val currentCol: Int,
    /** Next three pieces that will spawn, in order (first enters play after the current piece locks). */
    val upcomingThree: List<TetrominoType>,
    /** Exploding flag for each entry in [upcomingThree] (same order). */
    val upcomingThreeExploding: List<Boolean>,
    val score: Int,
    val lines: Int,
    val level: Int,
    /** Lines cleared this level toward [levelGoalLines]. */
    val levelProgressLines: Int,
    val levelGoalLines: Int,
    /** Score gained this level toward [levelGoalScore]. */
    val levelProgressScore: Int,
    val levelGoalScore: Int,
    /** Ramp progress × 100 (time or goal units; can exceed 100; not a “% of max speed”). Ignores anti-grav. */
    val gravityPercentOfInLevelMax: Int,
    /** True while level-up celebration is showing and gravity is frozen. */
    val celebrationActive: Boolean,
    val isGameOver: Boolean,
    val isPaused: Boolean,
    /** Board rows in the active line-clear animation (empty when not playing). */
    val lineClearAnimationRows: IntArray,
    /** 0..1 progress through the hold (duration is exploding vs normal). */
    val lineClearAnimationProgress: Float,
    /** True while the exploding line-clear VFX plays; false for the default clear VFX. */
    val lineClearAnimationIsExploding: Boolean,
    /** True during the full board-clear tool wipe (sweep + row flashes). */
    val lineClearAnimationIsFullBoardClear: Boolean,
    /** Row where the active piece would rest after a hard drop (same col/rotation). */
    val ghostRow: Int,
    /** Show special-item UI (single-player). */
    val specialItemsEnabled: Boolean,
    /**
     * Slots 0…8 bottom→top: 33%, 75%, undo, fill, −1 row, −4 rows, pick one row, pick row band, clear board.
     * Sidebar draws 8,3,6,7,5,4,2,1,0 top→bottom.
     */
    val specialItemSlots: List<SpecialItemSlotState>,
    /** True while an anti-gravity item buff is active. */
    val antiGravEffectActive: Boolean,
    /** Milliseconds left on anti-gravity buff, or 0. */
    val antiGravEffectRemainingMs: Long,
    /** True when the “undo last lock” item can be activated. */
    val undoLastLockAvailable: Boolean,
    /** 0 = none; 1 = current piece exit; 2 = locked piece exit; 3 = undone piece enters at spawn. */
    val undoSequencePhase: Int,
    /** 0…1 progress within [undoSequencePhase]. */
    val undoSequenceProgress: Float,
    /** Locked piece VFX overlay during phase 2 only. */
    val undoSequenceLockedOverlay: List<UndoLastLockAnimCell>,
    /** Piece type for phase 3 “respawn at row 0” overlay; null when not in phase 3. */
    val undoSequenceRewindPieceType: TetrominoType?,
    /** Exploding flag for [undoSequenceRewindPieceType] during phase 3. */
    val undoSequenceRewindPieceExploding: Boolean,
    /** True while flood fill is armed: gravity is frozen until the player taps an empty board cell (or cancels). */
    val floodFillPickingActive: Boolean,
    /** True while single-row pick is armed (tap a block to clear that row only). */
    val rowRemovePickSingleArmed: Boolean,
    /** True while band pick is armed (tap a block to clear that row and up to three below). */
    val rowRemovePickBandArmed: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as GameViewState
        if (!board.contentEquals(other.board)) return false
        if (!boardExploding.contentEquals(other.boardExploding)) return false
        if (currentType != other.currentType) return false
        if (currentPieceExploding != other.currentPieceExploding) return false
        if (currentRotation != other.currentRotation) return false
        if (currentRow != other.currentRow) return false
        if (currentCol != other.currentCol) return false
        if (upcomingThree != other.upcomingThree) return false
        if (upcomingThreeExploding != other.upcomingThreeExploding) return false
        if (score != other.score) return false
        if (lines != other.lines) return false
        if (level != other.level) return false
        if (levelProgressLines != other.levelProgressLines) return false
        if (levelGoalLines != other.levelGoalLines) return false
        if (levelProgressScore != other.levelProgressScore) return false
        if (levelGoalScore != other.levelGoalScore) return false
        if (gravityPercentOfInLevelMax != other.gravityPercentOfInLevelMax) return false
        if (celebrationActive != other.celebrationActive) return false
        if (isGameOver != other.isGameOver) return false
        if (isPaused != other.isPaused) return false
        if (!lineClearAnimationRows.contentEquals(other.lineClearAnimationRows)) return false
        if (lineClearAnimationProgress != other.lineClearAnimationProgress) return false
        if (lineClearAnimationIsExploding != other.lineClearAnimationIsExploding) return false
        if (lineClearAnimationIsFullBoardClear != other.lineClearAnimationIsFullBoardClear) return false
        if (ghostRow != other.ghostRow) return false
        if (specialItemsEnabled != other.specialItemsEnabled) return false
        if (specialItemSlots != other.specialItemSlots) return false
        if (antiGravEffectActive != other.antiGravEffectActive) return false
        if (antiGravEffectRemainingMs != other.antiGravEffectRemainingMs) return false
        if (undoLastLockAvailable != other.undoLastLockAvailable) return false
        if (undoSequencePhase != other.undoSequencePhase) return false
        if (undoSequenceProgress != other.undoSequenceProgress) return false
        if (undoSequenceLockedOverlay != other.undoSequenceLockedOverlay) return false
        if (undoSequenceRewindPieceType != other.undoSequenceRewindPieceType) return false
        if (undoSequenceRewindPieceExploding != other.undoSequenceRewindPieceExploding) return false
        if (floodFillPickingActive != other.floodFillPickingActive) return false
        if (rowRemovePickSingleArmed != other.rowRemovePickSingleArmed) return false
        if (rowRemovePickBandArmed != other.rowRemovePickBandArmed) return false
        return true
    }

    override fun hashCode(): Int {
        var result = board.contentHashCode()
        result = 31 * result + boardExploding.contentHashCode()
        result = 31 * result + (currentType?.hashCode() ?: 0)
        result = 31 * result + currentPieceExploding.hashCode()
        result = 31 * result + currentRotation
        result = 31 * result + currentRow
        result = 31 * result + currentCol
        result = 31 * result + upcomingThree.hashCode()
        result = 31 * result + upcomingThreeExploding.hashCode()
        result = 31 * result + score
        result = 31 * result + lines
        result = 31 * result + level
        result = 31 * result + levelProgressLines
        result = 31 * result + levelGoalLines
        result = 31 * result + levelProgressScore
        result = 31 * result + levelGoalScore
        result = 31 * result + gravityPercentOfInLevelMax
        result = 31 * result + celebrationActive.hashCode()
        result = 31 * result + isGameOver.hashCode()
        result = 31 * result + isPaused.hashCode()
        result = 31 * result + lineClearAnimationRows.contentHashCode()
        result = 31 * result + lineClearAnimationProgress.hashCode()
        result = 31 * result + lineClearAnimationIsExploding.hashCode()
        result = 31 * result + lineClearAnimationIsFullBoardClear.hashCode()
        result = 31 * result + ghostRow
        result = 31 * result + specialItemsEnabled.hashCode()
        result = 31 * result + specialItemSlots.hashCode()
        result = 31 * result + antiGravEffectActive.hashCode()
        result = 31 * result + antiGravEffectRemainingMs.hashCode()
        result = 31 * result + undoLastLockAvailable.hashCode()
        result = 31 * result + undoSequencePhase
        result = 31 * result + undoSequenceProgress.hashCode()
        result = 31 * result + undoSequenceLockedOverlay.hashCode()
        result = 31 * result + (undoSequenceRewindPieceType?.hashCode() ?: 0)
        result = 31 * result + undoSequenceRewindPieceExploding.hashCode()
        result = 31 * result + floodFillPickingActive.hashCode()
        result = 31 * result + rowRemovePickSingleArmed.hashCode()
        result = 31 * result + rowRemovePickBandArmed.hashCode()
        return result
    }
}

private enum class RowRemovePickArm {
    NONE,
    SINGLE,
    BAND,
}

class GameEngine(
    seed: Long,
    /** When true, player gets a special-item stack and can use anti-gravity items. */
    private val specialItemsMode: Boolean = false,
    private val onSound: (GameSoundEvent) -> Unit = {},
) {
    private var gameSeed: Long = seed

    /** Chance each spawn is an exploding piece: 0–100 (%). */
    var explodingPiecePercent: Int = GameConfig.DEFAULT_EXPLODING_PIECE_PERCENT

    /**
     * When true, special items skip button cooldowns after use (anti-grav / undo); effect duration and undo
     * sequence still apply before another use where relevant.
     */
    var zeroSpecialItemRegen: Boolean = false

    /**
     * When true, ramp progress is mean(line/goal, score/goal); when false, active stacking ms /
     * [GameConfig.levelGravityRampDurationMs] (unit shrinks each 10 levels).
     */
    var gravityRampUsesGoalProgress: Boolean = false

    /** 0…100 scales in-level ramp strength and gamma (~1× near 50). See [GameConfig.gravityMsWithinLevel]. */
    var gravityRampAggression: Int = GameConfig.DEFAULT_GRAVITY_RAMP_AGGRESSION

    private var antiGravLightCooldownUntilWallClockMs = 0L
    private var antiGravHeavyCooldownUntilWallClockMs = 0L
    private var antiGravEffectUntilWallClockMs = 0L
    private var antiGravIntervalMultiplier = 1f

    private var bag = BagRandomizer(seed)
    private var explodingRng = PortableRandom(seed xor GameConfig.EXPLODING_RNG_SEED_XOR)
    private val board = IntArray(GameConfig.ROWS * GameConfig.COLS) { 0 }
    private val boardExploding = BooleanArray(GameConfig.ROWS * GameConfig.COLS) { false }
    /** Monotonic id per locked piece; used to expand line clears for exploding pieces. */
    private val boardPieceId = IntArray(GameConfig.ROWS * GameConfig.COLS) { 0 }
    private var nextPieceId = 0

    private var currentType: TetrominoType? = null
    private var currentPieceExploding = false
    private var currentRotation = 0
    private var currentRow = 0
    private var currentCol = 0
    private var nextType: TetrominoType = bag.next()
    private var nextType2: TetrominoType = bag.next()
    private var nextType3: TetrominoType = bag.next()
    private var nextExploding = false
    private var nextExploding2 = false
    private var nextExploding3 = false
    private var score = 0
    private var lines = 0
    private var level = 1
    private var levelBaselineLines = 0
    private var levelBaselineScore = 0
    /** Active stacking time (time-based ramp progress scales with [GameConfig.levelGravityRampDurationMs]). */
    private var levelGravityElapsedMs = 0L
    private var freezeTicksUntilUptimeMs = 0L
    private var isGameOver = false
    @Volatile
    var isPaused = false
        private set

    /** Head‑to‑head: send attacks when clearing more than two lines in one scoring clear. */
    var versusMode: Boolean = false

    /** Invoked with [LineClearPlan.clearedCount] when [versusMode] and a scoring clear removes at least two rows. */
    var onVersusAttackLines: ((Int) -> Unit)? = null

    /** Fired after incoming garbage is committed to the board (after VFX), once per [applyVersusGarbageRows] batch. */
    var onVersusGarbageCommitted: ((Long?) -> Unit)? = null

    private data class VersusGarbageBatch(val rows: Int, val ackMsgId: Long?)

    private val versusGarbageBatchQueue = ArrayDeque<VersusGarbageBatch>()
    /** Rows to apply after [versusGarbageAnimEndMs]; 0 when idle. */
    private var versusGarbagePendingApply = 0
    private var versusGarbagePendingAck: Long? = null
    private var versusGarbageAnimStartMs = 0L
    private var versusGarbageAnimEndMs = 0L

    private var fallAccumMs = 0L
    private var lockAccumMs = 0L
    private var locking = false

    private data class LineClearPlan(
        val rowsToRemove: Set<Int>,
        val clearedCount: Int,
        val lineScore: Int,
        val fullRowCount: Int,
        val deferForExplosionAnim: Boolean,
        val countsTowardStats: Boolean = true,
    )

    private var pendingLineClear: LineClearPlan? = null
    private var pendingLineClearIsExplodingVfx = false
    private var lineClearAnimStartMs = 0L
    private var lineClearAnimEndMs = 0L
    /** When true, [finalizePendingLineClear] keeps the current piece (flood-fill line clears only). */
    private var pendingLineClearFromFloodFill = false

    /** When true, [pendingLineClear] was started by the full board-clear tool (longer wipe VFX). */
    private var pendingLineClearFromBoardClear = false

    private data class LastLockedPiece(val pieceId: Int, val cells: List<Pair<Int, Int>>)

    private var lastLockedPiece: LastLockedPiece? = null
    private var undoLastLockCooldownUntilWallClockMs = 0L

    private var floodFillPicking = false
    private var floodFillCooldownUntilWallClockMs = 0L
    private var rowRemovePickArm = RowRemovePickArm.NONE
    private var rowRemovePickSingleCooldownUntilWallClockMs = 0L
    private var rowRemovePickBandCooldownUntilWallClockMs = 0L
    private var bottomStrip1CooldownUntilWallClockMs = 0L
    private var bottomStrip4CooldownUntilWallClockMs = 0L
    private var boardClearCooldownUntilWallClockMs = 0L

    private fun gameplayPickingBlocksActions(): Boolean =
        floodFillPicking || rowRemovePickArm != RowRemovePickArm.NONE

    /**
     * Captured at a no–line-clear lock, immediately before [spawn]: restores “time” to that piece
     * just starting its drop with the same upcoming queue as before the lock.
     */
    private data class UndoRewindSnapshot(
        val pieceType: TetrominoType,
        val pieceExploding: Boolean,
        val nextType: TetrominoType,
        val nextType2: TetrominoType,
        val nextType3: TetrominoType,
        val nextExploding: Boolean,
        val nextExploding2: Boolean,
        val nextExploding3: Boolean,
    )

    private var undoRewindSnapshot: UndoRewindSnapshot? = null

    /** Locked-cell positions for undo VFX (phase 2 fly-off). */
    private data class UndoPlaybackSave(
        val lockedCells: List<UndoLastLockAnimCell>,
    )

    private var undoSequencePhase = 0
    private var undoPhaseStartMs = 0L
    private var undoPlaybackSave: UndoPlaybackSave? = null
    /** Wall clock when undo VFX began; used to extend anti-grav buff by “paused” real time. */
    private var undoWallClockStartMs = 0L

    init {
        nextExploding = rollExploding()
        nextExploding2 = rollExploding()
        nextExploding3 = rollExploding()
        spawn()
    }

    /**
     * Activates item by stack index 0…8. While pick mode is armed, tap that slot again to cancel.
     */
    fun tryUseSpecialItem(stackIndexFromBottom: Int): Boolean {
        if (!specialItemsMode || isGameOver) return false
        if (pendingLineClear != null) return false
        if (isVersusGarbageAnimating()) return false
        val now = SystemClock.uptimeMillis()
        if (now < freezeTicksUntilUptimeMs) return false
        when (rowRemovePickArm) {
            RowRemovePickArm.SINGLE -> {
                if (stackIndexFromBottom != 6) return false
                rowRemovePickArm = RowRemovePickArm.NONE
                return true
            }
            RowRemovePickArm.BAND -> {
                if (stackIndexFromBottom != 7) return false
                rowRemovePickArm = RowRemovePickArm.NONE
                return true
            }
            RowRemovePickArm.NONE -> Unit
        }
        if (floodFillPicking) {
            if (stackIndexFromBottom != 3) return false
            floodFillPicking = false
            return true
        }
        if (isPaused) return false
        val wallNow = System.currentTimeMillis()
        val kind =
            when (stackIndexFromBottom) {
                0 -> SpecialItemKind.ANTI_GRAVITY_LIGHT
                1 -> SpecialItemKind.ANTI_GRAVITY_HEAVY
                2 -> SpecialItemKind.UNDO_LAST_LOCK
                3 -> SpecialItemKind.FLOOD_FILL
                4 -> SpecialItemKind.REMOVE_BOTTOM_1_ROW
                5 -> SpecialItemKind.REMOVE_BOTTOM_4_ROWS
                6 -> SpecialItemKind.ROW_REMOVE_PICK_SINGLE
                7 -> SpecialItemKind.ROW_REMOVE_PICK_BAND
                8 -> SpecialItemKind.CLEAR_BOARD
                else -> return false
            }
        if (kind == SpecialItemKind.UNDO_LAST_LOCK) {
            return tryUseUndoLastLock(now)
        }
        if (kind == SpecialItemKind.FLOOD_FILL) {
            if (undoSequencePhase != 0) return false
            if (!zeroSpecialItemRegen && wallNow < floodFillCooldownUntilWallClockMs) return false
            rowRemovePickArm = RowRemovePickArm.NONE
            floodFillPicking = true
            return true
        }
        if (kind == SpecialItemKind.ROW_REMOVE_PICK_SINGLE) {
            if (undoSequencePhase != 0) return false
            if (!zeroSpecialItemRegen && wallNow < rowRemovePickSingleCooldownUntilWallClockMs) return false
            floodFillPicking = false
            rowRemovePickArm = RowRemovePickArm.SINGLE
            return true
        }
        if (kind == SpecialItemKind.ROW_REMOVE_PICK_BAND) {
            if (undoSequencePhase != 0) return false
            if (!zeroSpecialItemRegen && wallNow < rowRemovePickBandCooldownUntilWallClockMs) return false
            floodFillPicking = false
            rowRemovePickArm = RowRemovePickArm.BAND
            return true
        }
        if (kind == SpecialItemKind.REMOVE_BOTTOM_1_ROW) {
            return tryBeginBottomStripRemoval(rowCount = 1, now = now)
        }
        if (kind == SpecialItemKind.REMOVE_BOTTOM_4_ROWS) {
            return tryBeginBottomStripRemoval(rowCount = 4, now = now)
        }
        if (kind == SpecialItemKind.CLEAR_BOARD) {
            return tryBeginFullBoardClear(uptimeNowMs = now)
        }
        if (wallNow < antiGravEffectUntilWallClockMs) return false
        if (!zeroSpecialItemRegen) {
            val cooldownUntilWall =
                when (kind) {
                    SpecialItemKind.ANTI_GRAVITY_LIGHT -> antiGravLightCooldownUntilWallClockMs
                    SpecialItemKind.ANTI_GRAVITY_HEAVY -> antiGravHeavyCooldownUntilWallClockMs
                    else -> return false
                }
            if (wallNow < cooldownUntilWall) return false
        }
        antiGravIntervalMultiplier =
            when (kind) {
                SpecialItemKind.ANTI_GRAVITY_LIGHT -> GameConfig.ANTI_GRAV_LIGHT_INTERVAL_MULT
                SpecialItemKind.ANTI_GRAVITY_HEAVY -> GameConfig.ANTI_GRAV_HEAVY_INTERVAL_MULT
                else -> return false
            }
        antiGravEffectUntilWallClockMs = wallNow + GameConfig.ANTI_GRAV_ITEM_DURATION_MS
        if (!zeroSpecialItemRegen) {
            when (kind) {
                SpecialItemKind.ANTI_GRAVITY_LIGHT ->
                    antiGravLightCooldownUntilWallClockMs =
                        wallNow + GameConfig.ANTI_GRAV_LIGHT_COOLDOWN_MS
                SpecialItemKind.ANTI_GRAVITY_HEAVY ->
                    antiGravHeavyCooldownUntilWallClockMs =
                        wallNow + GameConfig.ANTI_GRAV_HEAVY_COOLDOWN_MS
                else -> Unit
            }
        }
        return true
    }

    /** Every row that contains at least one locked block (active piece is not on the board until lock). */
    private fun tryBeginFullBoardClear(uptimeNowMs: Long): Boolean {
        if (undoSequencePhase != 0) return false
        if (gameplayPickingBlocksActions()) return false
        val wallNow = System.currentTimeMillis()
        if (!zeroSpecialItemRegen && wallNow < boardClearCooldownUntilWallClockMs) return false
        val rowsWithBlocks = mutableSetOf<Int>()
        for (r in 0 until GameConfig.ROWS) {
            for (c in 0 until GameConfig.COLS) {
                if (board[idx(r, c)] != 0) {
                    rowsWithBlocks.add(r)
                    break
                }
            }
        }
        if (rowsWithBlocks.isEmpty()) return false
        floodFillPicking = false
        rowRemovePickArm = RowRemovePickArm.NONE
        val plan = buildExplodingExpandedRowRemovalPlan(rowsWithBlocks)
        lastLockedPiece = null
        undoRewindSnapshot = null
        pendingLineClearFromFloodFill = false
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        pendingLineClearFromBoardClear = true
        lineClearAnimStartMs = uptimeNowMs
        lineClearAnimEndMs = uptimeNowMs + GameConfig.BOARD_CLEAR_LINE_CLEAR_ANIM_MS
        if (!zeroSpecialItemRegen) {
            boardClearCooldownUntilWallClockMs = wallNow + GameConfig.BOARD_CLEAR_REGEN_WALL_MS
        }
        return true
    }

    /** Rows to remove for strips / picked row: expands to full piece rows when exploding minos are involved. */
    private fun buildExplodingExpandedRowRemovalPlan(baseRows: Set<Int>): LineClearPlan {
        val pieceIdsToExpand = mutableSetOf<Int>()
        for (r in baseRows) {
            for (c in 0 until GameConfig.COLS) {
                val i = idx(r, c)
                if (boardExploding[i]) {
                    val pid = boardPieceId[i]
                    if (pid != 0) pieceIdsToExpand.add(pid)
                }
            }
        }
        val rowsToRemove = baseRows.toMutableSet()
        if (pieceIdsToExpand.isNotEmpty()) {
            for (r in 0 until GameConfig.ROWS) {
                for (c in 0 until GameConfig.COLS) {
                    if (boardPieceId[idx(r, c)] in pieceIdsToExpand) {
                        rowsToRemove.add(r)
                        break
                    }
                }
            }
        }
        return LineClearPlan(
            rowsToRemove = rowsToRemove,
            clearedCount = 0,
            lineScore = 0,
            fullRowCount = 0,
            deferForExplosionAnim = pieceIdsToExpand.isNotEmpty(),
            countsTowardStats = false,
        )
    }

    private fun buildBottomStripRemovalPlan(rowCount: Int): LineClearPlan {
        val baseRows = ((GameConfig.ROWS - rowCount) until GameConfig.ROWS).toSet()
        return buildExplodingExpandedRowRemovalPlan(baseRows)
    }

    /** Band pick: selected row and up to three rows below, clamped (downward = increasing row index). */
    private fun baseRowsForRowRemovePickBand(selectedRow: Int): Set<Int> {
        val rows = linkedSetOf<Int>()
        for (dr in 0..3) {
            val r = selectedRow + dr
            if (r in 0 until GameConfig.ROWS) rows.add(r)
        }
        return rows
    }

    private fun tryBeginBottomStripRemoval(rowCount: Int, now: Long): Boolean {
        if (undoSequencePhase != 0) return false
        val wallNow = System.currentTimeMillis()
        val cooldownUntilWall =
            when (rowCount) {
                1 -> bottomStrip1CooldownUntilWallClockMs
                4 -> bottomStrip4CooldownUntilWallClockMs
                else -> return false
            }
        if (!zeroSpecialItemRegen && wallNow < cooldownUntilWall) return false
        val plan = buildBottomStripRemovalPlan(rowCount)
        lastLockedPiece = null
        undoRewindSnapshot = null
        pendingLineClearFromFloodFill = false
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        lineClearAnimStartMs = now
        lineClearAnimEndMs =
            now +
                if (plan.deferForExplosionAnim) {
                    GameConfig.EXPLODING_LINE_CLEAR_ANIM_MS
                } else {
                    GameConfig.NORMAL_LINE_CLEAR_ANIM_MS
                }
        if (!zeroSpecialItemRegen) {
            when (rowCount) {
                1 -> bottomStrip1CooldownUntilWallClockMs =
                    wallNow + GameConfig.BOTTOM_STRIP_1_COOLDOWN_MS
                4 -> bottomStrip4CooldownUntilWallClockMs =
                    wallNow + GameConfig.BOTTOM_STRIP_4_COOLDOWN_MS
            }
        }
        return true
    }

    private fun undoPhaseDurationMs(phase: Int): Long =
        when (phase) {
            1 -> GameConfig.UNDO_SEQ_ACTIVE_EXIT_MS
            2 -> GameConfig.UNDO_SEQ_LOCKED_EXIT_MS
            3 -> GameConfig.UNDO_SEQ_LOCKED_ENTER_MS
            else -> 0L
        }

    private fun abortUndoSequence() {
        undoSequencePhase = 0
        undoPhaseStartMs = 0L
        undoPlaybackSave = null
        undoWallClockStartMs = 0L
    }

    /** After a full undo playback, restore remaining anti-grav time lost while VFX blocked ticks. */
    private fun extendAntiGravForUndoPauseEnded() {
        val start = undoWallClockStartMs
        if (start == 0L) return
        val nowWall = System.currentTimeMillis()
        val elapsed = nowWall - start
        if (elapsed > 0L && antiGravEffectUntilWallClockMs > start) {
            antiGravEffectUntilWallClockMs += elapsed
        }
    }

    private fun tryUseUndoLastLock(now: Long): Boolean {
        val wallNow = System.currentTimeMillis()
        if (gameplayPickingBlocksActions()) return false
        if (undoSequencePhase != 0) return false
        if (!zeroSpecialItemRegen && wallNow < undoLastLockCooldownUntilWallClockMs) return false
        if (currentType == null) return false
        if (undoRewindSnapshot == null) return false
        val snap = lastLockedPiece ?: return false
        for ((r, c) in snap.cells) {
            val i = idx(r, c)
            if (boardPieceId[i] != snap.pieceId || board[i] == 0) return false
        }
        val lockedCells =
            snap.cells.map { (r, c) ->
                val i = idx(r, c)
                UndoLastLockAnimCell(r, c, board[i], boardExploding[i])
            }
        undoPlaybackSave = UndoPlaybackSave(lockedCells = lockedCells)
        undoSequencePhase = 1
        undoPhaseStartMs = now
        undoWallClockStartMs = wallNow
        undoLastLockCooldownUntilWallClockMs =
            if (zeroSpecialItemRegen) {
                0L
            } else {
                wallNow + GameConfig.UNDO_LAST_LOCK_COOLDOWN_MS
            }
        onSound(GameSoundEvent.UNDO)
        return true
    }

    private fun advanceUndoSequenceIfDue(now: Long) {
        val phase = undoSequencePhase
        if (phase == 0) return
        val dur = undoPhaseDurationMs(phase)
        if (dur <= 0L || now < undoPhaseStartMs + dur) return

        when (phase) {
            1 -> {
                currentType = null
                locking = false
                lockAccumMs = 0L
                fallAccumMs = 0L
                val save = undoPlaybackSave ?: run {
                    abortUndoSequence()
                    return
                }
                for (cell in save.lockedCells) {
                    val i = idx(cell.row, cell.col)
                    board[i] = 0
                    boardExploding[i] = false
                    boardPieceId[i] = 0
                }
                lastLockedPiece = null
                undoSequencePhase = 2
                undoPhaseStartMs = now
            }
            2 -> {
                undoRewindSnapshot?.let { rw ->
                    nextType = rw.nextType
                    nextType2 = rw.nextType2
                    nextType3 = rw.nextType3
                    nextExploding = rw.nextExploding
                    nextExploding2 = rw.nextExploding2
                    nextExploding3 = rw.nextExploding3
                }
                undoSequencePhase = 3
                undoPhaseStartMs = now
            }
            3 -> {
                val rw = undoRewindSnapshot ?: run {
                    abortUndoSequence()
                    return
                }
                nextType = rw.nextType
                nextType2 = rw.nextType2
                nextType3 = rw.nextType3
                nextExploding = rw.nextExploding
                nextExploding2 = rw.nextExploding2
                nextExploding3 = rw.nextExploding3
                currentType = rw.pieceType
                currentPieceExploding = rw.pieceExploding
                currentRotation = 0
                currentRow = 0
                currentCol = 3
                if (!fits(rw.pieceType, currentRotation, currentRow, currentCol)) {
                    isGameOver = true
                    onSound(GameSoundEvent.GAME_OVER)
                }
                lastLockedPiece = null
                undoRewindSnapshot = null
                fallAccumMs = 0L
                locking = false
                lockAccumMs = 0L
                extendAntiGravForUndoPauseEnded()
                abortUndoSequence()
            }
            else -> abortUndoSequence()
        }
    }

    /**
     * Empty cells 4-connected to [board] row 0 through empty cells = open to the top (“sky”); not encapsulated.
     */
    private fun computeExteriorEmptyMask(board: IntArray): BooleanArray {
        val rows = GameConfig.ROWS
        val cols = GameConfig.COLS
        val exterior = BooleanArray(board.size)
        val q = ArrayDeque<Pair<Int, Int>>()
        for (c in 0 until cols) {
            val i = idx(0, c)
            if (board[i] == 0 && !exterior[i]) {
                exterior[i] = true
                q.add(0 to c)
            }
        }
        while (q.isNotEmpty()) {
            val (r, c) = q.removeFirst()
            for ((nr, nc) in
                listOf(r - 1 to c, r + 1 to c, r to c - 1, r to c + 1)) {
                if (nr !in 0 until rows || nc !in 0 until cols) continue
                val ni = idx(nr, nc)
                if (board[ni] != 0 || exterior[ni]) continue
                exterior[ni] = true
                q.add(nr to nc)
            }
        }
        return exterior
    }

    /**
     * During flood-fill picking, fills the encapsulated 4-connected empty region containing [row],[col]
     * (holes only: empty area must not connect to row 0 through empty cells).
     * Ignores taps on occupied cells or open sky. Full rows use the standard line-clear animation (cascade).
     */
    fun applyFloodFillAtCell(row: Int, col: Int): Boolean {
        if (!floodFillPicking) return false
        if (row !in 0 until GameConfig.ROWS || col !in 0 until GameConfig.COLS) return false
        val startI = idx(row, col)
        if (board[startI] != 0) return false
        val exterior = computeExteriorEmptyMask(board)
        if (exterior[startI]) return false
        val visited = BooleanArray(board.size)
        val queue = ArrayDeque<Pair<Int, Int>>()
        val toFill = mutableListOf<Pair<Int, Int>>()
        fun enqueue(r: Int, c: Int) {
            if (r !in 0 until GameConfig.ROWS || c !in 0 until GameConfig.COLS) return
            val i = idx(r, c)
            if (visited[i] || board[i] != 0 || exterior[i]) return
            visited[i] = true
            queue.add(r to c)
        }
        enqueue(row, col)
        while (queue.isNotEmpty()) {
            val (r, c) = queue.removeFirst()
            toFill.add(r to c)
            enqueue(r - 1, c)
            enqueue(r + 1, c)
            enqueue(r, c - 1)
            enqueue(r, c + 1)
        }
        val pieceId = ++nextPieceId
        val fillId = GameConfig.FLOOD_FILL_BLOCK_ID
        for ((r, c) in toFill) {
            val i = idx(r, c)
            board[i] = fillId
            boardExploding[i] = false
            boardPieceId[i] = pieceId
        }
        lastLockedPiece = null
        undoRewindSnapshot = null
        floodFillPicking = false
        val now = SystemClock.uptimeMillis()
        val wallNow = System.currentTimeMillis()
        if (!zeroSpecialItemRegen) {
            floodFillCooldownUntilWallClockMs = wallNow + GameConfig.FLOOD_FILL_COOLDOWN_MS
        }
        onSound(GameSoundEvent.FLOOD_FILL)
        val plan = computeLineClearPlan() ?: return true
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        pendingLineClearFromFloodFill = true
        lineClearAnimStartMs = now
        lineClearAnimEndMs =
            now +
                if (plan.deferForExplosionAnim) {
                    GameConfig.EXPLODING_LINE_CLEAR_ANIM_MS
                } else {
                    GameConfig.NORMAL_LINE_CLEAR_ANIM_MS
                }
        return true
    }

    /**
     * During row-remove picking, removes row(s) per armed tool (single row vs band). Line-clear animation;
     * does not add lines or score.
     */
    fun applyRowRemovePickAtCell(row: Int, col: Int): Boolean {
        val arm = rowRemovePickArm
        if (arm == RowRemovePickArm.NONE) return false
        if (row !in 0 until GameConfig.ROWS || col !in 0 until GameConfig.COLS) return false
        val i = idx(row, col)
        if (board[i] == 0) return false
        val baseRows =
            when (arm) {
                RowRemovePickArm.SINGLE -> setOf(row)
                RowRemovePickArm.BAND -> baseRowsForRowRemovePickBand(row)
                RowRemovePickArm.NONE -> return false
            }
        val plan = buildExplodingExpandedRowRemovalPlan(baseRows)
        rowRemovePickArm = RowRemovePickArm.NONE
        val now = SystemClock.uptimeMillis()
        val wallNow = System.currentTimeMillis()
        if (!zeroSpecialItemRegen) {
            when (arm) {
                RowRemovePickArm.SINGLE ->
                    rowRemovePickSingleCooldownUntilWallClockMs =
                        wallNow + GameConfig.ROW_REMOVE_PICK_SINGLE_COOLDOWN_MS
                RowRemovePickArm.BAND ->
                    rowRemovePickBandCooldownUntilWallClockMs =
                        wallNow + GameConfig.ROW_REMOVE_PICK_BAND_COOLDOWN_MS
                RowRemovePickArm.NONE -> Unit
            }
        }
        lastLockedPiece = null
        undoRewindSnapshot = null
        pendingLineClearFromFloodFill = false
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        lineClearAnimStartMs = now
        lineClearAnimEndMs =
            now +
                if (plan.deferForExplosionAnim) {
                    GameConfig.EXPLODING_LINE_CLEAR_ANIM_MS
                } else {
                    GameConfig.NORMAL_LINE_CLEAR_ANIM_MS
                }
        return true
    }

    private fun isUndoLockAnimating(): Boolean = undoSequencePhase != 0

    /** Unbounded ramp progress: goals as mean(line/need, score/need); time as elapsed / scale ms. */
    private fun inLevelRampProgress(): Float {
        if (gravityRampUsesGoalProgress && !versusMode) {
            val pl = (lines - levelBaselineLines).coerceAtLeast(0)
            val ps = (score - levelBaselineScore).coerceAtLeast(0)
            val needL = GameConfig.levelLineGoal(level).coerceAtLeast(1)
            val needS = GameConfig.levelScoreGoal(level).coerceAtLeast(1)
            val pL = pl.toFloat() / needL.toFloat()
            val pS = ps.toFloat() / needS.toFloat()
            return maxOf(0f, (pL + pS) / 2f)
        }
        val rampMs = GameConfig.levelGravityRampDurationMs(level, gravityRampAggression)
        if (rampMs <= 0L) return 0f
        return maxOf(0f, levelGravityElapsedMs.toFloat() / rampMs.toFloat())
    }

    private fun gravityPercentOfInLevelMax(): Int {
        val pct = (inLevelRampProgress() * 100f).toInt()
        return pct.coerceIn(0, 999)
    }

    private fun effectiveGravityMs(): Long {
        val base =
            GameConfig.gravityMsWithinLevel(level, inLevelRampProgress(), gravityRampAggression).toFloat()
        return (base * antiGravIntervalMultiplier).toLong().coerceAtLeast(1L)
    }

    private fun rollExploding(): Boolean {
        val p = explodingPiecePercent.coerceIn(0, 100)
        if (p <= 0) return false
        if (p >= 100) return true
        return explodingRng.nextInt(100) < p
    }

    fun restart(seed: Long, startLevel: Int = 1) {
        gameSeed = seed
        board.fill(0)
        boardExploding.fill(false)
        boardPieceId.fill(0)
        nextPieceId = 0
        antiGravEffectUntilWallClockMs = 0L
        antiGravIntervalMultiplier = 1f
        lastLockedPiece = null
        undoRewindSnapshot = null
        floodFillPicking = false
        rowRemovePickArm = RowRemovePickArm.NONE
        abortUndoSequence()
        bag = BagRandomizer(seed)
        explodingRng = PortableRandom(seed xor GameConfig.EXPLODING_RNG_SEED_XOR)
        score = 0
        lines = 0
        level = startLevel.coerceAtLeast(1)
        levelBaselineLines = 0
        levelBaselineScore = 0
        levelGravityElapsedMs = 0L
        freezeTicksUntilUptimeMs = 0L
        isGameOver = false
        isPaused = false
        versusGarbageBatchQueue.clear()
        versusGarbagePendingApply = 0
        versusGarbagePendingAck = null
        versusGarbageAnimStartMs = 0L
        versusGarbageAnimEndMs = 0L
        fallAccumMs = 0L
        lockAccumMs = 0L
        locking = false
        pendingLineClear = null
        pendingLineClearIsExplodingVfx = false
        pendingLineClearFromFloodFill = false
        pendingLineClearFromBoardClear = false
        lineClearAnimStartMs = 0L
        lineClearAnimEndMs = 0L
        nextType = bag.next()
        nextType2 = bag.next()
        nextType3 = bag.next()
        nextExploding = rollExploding()
        nextExploding2 = rollExploding()
        nextExploding3 = rollExploding()
        prefillBottomGarbageForLevelStart()
        spawn()
    }

    /**
     * Levels 11–20: bottom four rows (3–4 random holes per row).
     * Levels 21–30: eight rows (5–6 holes per row).
     * Levels 31–40: twelve rows (8–9 holes per row). Dedicated RNG stream for sync with iOS/LAN.
     */
    private fun prefillBottomGarbageForLevelStart() {
        val rowCount =
            when (level) {
                in 11..20 -> 4
                in 21..30 -> 8
                in 31..40 -> 12
                else -> return
            }
        val garbRng = PortableRandom(gameSeed xor GameConfig.LEVEL_START_GARBAGE_RNG_XOR xor level.toLong())
        for (dr in 0 until rowCount) {
            val r = GameConfig.ROWS - 1 - dr
            for (c in 0 until GameConfig.COLS) {
                val i = idx(r, c)
                board[i] = 1 + garbRng.nextInt(7)
                boardExploding[i] = false
                nextPieceId += 1
                boardPieceId[i] = nextPieceId
            }
            val gapCount =
                when {
                    level <= 20 -> 3 + garbRng.nextInt(2)
                    level <= 30 -> 5 + garbRng.nextInt(2)
                    else -> 8 + garbRng.nextInt(2)
                }
            val cols = IntArray(GameConfig.COLS) { it }
            for (ci in GameConfig.COLS - 1 downTo 1) {
                val j = garbRng.nextInt(ci + 1)
                val tmp = cols[ci]
                cols[ci] = cols[j]
                cols[j] = tmp
            }
            for (k in 0 until gapCount) {
                val c = cols[k]
                val i = idx(r, c)
                board[i] = 0
                boardPieceId[i] = 0
            }
        }
    }

    private fun idx(r: Int, c: Int) = r * GameConfig.COLS + c

    private fun occupied(r: Int, c: Int): Boolean {
        if (c < 0 || c >= GameConfig.COLS) return true
        if (r >= GameConfig.ROWS) return true
        if (r < 0) return false
        return board[idx(r, c)] != 0
    }

    private fun pieceCells(type: TetrominoType, rot: Int): List<Pair<Int, Int>> =
        PieceShapes.cells(type, rot)

    private fun fits(type: TetrominoType, rot: Int, row: Int, col: Int): Boolean {
        for ((dr, dc) in pieceCells(type, rot)) {
            val r = row + dr
            val c = col + dc
            if (occupied(r, c)) return false
        }
        return true
    }

    /** Board compaction after a clear does not move the active piece; sync row so it rests on the stack. */
    private fun settleActivePieceDown() {
        val type = currentType ?: return
        while (fits(type, currentRotation, currentRow + 1, currentCol)) {
            currentRow++
        }
    }

    private fun computeGhostRow(): Int {
        val type = currentType ?: return currentRow
        if (isGameOver) return currentRow
        var r = currentRow
        while (fits(type, currentRotation, r + 1, currentCol)) {
            r++
        }
        return r
    }

    private fun spawn() {
        val t = nextType
        currentPieceExploding = nextExploding
        nextType = nextType2
        nextType2 = nextType3
        nextType3 = bag.next()
        nextExploding = nextExploding2
        nextExploding2 = nextExploding3
        nextExploding3 = rollExploding()
        currentType = t
        currentRotation = 0
        currentRow = 0
        currentCol = 3
        if (!fits(t, currentRotation, currentRow, currentCol)) {
            isGameOver = true
            onSound(GameSoundEvent.GAME_OVER)
        }
        locking = false
        lockAccumMs = 0L
        fallAccumMs = 0L
    }

    fun togglePause() {
        if (!isGameOver) isPaused = !isPaused
    }

    fun setPausedExternal(paused: Boolean) {
        if (!isGameOver) isPaused = paused
    }

    /**
     * Versus incoming garbage: push the stack up by [rowCount] rows and add partially filled rows at the bottom
     * (2–3 holes per row). May queue until line clears / celebration / picking finish.
     */
    fun applyVersusGarbageRows(rowCount: Int, ackMsgId: Long? = null) {
        if (rowCount <= 0 || isGameOver || !versusMode) return
        if (!canApplyVersusGarbageNow()) {
            versusGarbageBatchQueue.addLast(VersusGarbageBatch(rowCount, ackMsgId))
            return
        }
        startVersusGarbageAnimation(rowCount, ackMsgId)
    }

    private fun isVersusGarbageAnimating(now: Long = SystemClock.uptimeMillis()): Boolean =
        versusGarbagePendingApply > 0 && now < versusGarbageAnimEndMs

    private fun startVersusGarbageAnimation(rowCount: Int, ackMsgId: Long?) {
        val now = SystemClock.uptimeMillis()
        versusGarbagePendingApply = rowCount
        versusGarbagePendingAck = ackMsgId
        versusGarbageAnimStartMs = now
        versusGarbageAnimEndMs = now + GameConfig.VERSUS_GARBAGE_LINE_ANIM_MS
    }

    private fun canApplyVersusGarbageNow(): Boolean {
        if (isGameOver) return false
        val now = SystemClock.uptimeMillis()
        if (now < freezeTicksUntilUptimeMs) return false
        if (pendingLineClear != null) return false
        if (versusGarbagePendingApply > 0) return false
        if (undoSequencePhase != 0) return false
        if (gameplayPickingBlocksActions()) return false
        return true
    }

    private fun tryFlushVersusGarbageQueue() {
        if (versusGarbageBatchQueue.isEmpty() || !canApplyVersusGarbageNow()) return
        val b = versusGarbageBatchQueue.removeFirst()
        startVersusGarbageAnimation(b.rows, b.ackMsgId)
    }

    private fun shiftBoardUpOneRow() {
        for (r in 0 until GameConfig.ROWS - 1) {
            for (c in 0 until GameConfig.COLS) {
                val from = idx(r + 1, c)
                val to = idx(r, c)
                board[to] = board[from]
                boardExploding[to] = boardExploding[from]
                boardPieceId[to] = boardPieceId[from]
            }
        }
    }

    /** Bottom row: fill with random blocks, then clear 2–3 cells (same style as level-start garbage). */
    private fun fillVersusGarbageBottomRow(rng: PortableRandom) {
        val bottom = GameConfig.ROWS - 1
        for (c in 0 until GameConfig.COLS) {
            val i = idx(bottom, c)
            board[i] = 1 + rng.nextInt(7)
            boardExploding[i] = false
            nextPieceId += 1
            boardPieceId[i] = nextPieceId
        }
        val gapCount = 2 + rng.nextInt(2)
        val cols = IntArray(GameConfig.COLS) { it }
        for (ci in GameConfig.COLS - 1 downTo 1) {
            val j = rng.nextInt(ci + 1)
            val tmp = cols[ci]
            cols[ci] = cols[j]
            cols[j] = tmp
        }
        for (k in 0 until gapCount) {
            val c = cols[k]
            val i = idx(bottom, c)
            board[i] = 0
            boardPieceId[i] = 0
        }
    }

    private fun applyVersusGarbageRowsNow(count: Int) {
        if (count <= 0 || isGameOver) return
        val rng = PortableRandom(System.nanoTime() xor gameSeed xor count.toLong())
        repeat(count) {
            shiftBoardUpOneRow()
            fillVersusGarbageBottomRow(rng)
            val t = currentType ?: return@repeat
            currentRow--
            if (!fits(t, currentRotation, currentRow, currentCol)) {
                isGameOver = true
                onSound(GameSoundEvent.GAME_OVER)
                return
            }
        }
    }

    /**
     * Opponent left or match ended remotely while we were still active — freeze play and treat as game over
     * without sending another eliminated payload.
     */
    fun forceVersusEndByRemote() {
        if (!versusMode || isGameOver) return
        currentType = null
        pendingLineClear = null
        pendingLineClearIsExplodingVfx = false
        pendingLineClearFromFloodFill = false
        pendingLineClearFromBoardClear = false
        lineClearAnimStartMs = 0L
        lineClearAnimEndMs = 0L
        locking = false
        fallAccumMs = 0L
        lockAccumMs = 0L
        isPaused = false
        freezeTicksUntilUptimeMs = 0L
        versusGarbageBatchQueue.clear()
        versusGarbagePendingApply = 0
        versusGarbagePendingAck = null
        versusGarbageAnimStartMs = 0L
        versusGarbageAnimEndMs = 0L
        undoRewindSnapshot = null
        lastLockedPiece = null
        floodFillPicking = false
        rowRemovePickArm = RowRemovePickArm.NONE
        abortUndoSequence()
        isGameOver = true
        onSound(GameSoundEvent.GAME_OVER)
    }

    fun tick(deltaMs: Long) {
        if (isGameOver) return
        tryFlushVersusGarbageQueue()
        val now = SystemClock.uptimeMillis()
        if (versusGarbagePendingApply > 0 && now >= versusGarbageAnimEndMs) {
            val n = versusGarbagePendingApply
            val ack = versusGarbagePendingAck
            versusGarbagePendingApply = 0
            versusGarbagePendingAck = null
            versusGarbageAnimStartMs = 0L
            versusGarbageAnimEndMs = 0L
            applyVersusGarbageRowsNow(n)
            onVersusGarbageCommitted?.invoke(ack)
            tryFlushVersusGarbageQueue()
        }
        if (isPaused) return
        if (undoSequencePhase == 0) {
            if (System.currentTimeMillis() >= antiGravEffectUntilWallClockMs) {
                antiGravIntervalMultiplier = 1f
            }
        }
        if (undoSequencePhase != 0) {
            advanceUndoSequenceIfDue(now)
            return
        }
        if (gameplayPickingBlocksActions()) return
        if (now < freezeTicksUntilUptimeMs) return
        if (pendingLineClear != null) {
            if (now >= lineClearAnimEndMs) {
                finalizePendingLineClear()
            }
            return
        }
        if (isVersusGarbageAnimating(now)) return
        val type = currentType ?: return
        if (!gravityRampUsesGoalProgress) {
            levelGravityElapsedMs += deltaMs
        }
        if (locking) {
            lockAccumMs += deltaMs
            if (lockAccumMs >= GameConfig.LOCK_DELAY_MS) {
                merge()
            }
            return
        }
        fallAccumMs += deltaMs
        val g = effectiveGravityMs()
        while (fallAccumMs >= g) {
            fallAccumMs -= g
            if (fits(type, currentRotation, currentRow + 1, currentCol)) {
                currentRow++
            } else {
                locking = true
                lockAccumMs = 0L
                break
            }
        }
    }

    fun moveLeft(): Boolean {
        if (isGameOver || isPaused) return false
        if (pendingLineClear != null) return false
        if (isVersusGarbageAnimating()) return false
        if (gameplayPickingBlocksActions()) return false
        if (isUndoLockAnimating()) return false
        val type = currentType ?: return false
        if (fits(type, currentRotation, currentRow, currentCol - 1)) {
            currentCol--
            resetLockOnMove()
            onSound(GameSoundEvent.MOVE)
            return true
        }
        return false
    }

    fun moveRight(): Boolean {
        if (isGameOver || isPaused) return false
        if (pendingLineClear != null) return false
        if (isVersusGarbageAnimating()) return false
        if (gameplayPickingBlocksActions()) return false
        if (isUndoLockAnimating()) return false
        val type = currentType ?: return false
        if (fits(type, currentRotation, currentRow, currentCol + 1)) {
            currentCol++
            resetLockOnMove()
            onSound(GameSoundEvent.MOVE)
            return true
        }
        return false
    }

    fun softDrop(): Boolean {
        if (isGameOver || isPaused) return false
        if (pendingLineClear != null) return false
        if (isVersusGarbageAnimating()) return false
        if (gameplayPickingBlocksActions()) return false
        if (isUndoLockAnimating()) return false
        val type = currentType ?: return false
        if (fits(type, currentRotation, currentRow + 1, currentCol)) {
            currentRow++
            score += 1
            resetLockOnMove()
            onSound(GameSoundEvent.DROP)
            tryAdvanceLevelIfReady()
            return true
        }
        return false
    }

    fun rotateCw(): Boolean {
        if (isGameOver || isPaused) return false
        if (pendingLineClear != null) return false
        if (isVersusGarbageAnimating()) return false
        if (gameplayPickingBlocksActions()) return false
        if (isUndoLockAnimating()) return false
        val type = currentType ?: return false
        val nrot =
            (currentRotation + 1) % PieceShapes.rotationCount(type)
        val kicks =
            listOf(
                0 to 0,
                -1 to 0,
                1 to 0,
                0 to -1,
                -1 to -1,
                1 to -1,
                0 to 1,
                -2 to 0,
                2 to 0,
            )
        for ((kr, kc) in kicks) {
            if (fits(type, nrot, currentRow + kr, currentCol + kc)) {
                currentRotation = nrot
                currentRow += kr
                currentCol += kc
                resetLockOnMove()
                onSound(GameSoundEvent.ROTATE)
                return true
            }
        }
        return false
    }

    fun hardDrop() {
        if (isGameOver || isPaused) return
        if (pendingLineClear != null) return
        if (isVersusGarbageAnimating()) return
        if (gameplayPickingBlocksActions()) return
        if (isUndoLockAnimating()) return
        val type = currentType ?: return
        var drop = 0
        while (fits(type, currentRotation, currentRow + 1, currentCol)) {
            currentRow++
            drop++
        }
        score += drop * 2
        onSound(GameSoundEvent.DROP)
        merge()
    }

    private fun resetLockOnMove() {
        if (locking) {
            val type = currentType ?: return
            if (fits(type, currentRotation, currentRow + 1, currentCol)) {
                locking = false
                lockAccumMs = 0L
            } else {
                lockAccumMs = 0L
            }
        }
    }

    /**
     * If line + score goals for the current level are met: advances level, clears the board,
     * spawns a new piece, plays celebration sound, and freezes gravity for [GameConfig.LEVEL_CELEBRATION_MS].
     * @return true if the level was advanced (caller must not spawn again).
     */
    private fun tryAdvanceLevelIfReady(): Boolean {
        if (isGameOver) return false
        if (versusMode) return false
        var advancedAny = false
        while (true) {
            val needL = GameConfig.levelLineGoal(level)
            val needS = GameConfig.levelScoreGoal(level)
            val pl = lines - levelBaselineLines
            val ps = score - levelBaselineScore
            if (pl >= needL && ps >= needS) {
                level++
                levelBaselineLines = lines
                levelBaselineScore = score
                advancedAny = true
            } else {
                break
            }
        }
        if (!advancedAny) return false
        levelGravityElapsedMs = 0L
        board.fill(0)
        boardExploding.fill(false)
        boardPieceId.fill(0)
        nextPieceId = 0
        lastLockedPiece = null
        undoRewindSnapshot = null
        floodFillPicking = false
        rowRemovePickArm = RowRemovePickArm.NONE
        abortUndoSequence()
        antiGravEffectUntilWallClockMs = 0L
        antiGravIntervalMultiplier = 1f
        pendingLineClear = null
        pendingLineClearIsExplodingVfx = false
        pendingLineClearFromFloodFill = false
        pendingLineClearFromBoardClear = false
        lineClearAnimStartMs = 0L
        lineClearAnimEndMs = 0L
        locking = false
        lockAccumMs = 0L
        fallAccumMs = 0L
        freezeTicksUntilUptimeMs = SystemClock.uptimeMillis() + GameConfig.LEVEL_CELEBRATION_MS
        onSound(GameSoundEvent.LEVEL_UP)
        prefillBottomGarbageForLevelStart()
        spawn()
        return true
    }

    private fun merge() {
        val type = currentType ?: return
        val markExploding = currentPieceExploding
        val pieceId = ++nextPieceId
        val cellsPlaced = mutableListOf<Pair<Int, Int>>()
        for ((dr, dc) in pieceCells(type, currentRotation)) {
            val r = currentRow + dr
            val c = currentCol + dc
            if (r >= 0 && r < GameConfig.ROWS && c >= 0 && c < GameConfig.COLS) {
                val i = idx(r, c)
                board[i] = type.id
                boardExploding[i] = markExploding
                boardPieceId[i] = pieceId
                cellsPlaced.add(r to c)
            }
        }
        onSound(GameSoundEvent.LOCK)
        val plan = computeLineClearPlan()
        if (plan == null) {
            undoRewindSnapshot =
                UndoRewindSnapshot(
                    pieceType = type,
                    pieceExploding = markExploding,
                    nextType = nextType,
                    nextType2 = nextType2,
                    nextType3 = nextType3,
                    nextExploding = nextExploding,
                    nextExploding2 = nextExploding2,
                    nextExploding3 = nextExploding3,
                )
            lastLockedPiece = LastLockedPiece(pieceId, cellsPlaced.toList())
            if (!tryAdvanceLevelIfReady()) {
                spawn()
            }
            return
        }
        lastLockedPiece = null
        undoRewindSnapshot = null
        pendingLineClearFromFloodFill = false
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        currentType = null
        locking = false
        lockAccumMs = 0L
        fallAccumMs = 0L
        lineClearAnimStartMs = SystemClock.uptimeMillis()
        lineClearAnimEndMs =
            lineClearAnimStartMs +
            if (plan.deferForExplosionAnim) {
                GameConfig.EXPLODING_LINE_CLEAR_ANIM_MS
            } else {
                GameConfig.NORMAL_LINE_CLEAR_ANIM_MS
            }
    }

    private fun applyLineClear(plan: LineClearPlan) {
        removeRows(plan.rowsToRemove)
        if (plan.countsTowardStats) {
            score += plan.lineScore
            lines += plan.clearedCount
        }
    }

    private fun finalizePendingLineClear() {
        val plan = pendingLineClear ?: return
        val fromFlood = pendingLineClearFromFloodFill
        lastLockedPiece = null
        undoRewindSnapshot = null
        pendingLineClear = null
        pendingLineClearIsExplodingVfx = false
        pendingLineClearFromFloodFill = false
        pendingLineClearFromBoardClear = false
        lineClearAnimStartMs = 0L
        lineClearAnimEndMs = 0L
        applyLineClear(plan)
        if (versusMode && plan.countsTowardStats && plan.clearedCount >= 2) {
            onVersusAttackLines?.invoke(plan.clearedCount)
        }
        settleActivePieceDown()
        when {
            !plan.countsTowardStats -> onSound(GameSoundEvent.ROW_STRIP)
            plan.fullRowCount == 4 -> onSound(GameSoundEvent.TETRIS)
            else -> onSound(GameSoundEvent.LINE_CLEAR)
        }
        if (tryAdvanceLevelIfReady()) {
            tryFlushVersusGarbageQueue()
            return
        }
        if (fromFlood) {
            val next = computeLineClearPlan()
            if (next != null) {
                pendingLineClear = next
                pendingLineClearIsExplodingVfx = next.deferForExplosionAnim
                pendingLineClearFromFloodFill = true
                val now = SystemClock.uptimeMillis()
                lineClearAnimStartMs = now
                lineClearAnimEndMs =
                    now +
                        if (next.deferForExplosionAnim) {
                            GameConfig.EXPLODING_LINE_CLEAR_ANIM_MS
                        } else {
                            GameConfig.NORMAL_LINE_CLEAR_ANIM_MS
                        }
            }
            tryFlushVersusGarbageQueue()
            return
        }
        if (!plan.countsTowardStats) {
            val t = currentType
            if (t != null && !fits(t, currentRotation, currentRow, currentCol)) {
                isGameOver = true
                onSound(GameSoundEvent.GAME_OVER)
            }
            tryFlushVersusGarbageQueue()
            return
        }
        spawn()
        tryFlushVersusGarbageQueue()
    }

    private fun countFullRows(): Int {
        var n = 0
        for (r in 0 until GameConfig.ROWS) {
            var full = true
            for (c in 0 until GameConfig.COLS) {
                if (board[idx(r, c)] == 0) {
                    full = false
                    break
                }
            }
            if (full) n++
        }
        return n
    }

    private fun computeLineClearPlan(): LineClearPlan? {
        val fullRows = mutableListOf<Int>()
        for (r in 0 until GameConfig.ROWS) {
            var full = true
            for (c in 0 until GameConfig.COLS) {
                if (board[idx(r, c)] == 0) {
                    full = false
                    break
                }
            }
            if (full) fullRows.add(r)
        }
        if (fullRows.isEmpty()) return null

        val pieceIdsToExpand = mutableSetOf<Int>()
        for (r in fullRows) {
            for (c in 0 until GameConfig.COLS) {
                val i = idx(r, c)
                if (boardExploding[i]) {
                    val pid = boardPieceId[i]
                    if (pid != 0) pieceIdsToExpand.add(pid)
                }
            }
        }
        val rowsToRemove = fullRows.toMutableSet()
        if (pieceIdsToExpand.isNotEmpty()) {
            for (r in 0 until GameConfig.ROWS) {
                for (c in 0 until GameConfig.COLS) {
                    if (boardPieceId[idx(r, c)] in pieceIdsToExpand) {
                        rowsToRemove.add(r)
                        break
                    }
                }
            }
        }
        val cleared = rowsToRemove.size
        val lineScore =
            when (cleared) {
                1 -> 100 * level
                2 -> 300 * level
                3 -> 500 * level
                else -> 800 * level
            }
        return LineClearPlan(
            rowsToRemove = rowsToRemove,
            clearedCount = cleared,
            lineScore = lineScore,
            fullRowCount = fullRows.size,
            deferForExplosionAnim = pieceIdsToExpand.isNotEmpty(),
            countsTowardStats = true,
        )
    }

    private fun removeRows(rows: Set<Int>) {
        if (rows.isEmpty()) return
        var dest = GameConfig.ROWS - 1
        for (src in GameConfig.ROWS - 1 downTo 0) {
            if (!rows.contains(src)) {
                if (src != dest) {
                    for (c in 0 until GameConfig.COLS) {
                        val isrc = idx(src, c)
                        val idst = idx(dest, c)
                        board[idst] = board[isrc]
                        boardExploding[idst] = boardExploding[isrc]
                        boardPieceId[idst] = boardPieceId[isrc]
                    }
                }
                dest--
            }
        }
        while (dest >= 0) {
            for (c in 0 until GameConfig.COLS) {
                val i = idx(dest, c)
                board[i] = 0
                boardExploding[i] = false
                boardPieceId[i] = 0
            }
            dest--
        }
    }

    fun snapshot(): GameViewState {
        val now = SystemClock.uptimeMillis()
        val pending = pendingLineClear
        val animRows: IntArray
        val animProgress: Float
        val animIsExploding: Boolean
        if (pending != null) {
            animRows = pending.rowsToRemove.sorted().toIntArray()
            val animDuration = (lineClearAnimEndMs - lineClearAnimStartMs).coerceAtLeast(1L)
            animProgress =
                ((now - lineClearAnimStartMs).toFloat() / animDuration.toFloat()).coerceIn(0f, 1f)
            animIsExploding = pendingLineClearIsExplodingVfx
        } else if (versusGarbagePendingApply > 0) {
            val rc = versusGarbagePendingApply
            animRows = IntArray(rc) { GameConfig.ROWS - rc + it }
            val garbDur = (versusGarbageAnimEndMs - versusGarbageAnimStartMs).coerceAtLeast(1L)
            animProgress =
                ((now - versusGarbageAnimStartMs).toFloat() / garbDur.toFloat()).coerceIn(0f, 1f)
            animIsExploding = false
        } else {
            animRows = intArrayOf()
            animProgress = 0f
            animIsExploding = false
        }
        val wallNow = System.currentTimeMillis()
        val antiRemaining = (antiGravEffectUntilWallClockMs - wallNow).coerceAtLeast(0L)
        val antiActive = antiRemaining > 0L && antiGravIntervalMultiplier > 1.01f
        val slots =
            if (specialItemsMode) {
                val cdWall: (Long) -> Long = { untilWall ->
                    if (zeroSpecialItemRegen) 0L else (untilWall - wallNow).coerceAtLeast(0L)
                }
                listOf(
                    SpecialItemSlotState(
                        SpecialItemKind.ANTI_GRAVITY_LIGHT,
                        cdWall(antiGravLightCooldownUntilWallClockMs),
                    ),
                    SpecialItemSlotState(
                        SpecialItemKind.ANTI_GRAVITY_HEAVY,
                        cdWall(antiGravHeavyCooldownUntilWallClockMs),
                    ),
                    SpecialItemSlotState(
                        SpecialItemKind.UNDO_LAST_LOCK,
                        cdWall(undoLastLockCooldownUntilWallClockMs),
                    ),
                    SpecialItemSlotState(
                        SpecialItemKind.FLOOD_FILL,
                        cdWall(floodFillCooldownUntilWallClockMs),
                    ),
                    SpecialItemSlotState(
                        SpecialItemKind.REMOVE_BOTTOM_1_ROW,
                        cdWall(bottomStrip1CooldownUntilWallClockMs),
                    ),
                    SpecialItemSlotState(
                        SpecialItemKind.REMOVE_BOTTOM_4_ROWS,
                        cdWall(bottomStrip4CooldownUntilWallClockMs),
                    ),
                    SpecialItemSlotState(
                        SpecialItemKind.ROW_REMOVE_PICK_SINGLE,
                        cdWall(rowRemovePickSingleCooldownUntilWallClockMs),
                    ),
                    SpecialItemSlotState(
                        SpecialItemKind.ROW_REMOVE_PICK_BAND,
                        cdWall(rowRemovePickBandCooldownUntilWallClockMs),
                    ),
                    SpecialItemSlotState(
                        SpecialItemKind.CLEAR_BOARD,
                        cdWall(boardClearCooldownUntilWallClockMs),
                    ),
                )
            } else {
                emptyList()
            }
        val usPhase = undoSequencePhase
        val usDur = undoPhaseDurationMs(usPhase).coerceAtLeast(1L)
        val usProgress =
            if (usPhase == 0) {
                0f
            } else {
                ((now - undoPhaseStartMs).toFloat() / usDur.toFloat()).coerceIn(0f, 1f)
            }
        val usLockedOverlay =
            if (usPhase == 2) {
                undoPlaybackSave?.lockedCells ?: emptyList()
            } else {
                emptyList()
            }
        val usRewindType = if (usPhase == 3) undoRewindSnapshot?.pieceType else null
        val usRewindExpl = if (usPhase == 3) undoRewindSnapshot?.pieceExploding == true else false
        val undoAvail =
            lastLockedPiece != null &&
                undoRewindSnapshot != null &&
                usPhase == 0 &&
                pendingLineClear == null &&
                versusGarbagePendingApply == 0
        return GameViewState(
            board = board.copyOf(),
            boardExploding = boardExploding.copyOf(),
            currentType = currentType,
            currentPieceExploding = currentPieceExploding,
            currentRotation = currentRotation,
            currentRow = currentRow,
            currentCol = currentCol,
            upcomingThree = listOf(nextType, nextType2, nextType3),
            upcomingThreeExploding = listOf(nextExploding, nextExploding2, nextExploding3),
            score = score,
            lines = lines,
            level = level,
            levelProgressLines = lines - levelBaselineLines,
            levelGoalLines = GameConfig.levelLineGoal(level),
            levelProgressScore = score - levelBaselineScore,
            levelGoalScore = GameConfig.levelScoreGoal(level),
            gravityPercentOfInLevelMax = gravityPercentOfInLevelMax(),
            celebrationActive = now < freezeTicksUntilUptimeMs,
            isGameOver = isGameOver,
            isPaused = isPaused,
            lineClearAnimationRows = animRows,
            lineClearAnimationProgress = animProgress,
            lineClearAnimationIsExploding = animIsExploding,
            lineClearAnimationIsFullBoardClear = pendingLineClearFromBoardClear && pending != null,
            ghostRow = computeGhostRow(),
            specialItemsEnabled = specialItemsMode,
            specialItemSlots = slots,
            antiGravEffectActive = antiActive,
            antiGravEffectRemainingMs = antiRemaining,
            undoLastLockAvailable = undoAvail,
            undoSequencePhase = usPhase,
            undoSequenceProgress = usProgress,
            undoSequenceLockedOverlay = usLockedOverlay,
            undoSequenceRewindPieceType = usRewindType,
            undoSequenceRewindPieceExploding = usRewindExpl,
            floodFillPickingActive = floodFillPicking,
            rowRemovePickSingleArmed = rowRemovePickArm == RowRemovePickArm.SINGLE,
            rowRemovePickBandArmed = rowRemovePickArm == RowRemovePickArm.BAND,
        )
    }

    fun applySpecialItemCooldownDeadlines(d: SpecialItemCooldownDeadlines) {
        antiGravLightCooldownUntilWallClockMs = d.antiGravLightCooldownUntilWallMs
        antiGravHeavyCooldownUntilWallClockMs = d.antiGravHeavyCooldownUntilWallMs
        antiGravEffectUntilWallClockMs = d.antiGravEffectUntilWallMs
        undoLastLockCooldownUntilWallClockMs = d.undoLastLockCooldownUntilWallMs
        floodFillCooldownUntilWallClockMs = d.floodFillCooldownUntilWallMs
        rowRemovePickSingleCooldownUntilWallClockMs = d.rowRemovePickSingleCooldownUntilWallMs
        rowRemovePickBandCooldownUntilWallClockMs = d.rowRemovePickBandCooldownUntilWallMs
        bottomStrip1CooldownUntilWallClockMs = d.bottomStrip1CooldownUntilWallMs
        bottomStrip4CooldownUntilWallClockMs = d.bottomStrip4CooldownUntilWallMs
        boardClearCooldownUntilWallClockMs = d.boardClearCooldownUntilWallMs
    }

    fun exportSpecialItemCooldownDeadlines(): SpecialItemCooldownDeadlines =
        SpecialItemCooldownDeadlines(
            antiGravLightCooldownUntilWallMs = antiGravLightCooldownUntilWallClockMs,
            antiGravHeavyCooldownUntilWallMs = antiGravHeavyCooldownUntilWallClockMs,
            antiGravEffectUntilWallMs = antiGravEffectUntilWallClockMs,
            undoLastLockCooldownUntilWallMs = undoLastLockCooldownUntilWallClockMs,
            floodFillCooldownUntilWallMs = floodFillCooldownUntilWallClockMs,
            rowRemovePickSingleCooldownUntilWallMs = rowRemovePickSingleCooldownUntilWallClockMs,
            rowRemovePickBandCooldownUntilWallMs = rowRemovePickBandCooldownUntilWallClockMs,
            bottomStrip1CooldownUntilWallMs = bottomStrip1CooldownUntilWallClockMs,
            bottomStrip4CooldownUntilWallMs = bottomStrip4CooldownUntilWallClockMs,
            boardClearCooldownUntilWallMs = boardClearCooldownUntilWallClockMs,
        )
}
