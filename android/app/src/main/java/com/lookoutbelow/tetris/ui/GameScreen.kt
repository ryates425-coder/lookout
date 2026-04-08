package com.lookoutbelow.tetris.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController

private fun NavController.popFromVersusToLanding() {
    if (!popBackStack("landing", inclusive = false)) {
        popBackStack()
    }
}

@Composable
fun GameScreen(
    nav: NavController,
    vm: GameViewModel,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val showGhost by vm.showGhostPiece.collectAsStateWithLifecycle()
    val localEnd by vm.localVersusResult.collectAsStateWithLifecycle()
    val remoteEnd by VersusSignals.result.collectAsStateWithLifecycle()
    val versusCountdown by vm.versusCountdown.collectAsStateWithLifecycle()
    val versusPauseWeInitiated by vm.versusPauseInitiatedByLocal.collectAsStateWithLifecycle()
    // If we already recorded that we topped out, keep "You lost" even when the peer later sends
    // `eliminated` (they may top out after we did). Remote wins only when we did not locally lose.
    val outcome =
        when {
            localEnd == VersusUiResult.YOU_LOSE -> VersusUiResult.YOU_LOSE
            remoteEnd != VersusUiResult.NONE -> remoteEnd
            else -> localEnd
        }

    var showVersusExitConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (vm.isSinglePlayer) {
            vm.persistSinglePlayerLevelOnExit()
            nav.popBackStack()
            return@BackHandler
        }
        if (outcome != VersusUiResult.NONE) {
            vm.persistSinglePlayerLevelOnExit()
            nav.popFromVersusToLanding()
            return@BackHandler
        }
        if (showVersusExitConfirm) {
            showVersusExitConfirm = false
        } else {
            showVersusExitConfirm = true
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Text("Score ${state.score}", style = MaterialTheme.typography.titleMedium)
            Text("Lines ${state.lines}", style = MaterialTheme.typography.titleMedium)
            if (vm.isSinglePlayer) {
                Text("Lv ${state.level}", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (vm.isSinglePlayer) {
            Text(
                "Level goals: ${state.levelProgressLines}/${state.levelGoalLines} lines · " +
                    "${state.levelProgressScore}/${state.levelGoalScore} score",
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                "Ramp progress: ${state.gravityPercentOfInLevelMax}% (time or goal units; >100 possible)",
                style = MaterialTheme.typography.labelMedium,
            )
        }
        NextPiecesPreview(
            upcoming = state.upcomingThree,
            upcomingExploding = state.upcomingThreeExploding,
        )
        if (!vm.isSinglePlayer) {
            Text("Head‑to‑head — same piece order", style = MaterialTheme.typography.labelMedium)
        }
        Text(
            "Tap board: rotate · Drag left/right: move · Drag down slowly: soft drop · Swipe up: hard drop",
            style = MaterialTheme.typography.labelSmall,
        )
        Spacer(Modifier.height(4.dp))
        val density = LocalDensity.current
        val stepPx = with(density) { 28.dp.toPx() }
        val gesturesOn = !state.isPaused && !state.isGameOver && !state.celebrationActive
        val rowRemovePicking =
            state.rowRemovePickSingleArmed || state.rowRemovePickBandArmed
        val playfieldGesturesOn =
            gesturesOn && !state.floodFillPickingActive && !rowRemovePicking
        val sidebarEnabled =
            !state.isGameOver &&
                !state.celebrationActive &&
                (!state.isPaused || state.floodFillPickingActive || rowRemovePicking)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .fillMaxHeight(),
        ) {
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .fillMaxHeight(),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clipToBounds(),
                ) {
                    TetrisBoard(
                        state = state,
                        showGhostPiece = showGhost,
                        onFloodFillCell =
                            if (state.floodFillPickingActive) {
                                { r, c -> vm.applyFloodFillBoardCell(r, c) }
                            } else null,
                        onRowRemovePickCell =
                            if (state.rowRemovePickSingleArmed || state.rowRemovePickBandArmed) {
                                { r, c -> vm.applyRowRemovePickBoardCell(r, c) }
                            } else null,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxSize()
                                .tetrisPlayfieldGestures(vm, playfieldGesturesOn, stepPx),
                    )
                }
                if (state.specialItemsEnabled) {
                    SpecialItemsSidebar(
                        state = state,
                        enabled = sidebarEnabled,
                        onUseSpecialItem = { idx -> vm.useSpecialItem(idx) },
                    )
                }
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = { vm.togglePause() },
                    enabled =
                        !state.celebrationActive &&
                            (!state.isPaused || vm.isSinglePlayer || versusPauseWeInitiated),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        when {
                            !state.isPaused -> "Pause"
                            vm.isSinglePlayer || versusPauseWeInitiated -> "Resume"
                            else -> "Opponent paused"
                        },
                    )
                }
                Button(
                    onClick = {
                        if (vm.isSinglePlayer) {
                            vm.persistSinglePlayerLevelOnExit()
                            nav.popBackStack()
                        } else {
                            showVersusExitConfirm = true
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Exit")
                }
            }
        }
    }

    if (state.celebrationActive && vm.isSinglePlayer) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color(0xCC1A237E)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Level ${state.level}!",
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Board cleared · faster drop speed",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFE8EAF6),
                )
            }
        }
    }
    }

    if (state.isPaused && !state.isGameOver && versusCountdown == null) {
        val canResume = vm.isSinglePlayer || versusPauseWeInitiated
        AlertDialog(
            onDismissRequest = {
                if (canResume) vm.togglePause()
            },
            confirmButton = {
                if (canResume) {
                    Button(onClick = { vm.togglePause() }) { Text("Resume") }
                } else {
                    Button(onClick = {}, enabled = false) { Text("Waiting…") }
                }
            },
            dismissButton = {
                if (!canResume && !vm.isSinglePlayer) {
                    TextButton(
                        onClick = {
                            vm.persistSinglePlayerLevelOnExit()
                            nav.popFromVersusToLanding()
                        },
                    ) { Text("Leave Game") }
                }
            },
            title = { Text("Paused") },
            text = {
                Text(
                    if (canResume) {
                        "Tap Resume when ready."
                    } else {
                        "Your opponent paused. They can resume when you're both ready."
                    },
                )
            },
        )
    }

    val cd = versusCountdown
    if (cd != null) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                cd.toString(),
                style = MaterialTheme.typography.displayLarge,
                color = Color.White,
            )
        }
    }

    if (outcome != VersusUiResult.NONE) {
        val (title, msg) =
            when (outcome) {
                VersusUiResult.YOU_WIN_PEER_OUT ->
                    "You win" to "Your opponent topped out first."
                VersusUiResult.YOU_WIN_DISCONNECT ->
                    "You win" to "The connection to your opponent was lost."
                VersusUiResult.YOU_WIN_PEER_LEFT ->
                    "Match ended" to "Your opponent left the game."
                VersusUiResult.YOU_LOSE ->
                    "You lost" to "You topped out first."
                VersusUiResult.NONE -> "" to ""
            }
        if (title.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = {
                    vm.persistSinglePlayerLevelOnExit()
                    nav.popFromVersusToLanding()
                },
                confirmButton = {
                    Button(onClick = {
                        vm.persistSinglePlayerLevelOnExit()
                        nav.popFromVersusToLanding()
                    }) { Text("OK") }
                },
                title = { Text(title) },
                text = { Text(msg) },
            )
        }
    } else if (state.isGameOver && vm.isSinglePlayer) {
        AlertDialog(
            onDismissRequest = { nav.popBackStack() },
            confirmButton = {
                Button(onClick = { nav.popBackStack() }) { Text("OK") }
            },
            title = { Text("Game over") },
            text = { Text("Score ${state.score}") },
        )
    }

    if (showVersusExitConfirm) {
        AlertDialog(
            onDismissRequest = { showVersusExitConfirm = false },
            title = { Text("Leave match?") },
            text = {
                Text("You will leave this head-to-head game and return to the home screen.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showVersusExitConfirm = false
                        vm.persistSinglePlayerLevelOnExit()
                        nav.popFromVersusToLanding()
                    },
                ) { Text("Leave") }
            },
            dismissButton = {
                Button(onClick = { showVersusExitConfirm = false }) { Text("Cancel") }
            },
        )
    }
}
