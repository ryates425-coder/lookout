package com.lookoutbelow.tetris.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange

fun Modifier.tetrisPlayfieldGestures(
    vm: GameViewModel,
    gesturesEnabled: Boolean,
    stepPx: Float,
): Modifier =
    if (!gesturesEnabled) {
        this
    } else {
        pointerInput(vm, gesturesEnabled, stepPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var accX = 0f
                var accY = 0f
                var didHorizontalMove = false
                var didSoftDrop = false
                val finished =
                    drag(down.id) { change ->
                        val p = change.positionChange()
                        accX += p.x
                        accY += p.y
                        if (kotlin.math.abs(accX) > kotlin.math.abs(accY) && kotlin.math.abs(accX) > 8f) {
                            while (accX > stepPx) {
                                vm.moveRight()
                                accX -= stepPx
                                didHorizontalMove = true
                            }
                            while (accX < -stepPx) {
                                vm.moveLeft()
                                accX += stepPx
                                didHorizontalMove = true
                            }
                        } else if (accY > kotlin.math.abs(accX) && accY > 8f) {
                            while (accY > stepPx) {
                                vm.softDrop()
                                accY -= stepPx
                                didSoftDrop = true
                            }
                        }
                        change.consume()
                    }
                if (!finished) return@awaitEachGesture
                val hard =
                    accY < -70f && kotlin.math.abs(accY) > kotlin.math.abs(accX) * 1.15f
                val tap =
                    kotlin.math.abs(accX) < 18f &&
                        kotlin.math.abs(accY) < 18f &&
                        !didHorizontalMove &&
                        !didSoftDrop
                when {
                    hard && !didHorizontalMove -> vm.hardDrop()
                    tap -> vm.rotate()
                }
            }
        }
    }
