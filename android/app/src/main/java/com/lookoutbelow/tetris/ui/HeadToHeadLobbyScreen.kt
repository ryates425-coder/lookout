package com.lookoutbelow.tetris.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.lookoutbelow.tetris.data.HeadToHeadLobbyStore
import kotlinx.coroutines.flow.first

@Composable
fun HeadToHeadLobbyScreen(nav: NavController) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as Application
    val factory =
        remember(nav) {
            HeadToHeadLobbyViewModelFactory(app) { seed ->
                nav.navigate("game/versus/$seed") { launchSingleTop = true }
            }
        }
    val vm: HeadToHeadLobbyViewModel = viewModel(factory = factory)
    val store = remember { HeadToHeadLobbyStore(ctx) }

    LaunchedEffect(Unit) {
        val iid = store.ensureInstanceId()
        val name = store.displayName.first()
        vm.onScreenVisible(iid, name)
    }

    DisposableEffect(Unit) {
        onDispose { vm.onLobbyComposableDisposed() }
    }

    BackHandler {
        vm.onExitLobbyViaBack()
        nav.popBackStack()
    }

    val displayName by vm.displayNameField.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val busy by vm.outgoingBusy.collectAsStateWithLifecycle()
    val nakamaRoom by vm.nakamaRoomCode.collectAsStateWithLifecycle()
    val onlineHostBusy by vm.onlineHostBusy.collectAsStateWithLifecycle()
    var joinCode by remember { mutableStateOf("") }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Play head-to-head", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Host or join with a room code (Nakama). Configure nakama.host, nakama.port (often 443 on Azure), nakama.ssl, and nakama.serverKey in local.properties — see BUILD.txt.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Start,
        )
        OutlinedTextField(
            value = displayName,
            onValueChange = vm::onDisplayNameChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Screen name") },
            singleLine = true,
        )
        Button(
            onClick = { vm.beginOnlineNakamaHost() },
            enabled = !onlineHostBusy && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (onlineHostBusy) "Starting…" else "Host online game")
        }
        nakamaRoom?.let { code ->
            Text(
                "Share room code: $code",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "Waiting for opponent to join…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = joinCode,
            onValueChange = { joinCode = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Room code") },
            singleLine = true,
            placeholder = { Text("6 letters or full match id") },
        )
        Button(
            onClick = { vm.joinOnlineNakama(joinCode) },
            enabled = !busy && !onlineHostBusy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (busy) "Connecting…" else "Join online game")
        }
        err?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                vm.onExitLobbyViaBack()
                nav.popBackStack()
            },
        ) {
            Text("Back")
        }
    }
}

class HeadToHeadLobbyViewModelFactory(
    private val application: Application,
    private val onNavigateVersus: (Long) -> Unit,
) : androidx.lifecycle.ViewModelProvider.Factory {
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(HeadToHeadLobbyViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return HeadToHeadLobbyViewModel(application, onNavigateVersus) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
