package com.lookoutbelow.tetris.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.lookoutbelow.tetris.game.PieceShapes
import com.lookoutbelow.tetris.game.TetrominoType
import kotlin.math.max
import kotlin.math.min

private fun previewColor(id: Int): Color =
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
fun NextPiecesPreview(
    upcoming: List<TetrominoType>,
    upcomingExploding: List<Boolean> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val pulse =
        rememberInfiniteTransition(label = "nextExploding").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(520),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "nextPulse",
        )
    Row(
        modifier = modifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Next",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(end = 4.dp),
        )
        upcoming.take(3).forEachIndexed { i, type ->
            MiniPiecePreview(
                type = type,
                exploding = upcomingExploding.getOrElse(i) { false },
                pulse = pulse.value,
            )
        }
    }
}

@Composable
private fun MiniPiecePreview(
    type: TetrominoType,
    exploding: Boolean,
    pulse: Float,
    modifier: Modifier = Modifier,
) {
    val cells = remember(type) { PieceShapes.cells(type, 0) }
    Canvas(
        modifier =
            modifier
                .size(52.dp, 40.dp),
    ) {
        if (cells.isEmpty()) return@Canvas
        val minR = cells.minOf { it.first }
        val maxR = cells.maxOf { it.first }
        val minC = cells.minOf { it.second }
        val maxC = cells.maxOf { it.second }
        val gh = maxR - minR + 1
        val gw = maxC - minC + 1
        val grid = max(gh, gw).coerceAtLeast(1)
        val cell = min(size.width, size.height) / grid
        val pw = gw * cell
        val ph = gh * cell
        val ox = (size.width - pw) / 2f
        val oy = (size.height - ph) / 2f
        val col = previewColor(type.id)
        val edge = Color(0xFFFFF59D)
        val pad = cell * 0.1f
        for ((dr, dc) in cells) {
            val rr = dr - minR
            val cc = dc - minC
            val x = ox + cc * cell
            val y = oy + rr * cell
            val tl = Offset(x + pad, y + pad)
            val sz = Size(cell - 2 * pad, cell - 2 * pad)
            val cr = CornerRadius(cell * 0.15f)
            drawRoundRect(
                color = col.copy(alpha = 0.92f),
                topLeft = tl,
                size = sz,
                cornerRadius = cr,
            )
            if (exploding) {
                val a = 0.42f + 0.58f * pulse
                drawRoundRect(
                    color = edge.copy(alpha = a),
                    topLeft = tl,
                    size = sz,
                    cornerRadius = cr,
                    style = Stroke(width = max(1.8f, cell * 0.14f)),
                )
            }
        }
    }
}
