package com.lookoutbelow.tetris.game

import kotlin.math.max

enum class GameSoundEvent {
    MOVE,
    ROTATE,
    DROP,
    LOCK,
    LINE_CLEAR,
    TETRIS,
    GAME_OVER,
}

/** Read-only snapshot for rendering */
data class GameViewState(
    val board: IntArray,
    val currentType: TetrominoType?,
    val currentRotation: Int,
    val currentRow: Int,
    val currentCol: Int,
    val nextType: TetrominoType,
    val score: Int,
    val lines: Int,
    val level: Int,
    val isGameOver: Boolean,
    val isPaused: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as GameViewState
        if (!board.contentEquals(other.board)) return false
        if (currentType != other.currentType) return false
        if (currentRotation != other.currentRotation) return false
        if (currentRow != other.currentRow) return false
        if (currentCol != other.currentCol) return false
        if (nextType != other.nextType) return false
        if (score != other.score) return false
        if (lines != other.lines) return false
        if (level != other.level) return false
        if (isGameOver != other.isGameOver) return false
        if (isPaused != other.isPaused) return false
        return true
    }

    override fun hashCode(): Int {
        var result = board.contentHashCode()
        result = 31 * result + (currentType?.hashCode() ?: 0)
        result = 31 * result + currentRotation
        result = 31 * result + currentRow
        result = 31 * result + currentCol
        result = 31 * result + nextType.hashCode()
        result = 31 * result + score
        result = 31 * result + lines
        result = 31 * result + level
        result = 31 * result + isGameOver.hashCode()
        result = 31 * result + isPaused.hashCode()
        return result
    }
}

class GameEngine(
    seed: Long,
    private val onSound: (GameSoundEvent) -> Unit = {},
) {
    private var bag = BagRandomizer(seed)
    private val board = IntArray(GameConfig.ROWS * GameConfig.COLS) { 0 }

    private var currentType: TetrominoType? = null
    private var currentRotation = 0
    private var currentRow = 0
    private var currentCol = 0
    private var nextType: TetrominoType = bag.next()
    private var score = 0
    private var lines = 0
    private var level = 1
    private var isGameOver = false
    var isPaused = false
        private set

    private var fallAccumMs = 0L
    private var lockAccumMs = 0L
    private var locking = false

    init {
        spawn()
    }

    fun restart(seed: Long) {
        board.fill(0)
        bag = BagRandomizer(seed)
        score = 0
        lines = 0
        level = 1
        isGameOver = false
        isPaused = false
        fallAccumMs = 0L
        lockAccumMs = 0L
        locking = false
        nextType = bag.next()
        spawn()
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

    private fun spawn() {
        val t = nextType
        nextType = bag.next()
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

    fun tick(deltaMs: Long) {
        if (isGameOver || isPaused) return
        val type = currentType ?: return
        if (locking) {
            lockAccumMs += deltaMs
            if (lockAccumMs >= GameConfig.LOCK_DELAY_MS) {
                merge()
            }
            return
        }
        fallAccumMs += deltaMs
        val g = GameConfig.gravityMs(level)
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
        val type = currentType ?: return false
        if (fits(type, currentRotation, currentRow + 1, currentCol)) {
            currentRow++
            score += 1
            resetLockOnMove()
            onSound(GameSoundEvent.DROP)
            return true
        }
        return false
    }

    fun rotateCw(): Boolean {
        if (isGameOver || isPaused) return false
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

    private fun merge() {
        val type = currentType ?: return
        for ((dr, dc) in pieceCells(type, currentRotation)) {
            val r = currentRow + dr
            val c = currentCol + dc
            if (r >= 0 && r < GameConfig.ROWS && c >= 0 && c < GameConfig.COLS) {
                board[idx(r, c)] = type.id
            }
        }
        onSound(GameSoundEvent.LOCK)
        val cleared = clearLines()
        if (cleared == 4) onSound(GameSoundEvent.TETRIS)
        else if (cleared > 0) onSound(GameSoundEvent.LINE_CLEAR)
        spawn()
    }

    private fun clearLines(): Int {
        var cleared = 0
        var r = GameConfig.ROWS - 1
        while (r >= 0) {
            var full = true
            for (c in 0 until GameConfig.COLS) {
                if (board[idx(r, c)] == 0) {
                    full = false
                    break
                }
            }
            if (full) {
                cleared++
                for (rr in r downTo 1) {
                    for (c in 0 until GameConfig.COLS) {
                        board[idx(rr, c)] = board[idx(rr - 1, c)]
                    }
                }
                for (c in 0 until GameConfig.COLS) {
                    board[idx(0, c)] = 0
                }
            } else {
                r--
            }
        }
        if (cleared > 0) {
            val lineScore =
                when (cleared) {
                    1 -> 100 * level
                    2 -> 300 * level
                    3 -> 500 * level
                    else -> 800 * level
                }
            score += lineScore
            lines += cleared
            level = max(1, lines / GameConfig.LINES_PER_LEVEL + 1)
        }
        return cleared
    }

    fun snapshot(): GameViewState =
        GameViewState(
            board = board.copyOf(),
            currentType = currentType,
            currentRotation = currentRotation,
            currentRow = currentRow,
            currentCol = currentCol,
            nextType = nextType,
            score = score,
            lines = lines,
            level = level,
            isGameOver = isGameOver,
            isPaused = isPaused,
        )
}
