package com.lookoutbelow.tetris.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.lookoutbelow.tetris.data.GameSettingsStore
import com.lookoutbelow.tetris.game.GameConfig
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(nav: NavController) {
    val ctx = LocalContext.current
    val store = remember { GameSettingsStore(ctx) }
    val scope = rememberCoroutineScope()
    val ghost by store.showGhostPiece.collectAsStateWithLifecycle(initialValue = false)
    val sound by store.soundEnabled.collectAsStateWithLifecycle(initialValue = true)
    val explodingPercent by
        store.explodingPiecePercent.collectAsStateWithLifecycle(
            initialValue = GameConfig.DEFAULT_EXPLODING_PIECE_PERCENT,
        )
    val zeroSpecialRegen by
        store.zeroSpecialItemRegen.collectAsStateWithLifecycle(initialValue = false)
    val preferredStartLevel by
        store.preferredStartLevel.collectAsStateWithLifecycle(initialValue = 1)
    val gravityRampFromGoals by
        store.gravityRampUsesGoalProgress.collectAsStateWithLifecycle(initialValue = false)
    val gravityRampAggression by
        store.gravityRampAggression.collectAsStateWithLifecycle(
            initialValue = GameConfig.DEFAULT_GRAVITY_RAMP_AGGRESSION,
        )

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(24.dp),
    ) {
        Button(onClick = { nav.popBackStack() }) {
            Text("Back")
        }
        Spacer(Modifier.height(16.dp))
        Text("Debug Settings", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ghost / shadow piece", modifier = Modifier.weight(1f))
            Switch(
                checked = ghost,
                onCheckedChange = { v -> scope.launch { store.setShowGhostPiece(v) } },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Sound (music & effects)", modifier = Modifier.weight(1f))
            Switch(
                checked = sound,
                onCheckedChange = { v -> scope.launch { store.setSoundEnabled(v) } },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("No special-item cooldown")
                Text(
                    "Reuse anti-gravity and undo as soon as their effect ends (buff or undo animation).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = zeroSpecialRegen,
                onCheckedChange = { v -> scope.launch { store.setZeroSpecialItemRegen(v) } },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Gravity ramp from goals")
                Text(
                    "On: ramp progress from line + score vs this level’s goals. Off: from active time " +
                        "(each 10-level block uses a shorter time unit for one progress unit).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = gravityRampFromGoals,
                onCheckedChange = { v -> scope.launch { store.setGravityRampUsesGoalProgress(v) } },
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "In-level ramp aggression: $gravityRampAggression",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            "Higher = stronger speed-up from the same ramp progress (strength + curve). In-level ramp also " +
                "gets stiffer every 10 levels on its own. 0 = gentlest, 100 = strongest.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Slider(
            value = gravityRampAggression.toFloat(),
            onValueChange = { v ->
                scope.launch { store.setGravityRampAggression(v.roundToInt()) }
            },
            valueRange = 0f..100f,
            steps = 99,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "Exploding piece chance: $explodingPercent%",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            "Chance each new piece is exploding (expanded line clears).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Slider(
            value = explodingPercent.toFloat(),
            onValueChange = { v ->
                scope.launch { store.setExplodingPiecePercent(v.roundToInt()) }
            },
            valueRange = 0f..100f,
            steps = 99,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "New game starting level: $preferredStartLevel",
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            "Single-player runs you start from the home screen (not “Continue”) begin at this level.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Slider(
            value = preferredStartLevel.toFloat(),
            onValueChange = { v ->
                scope.launch { store.setPreferredStartLevel(v.roundToInt()) }
            },
            valueRange = 1f..GameConfig.SETTINGS_START_LEVEL_MAX.toFloat(),
            steps = GameConfig.SETTINGS_START_LEVEL_MAX - 2,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
