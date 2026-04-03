package com.lookoutbelow.tetris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lookoutbelow.tetris.game.GameConfig
import com.lookoutbelow.tetris.game.GameViewState
import com.lookoutbelow.tetris.game.PieceShapes
import com.lookoutbelow.tetris.game.TetrominoType
import kotlin.math.min

private fun colorForBlockId(id: Int): Color =
    when (id) {
        TetrominoType.I.id -> Color(0xFF00FFFF)
        TetrominoType.O.id -> Color(0xFFFFFF00)
        TetrominoType.T.id -> Color(0xFFA020F0)
        TetrominoType.S.id -> Color(0xFF00FF00)
        TetrominoType.Z.id -> Color(0xFFFF0000)
        TetrominoType.J.id -> Color(0xFF0000FF)
        TetrominoType.L.id -> Color(0xFFFFA500)
        else -> Color(0xFF546E7A)
    }

@Composable
fun TetrisBoard(
    state: GameViewState,
    modifier: Modifier = Modifier,
) {
    val visibleRows = GameConfig.VISIBLE_ROWS
    val cols = GameConfig.COLS
    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(cols.toFloat() / visibleRows.toFloat()),
    ) {
        val cell = min(size.width / cols, size.height / visibleRows)
        val boardWidth = cell * cols
        val boardHeight = cell * visibleRows
        val ox = (size.width - boardWidth) / 2f
        val oy = (size.height - boardHeight) / 2f
        drawRoundRect(
            color = Color(0xFF0D1117),
            topLeft = Offset(ox, oy),
            size = Size(boardWidth, boardHeight),
            cornerRadius = CornerRadius(6.dp.toPx()),
        )
        fun drawCell(br: Int, bc: Int, color: Color) {
            if (br < GameConfig.HIDDEN_ROWS) return
            val vr = br - GameConfig.HIDDEN_ROWS
            val x = ox + bc * cell
            val y = oy + vr * cell
            val pad = cell * 0.08f
            drawRoundRect(
                color = color,
                topLeft = Offset(x + pad, y + pad),
                size = Size(cell - 2 * pad, cell - 2 * pad),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
        for (r in 0 until GameConfig.ROWS) {
            for (c in 0 until GameConfig.COLS) {
                val id = state.board[r * GameConfig.COLS + c]
                if (id != 0) {
                    drawCell(r, c, colorForBlockId(id))
                }
            }
        }
        val ct = state.currentType
        if (ct != null && !state.isGameOver) {
            for ((dr, dc) in PieceShapes.cells(ct, state.currentRotation)) {
                val r = state.currentRow + dr
                val c = state.currentCol + dc
                drawCell(r, c, colorForBlockId(ct.id).copy(alpha = 0.9f))
            }
        }
    }
}
