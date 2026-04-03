package com.lookoutbelow.tetris.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController

@Composable
fun GameScreen(
    nav: NavController,
    vm: GameViewModel,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val localEnd by vm.localVersusResult.collectAsStateWithLifecycle()
    val remoteEnd by VersusSignals.result.collectAsStateWithLifecycle()
    val outcome =
        if (remoteEnd != VersusUiResult.NONE) {
            remoteEnd
        } else {
            localEnd
        }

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
            Text("Lv ${state.level}", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "Next: ${state.nextType.name}",
            style = MaterialTheme.typography.labelLarge,
        )
        if (!vm.isSinglePlayer) {
            Text("Head‑to‑head — same piece order", style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(4.dp))
        TetrisBoard(state = state, modifier = Modifier.weight(1f))
        Spacer(Modifier.height(8.dp))
        val btnModifier = Modifier.weight(1f)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { vm.moveLeft() }, modifier = btnModifier) { Text("◀") }
            Button(onClick = { vm.moveRight() }, modifier = btnModifier) { Text("▶") }
            Button(onClick = { vm.rotate() }, modifier = btnModifier) { Text("⟳") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { vm.softDrop() }, modifier = btnModifier) { Text("Soft") }
            Button(onClick = { vm.hardDrop() }, modifier = btnModifier) { Text("Hard") }
            Button(onClick = { vm.togglePause() }, modifier = btnModifier) {
                Text(if (state.isPaused) "Resume" else "Pause")
            }
        }
        Button(onClick = { nav.popBackStack() }) { Text("Exit") }
    }

    if (state.isPaused && !state.isGameOver) {
        AlertDialog(
            onDismissRequest = { vm.togglePause() },
            confirmButton = {
                Button(onClick = { vm.togglePause() }) { Text("Resume") }
            },
            title = { Text("Paused") },
            text = { Text("Tap Resume to continue.") },
        )
    }

    if (outcome != VersusUiResult.NONE) {
        val (title, msg) =
            when (outcome) {
                VersusUiResult.YOU_WIN_PEER_OUT ->
                    "You win" to "Your opponent topped out first."
                VersusUiResult.YOU_WIN_DISCONNECT ->
                    "You win" to "The connection to your opponent was lost."
                VersusUiResult.YOU_LOSE ->
                    "You lost" to "You topped out first. Your opponent is still playing or won the exchange."
                VersusUiResult.NONE -> "" to ""
            }
        if (title.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { nav.popBackStack() },
                confirmButton = {
                    Button(onClick = { nav.popBackStack() }) { Text("OK") }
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
}
