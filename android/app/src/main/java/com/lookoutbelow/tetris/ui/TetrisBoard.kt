package com.lookoutbelow.tetris.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.lookoutbelow.tetris.game.GameConfig
import com.lookoutbelow.tetris.game.GameViewState
import com.lookoutbelow.tetris.game.PieceShapes
import com.lookoutbelow.tetris.game.TetrominoType
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.PI

private fun computeExteriorEmptyMask(board: IntArray): BooleanArray {
    val rows = GameConfig.ROWS
    val cols = GameConfig.COLS
    fun idx(r: Int, c: Int) = r * cols + c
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
        for ((nr, nc) in listOf(r - 1 to c, r + 1 to c, r to c - 1, r to c + 1)) {
            if (nr !in 0 until rows || nc !in 0 until cols) continue
            val ni = idx(nr, nc)
            if (board[ni] != 0 || exterior[ni]) continue
            exterior[ni] = true
            q.add(nr to nc)
        }
    }
    return exterior
}

/** Encapsulated empty cavities only (not 4-connected to row 0 through empty cells). */
private fun computeEncapsulatedEmptyRegionLabels(board: IntArray): IntArray {
    val exterior = computeExteriorEmptyMask(board)
    val rows = GameConfig.ROWS
    val cols = GameConfig.COLS
    fun idx(r: Int, c: Int) = r * cols + c
    val labels = IntArray(board.size) { -1 }
    var nextRegion = 0
    val q = ArrayDeque<Pair<Int, Int>>()
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val i = idx(r, c)
            if (board[i] != 0 || exterior[i] || labels[i] != -1) continue
            val rid = nextRegion++
            q.clear()
            q.add(r to c)
            labels[i] = rid
            while (q.isNotEmpty()) {
                val (cr, cc) = q.removeFirst()
                for ((nr, nc) in listOf(cr - 1 to cc, cr + 1 to cc, cr to cc - 1, cr to cc + 1)) {
                    if (nr !in 0 until rows || nc !in 0 until cols) continue
                    val ni = idx(nr, nc)
                    if (board[ni] != 0 || exterior[ni] || labels[ni] != -1) continue
                    labels[ni] = rid
                    q.add(nr to nc)
                }
            }
        }
    }
    return labels
}

private val floodRegionColors =
    listOf(
        Color(0xFF26C6DA),
        Color(0xFF7E57C2),
        Color(0xFFFFB74D),
        Color(0xFF66BB6A),
        Color(0xFF42A5F5),
        Color(0xFFEC407A),
    )

private fun floodRegionBaseColor(regionId: Int): Color =
    floodRegionColors[regionId % floodRegionColors.size]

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
    showGhostPiece: Boolean = false,
    onFloodFillCell: ((Int, Int) -> Unit)? = null,
    onRowRemovePickCell: ((Int, Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val pulse =
        rememberInfiniteTransition(label = "exploding").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(520),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "explodingPulse",
        )
    val visibleRows = GameConfig.VISIBLE_ROWS
    val cols = GameConfig.COLS
    BoxWithConstraints(modifier = modifier) {
        val colW = maxWidth / cols
        val rowH = maxHeight / visibleRows
        val cellDp = minOf(colW, rowH)
        val boardWidth = cellDp * cols
        val boardHeight = cellDp * visibleRows
        val fillCbState = rememberUpdatedState(onFloodFillCell)
        val rowPickCbState = rememberUpdatedState(onRowRemovePickCell)
        val boardCbState = rememberUpdatedState(state.board)
        val floodPickingState = rememberUpdatedState(state.floodFillPickingActive)
        val rowPickPickingState =
            rememberUpdatedState(
                state.rowRemovePickSingleArmed || state.rowRemovePickBandArmed,
            )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .width(boardWidth)
                .height(boardHeight),
        ) {
            Canvas(Modifier.fillMaxSize()) {
            val cell = min(size.width / cols, size.height / visibleRows)
            val boardW = cell * cols
            val boardH = cell * visibleRows
            val ox = (size.width - boardW) / 2f
            val oy = (size.height - boardH) / 2f
            drawRoundRect(
                color = Color(0xFF0D1117),
                topLeft = Offset(ox, oy),
                size = Size(boardW, boardH),
                cornerRadius = CornerRadius(6.dp.toPx()),
            )
            val pulseF = pulse.value
            val edgeCol = Color(0xFFFFF59D)
            val clearAnimRows = state.lineClearAnimationRows.toSet()
            val clearProgress = state.lineClearAnimationProgress
            val clearIsExploding = state.lineClearAnimationIsExploding
            val fullBoardWipe = state.lineClearAnimationIsFullBoardClear

            fun cellClearProgressForRow(br: Int): Float {
                if (!fullBoardWipe || !clearAnimRows.contains(br)) return clearProgress
                val vis =
                    (br - GameConfig.HIDDEN_ROWS).coerceIn(0, GameConfig.VISIBLE_ROWS - 1)
                val stagger = (vis.toFloat() / GameConfig.VISIBLE_ROWS.toFloat()) * 0.62f
                val denom = (1f - 0.62f).coerceAtLeast(0.28f)
                return ((clearProgress - stagger) / denom).coerceIn(0f, 1f)
            }

            fun drawCell(
                br: Int,
                bc: Int,
                color: Color,
                exploding: Boolean = false,
                yOffsetPx: Float = 0f,
            ) {
                if (br < GameConfig.HIDDEN_ROWS) return
                val vr = br - GameConfig.HIDDEN_ROWS
                val cp = cellClearProgressForRow(br)
                val inClearAnim = clearAnimRows.contains(br) && cp > 0f
                val inExplodingClearAnim = inClearAnim && clearIsExploding
                val inNormalClearAnim = inClearAnim && !clearIsExploding
                val shakeX =
                    if (inExplodingClearAnim) {
                        sin((cp * 30f + br + bc) * PI.toFloat()) * cell * 0.085f * cp
                    } else {
                        0f
                    }
                val x = ox + bc * cell + shakeX
                val y = oy + vr * cell + yOffsetPx
                val pad = cell * 0.08f
                val tl = Offset(x + pad, y + pad)
                val sz = Size(cell - 2 * pad, cell - 2 * pad)
                val rad = CornerRadius(3.dp.toPx())
                val fillColor =
                    when {
                        inExplodingClearAnim ->
                            color.copy(
                                alpha =
                                    (color.alpha * (1f - cp * 0.55f)).coerceIn(0.28f, color.alpha),
                            )
                        inNormalClearAnim -> {
                            val flash = 0.45f + 0.55f * sin(cp * PI.toFloat() * 9f)
                            val t = cp * flash * 0.82f
                            Color(
                                red = min(1f, color.red + (1f - color.red) * t),
                                green = min(1f, color.green + (1f - color.green) * t),
                                blue = min(1f, color.blue + (1f - color.blue) * t),
                                alpha = color.alpha,
                            )
                        }
                        else -> color
                    }
                drawRoundRect(
                    color = fillColor,
                    topLeft = tl,
                    size = sz,
                    cornerRadius = rad,
                )
                if (inNormalClearAnim) {
                    val gloss =
                        (0.38f + 0.5f * sin(cp * PI.toFloat() * 14f)).coerceIn(0.18f, 0.88f) *
                            cp *
                            0.72f
                    drawRoundRect(
                        color = Color.White.copy(alpha = gloss.coerceIn(0f, 0.78f)),
                        topLeft = tl,
                        size = sz,
                        cornerRadius = rad,
                    )
                    val rim = 0.42f + 0.48f * sin(cp * PI.toFloat() * 11f)
                    drawRoundRect(
                        color = Color(0.75f, 0.95f, 1f, rim * cp * 0.62f),
                        topLeft = tl,
                        size = sz,
                        cornerRadius = rad,
                        style = Stroke(width = max(2f, cell * 0.075f)),
                    )
                }
                if (exploding) {
                    val a = 0.42f + 0.58f * pulseF
                    drawRoundRect(
                        color = edgeCol.copy(alpha = a),
                        topLeft = tl,
                        size = sz,
                        cornerRadius = rad,
                        style = Stroke(width = max(2f, cell * 0.11f)),
                    )
                }
            }

            fun drawGhostCell(
                br: Int,
                bc: Int,
                base: Color,
                exploding: Boolean,
                yOffsetPx: Float = 0f,
            ) {
                if (br < GameConfig.HIDDEN_ROWS) return
                val vr = br - GameConfig.HIDDEN_ROWS
                val x = ox + bc * cell
                val y = oy + vr * cell + yOffsetPx
                val pad = cell * 0.08f
                val tl = Offset(x + pad, y + pad)
                val sz = Size(cell - 2 * pad, cell - 2 * pad)
                val rad = CornerRadius(3.dp.toPx())
                drawRoundRect(
                    color = base.copy(alpha = 0.22f),
                    topLeft = tl,
                    size = sz,
                    cornerRadius = rad,
                )
                val strokeA = if (exploding) 0.35f + 0.45f * pulseF else 0.72f
                drawRoundRect(
                    color = base.copy(alpha = strokeA),
                    topLeft = tl,
                    size = sz,
                    cornerRadius = rad,
                    style = Stroke(width = max(1.5f, cell * 0.07f)),
                )
            }
            if (state.floodFillPickingActive) {
                val regionOf = computeEncapsulatedEmptyRegionLabels(state.board)
                val glow = 0.2f + 0.1f * pulseF
                for (br in GameConfig.HIDDEN_ROWS until GameConfig.ROWS) {
                    for (bc in 0 until GameConfig.COLS) {
                        val i = br * GameConfig.COLS + bc
                        if (state.board[i] != 0) continue
                        val rid = regionOf[i]
                        if (rid < 0) continue
                        val vr = br - GameConfig.HIDDEN_ROWS
                        val x = ox + bc * cell
                        val y = oy + vr * cell
                        val pad = cell * 0.08f
                        val tl = Offset(x + pad, y + pad)
                        val sz = Size(cell - 2 * pad, cell - 2 * pad)
                        val rad = CornerRadius(3.dp.toPx())
                        val base = floodRegionBaseColor(rid)
                        drawRoundRect(
                            color = base.copy(alpha = glow),
                            topLeft = tl,
                            size = sz,
                            cornerRadius = rad,
                        )
                        drawRoundRect(
                            color = base.copy(alpha = 0.5f + 0.15f * pulseF),
                            topLeft = tl,
                            size = sz,
                            cornerRadius = rad,
                            style = Stroke(width = max(1.5f, cell * 0.06f)),
                        )
                    }
                }
            }
            if (state.rowRemovePickSingleArmed || state.rowRemovePickBandArmed) {
                val glow = 0.12f + 0.12f * pulseF
                val strokeA = 0.38f + 0.2f * pulseF
                for (br in GameConfig.HIDDEN_ROWS until GameConfig.ROWS) {
                    for (bc in 0 until GameConfig.COLS) {
                        val i = br * GameConfig.COLS + bc
                        if (state.board[i] == 0) continue
                        val vr = br - GameConfig.HIDDEN_ROWS
                        val x = ox + bc * cell
                        val y = oy + vr * cell
                        val pad = cell * 0.08f
                        val tl = Offset(x + pad, y + pad)
                        val sz = Size(cell - 2 * pad, cell - 2 * pad)
                        val rad = CornerRadius(3.dp.toPx())
                        val base = Color(0xFFFFB74D)
                        drawRoundRect(
                            color = base.copy(alpha = glow),
                            topLeft = tl,
                            size = sz,
                            cornerRadius = rad,
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = strokeA),
                            topLeft = tl,
                            size = sz,
                            cornerRadius = rad,
                            style = Stroke(width = max(1.5f, cell * 0.06f)),
                        )
                    }
                }
            }
            for (r in 0 until GameConfig.ROWS) {
                for (c in 0 until GameConfig.COLS) {
                    val id = state.board[r * GameConfig.COLS + c]
                    if (id != 0) {
                        val ex =
                            state.boardExploding.getOrNull(r * GameConfig.COLS + c) == true
                        drawCell(r, c, colorForBlockId(id), exploding = ex)
                    }
                }
            }
            val usp = state.undoSequencePhase
            val prog = state.undoSequenceProgress
            val exitLiftPx = prog * GameConfig.UNDO_SEQ_EXIT_ROW_UNITS * cell
            val lockedOverlay = state.undoSequenceLockedOverlay
            if (lockedOverlay.isNotEmpty() && usp == 2) {
                for (ac in lockedOverlay) {
                    val bc = colorForBlockId(ac.typeId)
                    drawCell(
                        ac.row,
                        ac.col,
                        bc,
                        exploding = ac.exploding,
                        yOffsetPx = -exitLiftPx,
                    )
                }
            }
            if (usp == 3) {
                val rt = state.undoSequenceRewindPieceType
                if (rt != null) {
                    val enterLiftPx = (1f - prog) * GameConfig.UNDO_SEQ_ENTER_LIFT_ROWS * cell
                    val base = colorForBlockId(rt.id)
                    val cx = state.undoSequenceRewindPieceExploding
                    for ((dr, dc) in PieceShapes.cells(rt, 0)) {
                        val r = dr
                        val c = 3 + dc
                        drawCell(
                            r,
                            c,
                            base.copy(alpha = 0.9f),
                            exploding = cx,
                            yOffsetPx = -enterLiftPx,
                        )
                    }
                }
            }
            if (clearProgress > 0f && clearAnimRows.isNotEmpty()) {
                if (clearIsExploding) {
                    val flashAlpha =
                        (0.38f + 0.42f * sin(clearProgress * PI.toFloat() * 11f)).coerceIn(0.12f, 0.8f) *
                            (0.35f + 0.65f * clearProgress)
                    for (br in clearAnimRows) {
                        if (br < GameConfig.HIDDEN_ROWS) continue
                        val vr = br - GameConfig.HIDDEN_ROWS
                        drawRoundRect(
                            color = Color(1f, 0.38f, 0.1f, flashAlpha * 0.45f),
                            topLeft = Offset(ox, oy + vr * cell),
                            size = Size(boardW, cell),
                            cornerRadius = CornerRadius(5.dp.toPx()),
                        )
                        drawRoundRect(
                            color = Color(1f, 0.92f, 0.75f, flashAlpha * 0.55f),
                            topLeft = Offset(ox, oy + vr * cell),
                            size = Size(boardW, cell),
                            cornerRadius = CornerRadius(5.dp.toPx()),
                            style = Stroke(width = max(2f, cell * 0.05f)),
                        )
                    }
                } else {
                    val band =
                        (0.42f + 0.58f * sin(clearProgress * PI.toFloat() * 11f)).coerceIn(0.25f, 0.92f) *
                            (0.55f + 0.55f * clearProgress)
                    for (br in clearAnimRows) {
                        if (br < GameConfig.HIDDEN_ROWS) continue
                        val vr = br - GameConfig.HIDDEN_ROWS
                        drawRoundRect(
                            color = Color(0.72f, 0.88f, 1f, band * 0.62f),
                            topLeft = Offset(ox, oy + vr * cell),
                            size = Size(boardW, cell),
                            cornerRadius = CornerRadius(5.dp.toPx()),
                        )
                        drawRoundRect(
                            color = Color(0.4f, 0.75f, 1f, band * 0.35f),
                            topLeft = Offset(ox, oy + vr * cell),
                            size = Size(boardW, cell),
                            cornerRadius = CornerRadius(5.dp.toPx()),
                        )
                        drawRoundRect(
                            color = Color(1f, 1f, 1f, band * 0.58f),
                            topLeft = Offset(ox, oy + vr * cell),
                            size = Size(boardW, cell),
                            cornerRadius = CornerRadius(5.dp.toPx()),
                            style = Stroke(width = max(2.2f, cell * 0.065f)),
                        )
                    }
                }
            }
            if (fullBoardWipe && clearProgress > 0f) {
                val p = clearProgress.coerceIn(0f, 1f)
                val sweepH = boardH * p
                val pulse = 0.35f + 0.4f * sin(p * PI.toFloat() * 6f)
                drawRoundRect(
                    color = Color(0xFFE1F5FE).copy(alpha = 0.1f + 0.2f * p),
                    topLeft = Offset(ox, oy),
                    size = Size(boardW, sweepH),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                )
                val bandH = min(cell * 1.15f, sweepH)
                if (bandH > 2f && sweepH > 4f) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = (0.22f + 0.38f * pulse) * p),
                        topLeft = Offset(ox, oy + sweepH - bandH),
                        size = Size(boardW, bandH),
                        cornerRadius = CornerRadius(5.dp.toPx()),
                    )
                    drawRoundRect(
                        color = Color(0.8f, 0.95f, 1f, 0.48f * p),
                        topLeft = Offset(ox, oy + sweepH - bandH),
                        size = Size(boardW, bandH),
                        cornerRadius = CornerRadius(5.dp.toPx()),
                        style = Stroke(width = max(2.5f, cell * 0.08f)),
                    )
                }
            }
            val ct = state.currentType
            if (ct != null && !state.isGameOver) {
                val base = colorForBlockId(ct.id)
                val cx = state.currentPieceExploding
                val undoSeqY = if (usp == 1) -exitLiftPx else 0f
                val showGhost = showGhostPiece && usp == 0
                if (showGhost && state.ghostRow != state.currentRow) {
                    for ((dr, dc) in PieceShapes.cells(ct, state.currentRotation)) {
                        val r = state.ghostRow + dr
                        val c = state.currentCol + dc
                        drawGhostCell(r, c, base, exploding = cx, yOffsetPx = undoSeqY)
                    }
                }
                for ((dr, dc) in PieceShapes.cells(ct, state.currentRotation)) {
                    val r = state.currentRow + dr
                    val c = state.currentCol + dc
                    drawCell(
                        r,
                        c,
                        base.copy(alpha = 0.9f),
                        exploding = cx,
                        yOffsetPx = undoSeqY,
                    )
                }
            }
            }
            val rowRemovePick =
                state.rowRemovePickSingleArmed || state.rowRemovePickBandArmed
            val boardPickActive =
                (state.floodFillPickingActive && onFloodFillCell != null) ||
                    (rowRemovePick && onRowRemovePickCell != null)
            if (boardPickActive) {
                Spacer(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(
                            state.floodFillPickingActive,
                            state.rowRemovePickSingleArmed,
                            state.rowRemovePickBandArmed,
                        ) {
                            detectTapGestures { offset ->
                                val cellPx = min(size.width / cols, size.height / visibleRows)
                                val boardW = cellPx * cols
                                val boardH = cellPx * visibleRows
                                val ox = (size.width - boardW) / 2f
                                val oy = (size.height - boardH) / 2f
                                val bc = ((offset.x - ox) / cellPx).toInt()
                                val br =
                                    ((offset.y - oy) / cellPx).toInt() + GameConfig.HIDDEN_ROWS
                                if (bc !in 0 until GameConfig.COLS || br !in 0 until GameConfig.ROWS) {
                                    return@detectTapGestures
                                }
                                if (floodPickingState.value) {
                                    fillCbState.value?.invoke(br, bc)
                                } else if (rowPickPickingState.value) {
                                    val b = boardCbState.value
                                    val ix = br * GameConfig.COLS + bc
                                    if (ix in b.indices && b[ix] != 0) {
                                        rowPickCbState.value?.invoke(br, bc)
                                    }
                                }
                            }
                        },
                )
            }
        }
    }
}
