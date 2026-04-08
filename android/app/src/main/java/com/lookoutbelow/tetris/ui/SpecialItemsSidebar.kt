package com.lookoutbelow.tetris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lookoutbelow.tetris.game.GameViewState
import com.lookoutbelow.tetris.game.SpecialItemKind
import kotlin.math.max
import kotlin.math.min

private val sidebarBg = Color(0xFFF2F4F7)
private val sidebarBorder = Color(0xFFDDE1E8)

@Composable
fun SpecialItemsSidebar(
    state: GameViewState,
    enabled: Boolean,
    onUseSpecialItem: (stackIndexFromBottom: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.specialItemsEnabled) return
    Column(
            modifier =
            modifier
                .width(88.dp)
                .fillMaxHeight()
                .padding(start = 6.dp)
                .border(1.dp, sidebarBorder, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(sidebarBg, RoundedCornerShape(10.dp))
                .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.antiGravEffectActive) {
            val sec = (state.antiGravEffectRemainingMs + 999) / 1000
            Column(
                modifier = Modifier.padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Active",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${sec}s",
                    modifier =
                        Modifier
                            .padding(top = 3.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0277BD))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    style =
                        MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            lineHeight = 22.sp,
                        ),
                    textAlign = TextAlign.Center,
                )
            }
        }
        // Clear (8), Fill (3), row×1 (6), row band (7), −4 (5), −1 (4), Undo (2), 75% (1), 33% (0) top → bottom.
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .fillMaxHeight(),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            listOf(8, 3, 6, 7, 5, 4, 2, 1, 0).forEachIndexed { displayIdx, slotIndex ->
                if (displayIdx > 0) {
                    Spacer(Modifier.height(8.dp))
                }
                val slot = state.specialItemSlots[slotIndex]
                val onCooldown = slot.cooldownRemainingMs > 0L
                val floodPicking = state.floodFillPickingActive
                val floodSlot = slot.kind == SpecialItemKind.FLOOD_FILL
                val rowPickSingleArmed = state.rowRemovePickSingleArmed
                val rowPickBandArmed = state.rowRemovePickBandArmed
                val singleRowPickSlot = slot.kind == SpecialItemKind.ROW_REMOVE_PICK_SINGLE
                val bandRowPickSlot = slot.kind == SpecialItemKind.ROW_REMOVE_PICK_BAND
                val antiGravBlocked =
                    state.antiGravEffectActive &&
                        (
                            slot.kind == SpecialItemKind.ANTI_GRAVITY_LIGHT ||
                                slot.kind == SpecialItemKind.ANTI_GRAVITY_HEAVY
                        )
                val undoBlocked =
                    slot.kind == SpecialItemKind.UNDO_LAST_LOCK && !state.undoLastLockAvailable
                val canTap =
                    when {
                        !enabled || state.isGameOver || state.celebrationActive -> false
                        floodPicking && floodSlot -> true
                        rowPickSingleArmed && singleRowPickSlot -> true
                        rowPickBandArmed && bandRowPickSlot -> true
                        floodPicking || rowPickSingleArmed || rowPickBandArmed -> false
                        floodSlot && onCooldown -> false
                        singleRowPickSlot && onCooldown -> false
                        bandRowPickSlot && onCooldown -> false
                        antiGravBlocked || undoBlocked -> false
                        onCooldown -> false
                        else -> true
                    }
                Box(
                    modifier =
                        Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                enabled = canTap,
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                            ) { onUseSpecialItem(slotIndex) },
                ) {
                    SpecialItemSlotVisual(kind = slot.kind, modifier = Modifier.fillMaxSize())
                    if (onCooldown) {
                        Box(
                            modifier =
                                Modifier
                                    .matchParentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.42f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = formatSpecialItemCooldownMs(slot.cooldownRemainingMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier.padding(horizontal = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun SpecialItemKind.gravityReductionLabel(): String =
    when (this) {
        SpecialItemKind.ANTI_GRAVITY_LIGHT -> "33%"
        SpecialItemKind.ANTI_GRAVITY_HEAVY -> "75%"
        SpecialItemKind.UNDO_LAST_LOCK,
        SpecialItemKind.FLOOD_FILL,
        SpecialItemKind.REMOVE_BOTTOM_1_ROW,
        SpecialItemKind.REMOVE_BOTTOM_4_ROWS,
        SpecialItemKind.ROW_REMOVE_PICK_SINGLE,
        SpecialItemKind.ROW_REMOVE_PICK_BAND,
        SpecialItemKind.CLEAR_BOARD,
        -> ""
    }

/** Regen overlay: minutes + seconds (with hours when needed). */
private fun formatSpecialItemCooldownMs(ms: Long): String {
    val s = (ms + 999) / 1000
    if (s <= 0L) return "0s"
    val sec = (s % 60).toInt()
    val m = ((s % 3600) / 60).toInt()
    val h = (s / 3600).toInt()
    return when {
        h > 0 -> "${h}h ${m}m ${sec}s"
        m > 0 -> "${m}m ${sec}s"
        else -> "${sec}s"
    }
}

@Composable
private fun SpecialItemSlotVisual(
    kind: SpecialItemKind,
    modifier: Modifier = Modifier,
) {
    when (kind) {
        SpecialItemKind.UNDO_LAST_LOCK -> UndoLastLockItemButtonContent(modifier)
        SpecialItemKind.FLOOD_FILL -> FloodFillItemButtonContent(modifier)
        SpecialItemKind.ROW_REMOVE_PICK_SINGLE -> RowRemovePickSingleItemButtonContent(modifier)
        SpecialItemKind.ROW_REMOVE_PICK_BAND -> RowRemovePickBandItemButtonContent(modifier)
        SpecialItemKind.REMOVE_BOTTOM_1_ROW -> BottomStripRowsItemButtonContent(rowCount = 1, modifier)
        SpecialItemKind.REMOVE_BOTTOM_4_ROWS -> BottomStripRowsItemButtonContent(rowCount = 4, modifier)
        SpecialItemKind.CLEAR_BOARD -> BoardClearItemButtonContent(modifier)
        else ->
            AntiGravItemButtonContent(
                reductionLabel = kind.gravityReductionLabel(),
                modifier = modifier,
            )
    }
}

/** Shared anti-gravity artwork; [reductionLabel] is the gravity-reduction factor (e.g. 33% / 75%). */
@Composable
private fun AntiGravItemButtonContent(
    reductionLabel: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        AntiGravSharedIconCanvas(Modifier.fillMaxSize())
        Text(
            text = reductionLabel,
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun AntiGravSharedIconCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pad = min(w, h) * 0.08f
        drawRoundRect(
            color = Color(0xFF263238),
            topLeft = Offset(pad, pad),
            size = Size(w - 2 * pad, h - 2 * pad),
            cornerRadius = CornerRadius(w * 0.18f),
        )
        val blockCyan = Color(0xFF26C6DA)
        val blockHighlight = Color(0xFFB2EBF2)
        val streak = Color(0x6680DEEA)
        val cell = w * 0.095f
        val gap = cell * 0.18f
        val step = cell + gap
        // Mini “O” tetromino (2×2) — reads clearly as falling blocks.
        val ox = w * 0.5f - step * 0.5f
        val oy = h * 0.42f
        // Vertical motion streaks above the piece (falling cues).
        val streakXs = floatArrayOf(w * 0.28f, w * 0.42f, w * 0.58f, w * 0.72f)
        for (sx in streakXs) {
            drawLine(
                color = streak,
                start = Offset(sx, h * 0.2f),
                end = Offset(sx, oy - gap),
                strokeWidth = w * 0.028f,
            )
        }
        fun miniMino(left: Float, top: Float) {
            val rad = CornerRadius(cell * 0.22f)
            drawRoundRect(
                color = blockCyan,
                topLeft = Offset(left, top),
                size = Size(cell, cell),
                cornerRadius = rad,
            )
            drawRoundRect(
                color = blockHighlight.copy(alpha = 0.35f),
                topLeft = Offset(left + cell * 0.08f, top + cell * 0.08f),
                size = Size(cell * 0.35f, cell * 0.28f),
                cornerRadius = CornerRadius(cell * 0.12f),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.55f),
                topLeft = Offset(left, top),
                size = Size(cell, cell),
                cornerRadius = rad,
                style = Stroke(width = w * 0.018f),
            )
        }
        for (dr in 0..1) {
            for (dc in 0..1) {
                miniMino(ox + dc * step, oy + dr * step)
            }
        }
        // Faint “ghost” one step above = previous fall position.
        val ghostA = 0.22f
        for (dr in 0..1) {
            for (dc in 0..1) {
                val gl = ox + dc * step
                val gt = oy + dr * step - step * 0.85f
                drawRoundRect(
                    color = blockCyan.copy(alpha = ghostA),
                    topLeft = Offset(gl, gt),
                    size = Size(cell, cell),
                    cornerRadius = CornerRadius(cell * 0.22f),
                    style = Stroke(width = w * 0.016f),
                )
            }
        }
    }
}

@Composable
private fun BoardClearItemButtonContent(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = min(w, h) * 0.08f
            drawRoundRect(
                color = Color(0xFF263238),
                topLeft = Offset(pad, pad),
                size = Size(w - 2 * pad, h - 2 * pad),
                cornerRadius = CornerRadius(w * 0.18f),
            )
            val innerL = pad + w * 0.1f
            val innerT = pad + h * 0.1f
            val innerW = w - 2 * pad - w * 0.2f
            val innerH = h - 2 * pad - h * 0.28f
            val cols = 5
            val rows = 6
            val gx = innerW * 0.04f
            val gy = innerH * 0.04f
            val cw = (innerW - gx * (cols - 1)) / cols
            val ch = (innerH - gy * (rows - 1)) / rows
            val fill = Color(0xFFE57373)
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val alpha = 1f - (r * cols + c) * 0.025f
                    drawRoundRect(
                        color = fill.copy(alpha = alpha.coerceIn(0.55f, 1f)),
                        topLeft = Offset(innerL + c * (cw + gx), innerT + r * (ch + gy)),
                        size = Size(cw, ch),
                        cornerRadius = CornerRadius(min(cw, ch) * 0.2f),
                    )
                }
            }
        }
        Text(
            text = "ALL",
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun BottomStripRowsItemButtonContent(rowCount: Int, modifier: Modifier = Modifier) {
    val label = if (rowCount == 1) "−1" else "−4"
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = min(w, h) * 0.08f
            drawRoundRect(
                color = Color(0xFF263238),
                topLeft = Offset(pad, pad),
                size = Size(w - 2 * pad, h - 2 * pad),
                cornerRadius = CornerRadius(w * 0.18f),
            )
            val n = if (rowCount == 1) 1 else 4
            val rowH = (h - 2 * pad - pad * 0.5f) / (n + (n - 1).coerceAtLeast(0) * 0.25f + 1f)
            val gap = rowH * 0.28f
            val left = pad + w * 0.1f
            val barW = w - 2 * pad - w * 0.2f
            val totalStack = n * rowH + (n - 1).coerceAtLeast(0) * gap
            var y = h - pad - totalStack + rowH * 0.15f
            val stripeCol = Color(0xFFEF5350)
            repeat(n) { i ->
                drawRoundRect(
                    color = stripeCol.copy(alpha = 1f - i * 0.07f),
                    topLeft = Offset(left, y),
                    size = Size(barW, rowH.coerceAtLeast(4f)),
                    cornerRadius = CornerRadius(rowH * 0.22f),
                )
                y += rowH + gap
            }
        }
        Text(
            text = label,
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 10.sp,
                ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun rowRemovePickSharedSightAndLabel(
    modifier: Modifier,
    bandStripeCount: Int,
    bottomLabel: String,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = min(w, h) * 0.08f
            drawRoundRect(
                color = Color(0xFF263238),
                topLeft = Offset(pad, pad),
                size = Size(w - 2 * pad, h - 2 * pad),
                cornerRadius = CornerRadius(w * 0.18f),
            )
            val n = bandStripeCount
            val x0 = pad + w * 0.14f
            val bw = w - 2 * pad - w * 0.28f
            val gap = h * 0.016f
            val stackH = h * 0.4f
            val rowH = (stackH - gap * (n - 1).coerceAtLeast(0)) / n.coerceAtLeast(1)
            var y = h - pad - h * 0.11f - n * rowH - (n - 1).coerceAtLeast(0) * gap
            repeat(n) { i ->
                drawRoundRect(
                    color = Color(0xFFFFB74D).copy(alpha = 1f - i * 0.07f),
                    topLeft = Offset(x0, y),
                    size = Size(bw, rowH.coerceAtLeast(3f)),
                    cornerRadius = CornerRadius(rowH * 0.22f),
                )
                y += rowH + gap
            }
            val cx = w * 0.5f
            val cy = h * 0.26f
            val rr = min(w, h) * 0.065f
            drawCircle(color = Color(0xFF81D4FA), radius = rr, center = Offset(cx, cy))
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = rr,
                center = Offset(cx, cy),
                style = Stroke(width = max(2f, w * 0.028f)),
            )
        }
        Text(
            text = bottomLabel,
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 9.sp,
                ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 3.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun RowRemovePickSingleItemButtonContent(modifier: Modifier = Modifier) {
    rowRemovePickSharedSightAndLabel(modifier, bandStripeCount = 1, bottomLabel = "×1")
}

@Composable
private fun RowRemovePickBandItemButtonContent(modifier: Modifier = Modifier) {
    rowRemovePickSharedSightAndLabel(modifier, bandStripeCount = 4, bottomLabel = "1+3")
}

@Composable
private fun FloodFillItemButtonContent(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = min(w, h) * 0.08f
            drawRoundRect(
                color = Color(0xFF263238),
                topLeft = Offset(pad, pad),
                size = Size(w - 2 * pad, h - 2 * pad),
                cornerRadius = CornerRadius(w * 0.18f),
            )
            val fillCol = Color(0xFF66BB6A)
            val lip = Path().apply {
                moveTo(w * 0.32f, h * 0.38f)
                lineTo(w * 0.72f, h * 0.38f)
                lineTo(w * 0.68f, h * 0.62f)
                lineTo(w * 0.36f, h * 0.62f)
                close()
            }
            drawPath(lip, fillCol)
            drawPath(
                lip,
                Color.White.copy(alpha = 0.35f),
                style = Stroke(width = w * 0.04f),
            )
            drawLine(
                color = fillCol.copy(alpha = 0.9f),
                start = Offset(w * 0.5f, h * 0.28f),
                end = Offset(w * 0.5f, h * 0.42f),
                strokeWidth = w * 0.055f,
            )
        }
        Text(
            text = "Fill",
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 9.sp,
                ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun UndoLastLockItemButtonContent(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = min(w, h) * 0.08f
            drawRoundRect(
                color = Color(0xFF263238),
                topLeft = Offset(pad, pad),
                size = Size(w - 2 * pad, h - 2 * pad),
                cornerRadius = CornerRadius(w * 0.18f),
            )
            val arc =
                Path().apply {
                    moveTo(w * 0.72f, h * 0.68f)
                    quadraticTo(w * 0.72f, h * 0.38f, w * 0.48f, h * 0.28f)
                    quadraticTo(w * 0.28f, h * 0.22f, w * 0.22f, h * 0.42f)
                }
            drawPath(
                arc,
                color = Color(0xFFFFB74D),
                style = Stroke(width = w * 0.065f),
            )
            val tip =
                Path().apply {
                    moveTo(w * 0.22f, h * 0.42f)
                    lineTo(w * 0.16f, h * 0.36f)
                    lineTo(w * 0.14f, h * 0.48f)
                    close()
                }
            drawPath(tip, Color(0xFFFFB74D))
        }
        Text(
            text = "Undo",
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 9.sp,
                ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 3.dp, vertical = 1.dp),
        )
    }
}
