package com.lookoutbelow.tetris.game

object GameConfig {
    const val COLS = 10
    /** Includes hidden rows at top for spawning */
    const val ROWS = 22
    const val HIDDEN_ROWS = 2
    const val VISIBLE_ROWS = ROWS - HIDDEN_ROWS

    const val LOCK_DELAY_MS = 500L
    const val LINES_PER_LEVEL = 10

    fun gravityMs(level: Int): Long {
        val l = level.coerceIn(1, 20)
        val frames =
            when (l) {
                1 -> 48
                2 -> 43
                3 -> 38
                4 -> 33
                5 -> 28
                6 -> 23
                7 -> 18
                8 -> 13
                9 -> 8
                10 -> 6
                11 -> 5
                12 -> 5
                13 -> 5
                14 -> 4
                15 -> 4
                16 -> 4
                17 -> 3
                18 -> 3
                19 -> 3
                else -> 2
            }
        return (frames * 16.67).toLong()
    }
}
