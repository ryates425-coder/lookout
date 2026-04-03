package com.lookoutbelow.tetris.game

enum class TetrominoType(val id: Int) {
    I(1),
    O(2),
    T(3),
    S(4),
    Z(5),
    J(6),
    L(7),
    ;

    companion object {
        fun all(): List<TetrominoType> = entries
    }
}
