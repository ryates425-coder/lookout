package com.lookoutbelow.tetris.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.lookoutbelow.tetris.data.GameSettingsStore
import com.lookoutbelow.tetris.data.HighScoreStore
import com.lookoutbelow.tetris.data.SinglePlayerProgressStore
import com.lookoutbelow.tetris.game.GameConfig
import kotlinx.coroutines.launch

@Composable
fun LandingScreen(nav: NavController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { HighScoreStore(ctx) }
    val progressStore = remember { SinglePlayerProgressStore(ctx) }
    val settingsStore = remember { GameSettingsStore(ctx) }
    val high by store.highScore.collectAsStateWithLifecycle(initialValue = 0)
    val savedLevel by progressStore.savedStartLevel.collectAsStateWithLifecycle(initialValue = 0)
    val preferredStart by
        settingsStore.preferredStartLevel.collectAsStateWithLifecycle(
            initialValue = 1,
        )
    val newGameLevel = preferredStart.coerceIn(1, GameConfig.SETTINGS_START_LEVEL_MAX)
    var menuOpen by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        Text(
            text = "Look Out Below!",
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Single player keeps your best score on this device. Play head-to-head on the same Wi‑Fi: open the lobby, choose a player, send an invite, then play when they accept.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Text(text = "High score (single player): $high", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(32.dp))
        if (savedLevel > 1) {
            Button(
                onClick = { nav.navigate("game/single?startLevel=$savedLevel") },
                modifier = Modifier.padding(4.dp),
            ) {
                Text("Continue (level $savedLevel)")
            }
            Button(
                onClick = {
                    scope.launch {
                        progressStore.clearSavedLevel()
                        nav.navigate("game/single?startLevel=$newGameLevel")
                    }
                },
                modifier = Modifier.padding(4.dp),
            ) {
                Text("New game (level $newGameLevel)")
            }
        } else {
            Button(
                onClick = { nav.navigate("game/single?startLevel=$newGameLevel") },
                modifier = Modifier.padding(4.dp),
            ) {
                Text(
                    if (newGameLevel > 1) {
                        "Single player (level $newGameLevel)"
                    } else {
                        "Single player"
                    },
                )
            }
        }
        Button(onClick = { nav.navigate("headtohead") }, modifier = Modifier.padding(4.dp)) {
            Text("Play head-to-head")
        }
        }

        Box(Modifier.align(Alignment.TopStart).padding(4.dp)) {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.Menu, contentDescription = "Menu")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Debug Settings") },
                    onClick = {
                        menuOpen = false
                        nav.navigate("settings")
                    },
                )
            }
        }
    }
}
