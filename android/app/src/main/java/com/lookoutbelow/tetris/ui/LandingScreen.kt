package com.lookoutbelow.tetris.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.lookoutbelow.tetris.data.HighScoreStore

@Composable
fun LandingScreen(nav: NavController) {
    val ctx = LocalContext.current
    val store = androidx.compose.runtime.remember { HighScoreStore(ctx) }
    val high by store.highScore.collectAsStateWithLifecycle(initialValue = 0)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "LookOut Tetris",
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Single player keeps your best score on this device. Head-to-head uses the same piece order over Wi‑Fi when both players are on the same LAN.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Text(text = "High score (single player): $high", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(32.dp))
        Button(onClick = { nav.navigate("game/single") }, modifier = Modifier.padding(4.dp)) {
            Text("Single player")
        }
        Button(onClick = { nav.navigate("host") }, modifier = Modifier.padding(4.dp)) {
            Text("Host head‑to‑head")
        }
        Button(onClick = { nav.navigate("join") }, modifier = Modifier.padding(4.dp)) {
            Text("Join head‑to‑head")
        }
    }
}
