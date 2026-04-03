package com.lookoutbelow.tetris.game

/**
 * 4x4 matrices per rotation, 1 = block. pieceRow/pieceCol is top-left of the 4x4 box.
 */
object PieceShapes {
    private val I = arrayOf(
        arrayOf(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(1, 1, 1, 1),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 0, 1, 0),
            intArrayOf(0, 0, 1, 0),
            intArrayOf(0, 0, 1, 0),
            intArrayOf(0, 0, 1, 0),
        ),
        arrayOf(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(1, 1, 1, 1),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
        ),
    )

    private val O = Array(4) {
        arrayOf(
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        )
    }

    private val T = arrayOf(
        arrayOf(
            intArrayOf(0, 1, 0, 0),
            intArrayOf(1, 1, 1, 0),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(1, 1, 1, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 1, 0, 0),
            intArrayOf(1, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
    )

    private val S = arrayOf(
        arrayOf(
            intArrayOf(0, 1, 1, 0),
            intArrayOf(1, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 0, 1, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 1, 1, 0),
            intArrayOf(1, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(1, 0, 0, 0),
            intArrayOf(1, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
    )

    private val Z = arrayOf(
        arrayOf(
            intArrayOf(1, 1, 0, 0),
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 0, 1, 0),
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(1, 1, 0, 0),
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 1, 0, 0),
            intArrayOf(1, 1, 0, 0),
            intArrayOf(1, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
    )

    private val J = arrayOf(
        arrayOf(
            intArrayOf(1, 0, 0, 0),
            intArrayOf(1, 1, 1, 0),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(1, 1, 1, 0),
            intArrayOf(0, 0, 1, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(1, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
    )

    private val L = arrayOf(
        arrayOf(
            intArrayOf(0, 0, 1, 0),
            intArrayOf(1, 1, 1, 0),
            intArrayOf(0, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 1, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(0, 0, 0, 0),
            intArrayOf(1, 1, 1, 0),
            intArrayOf(1, 0, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
        arrayOf(
            intArrayOf(1, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 1, 0, 0),
            intArrayOf(0, 0, 0, 0),
        ),
    )

    private val byType =
        mapOf(
            TetrominoType.I to I,
            TetrominoType.O to O,
            TetrominoType.T to T,
            TetrominoType.S to S,
            TetrominoType.Z to Z,
            TetrominoType.J to J,
            TetrominoType.L to L,
        )

    fun rotationCount(type: TetrominoType): Int = byType[type]?.size ?: 4

    fun cells(type: TetrominoType, rotation: Int): List<Pair<Int, Int>> {
        val mats = byType[type] ?: return emptyList()
        val r = rotation % mats.size
        val m = mats[r]
        val out = ArrayList<Pair<Int, Int>>(4)
        for (rr in 0 until 4) {
            for (cc in 0 until 4) {
                if (m[rr][cc] != 0) out.add(rr to cc)
            }
        }
        return out
    }
}
