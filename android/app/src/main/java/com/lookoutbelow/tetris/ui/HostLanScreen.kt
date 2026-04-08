package com.lookoutbelow.tetris.ui

import android.content.Context
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.lookoutbelow.tetris.TetrisApplication
import com.lookoutbelow.tetris.VersusPeerNetEvent
import com.lookoutbelow.tetris.net.LanMatchSession
import com.lookoutbelow.tetris.net.NetUtil
import java.net.Inet4Address
import java.net.InetAddress

@Composable
fun HostLanScreen(nav: NavController) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as TetrisApplication
    var hint by remember { mutableStateOf("Waiting for opponent…") }
    var error by remember { mutableStateOf<String?>(null) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val ip = remember { NetUtil.primaryLanIPv4() }

    BackHandler {
        app.lanSession?.close()
        app.lanSession = null
        nav.popBackStack()
    }

    LaunchedEffect(Unit) {
        VersusSignals.reset()
        app.lanSession?.close()
        error = null
        hint = "Waiting for opponent…"
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val own =
            try {
                InetAddress.getByName(ip) as? Inet4Address
            } catch (_: Exception) {
                null
            }
        val gameNet =
            if (own != null) NetUtil.networkOwningIpv4(cm, own) else NetUtil.preferredLanNetwork(cm, null)
        val holder = arrayOfNulls<LanMatchSession>(1)
        val session =
            LanMatchSession(
                onMatchSeed = { seed ->
                    main.post {
                        app.lanSession = holder[0]
                        nav.navigate("game/versus/$seed") {
                            launchSingleTop = true
                        }
                    }
                },
                onPeerEliminated = { VersusSignals.peerEliminated() },
                onPeerGarbageRows = { rows, msgId ->
                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.GarbageRows(rows, msgId))
                },
                onPeerVersusPause = { msgId ->
                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.Pause(msgId))
                },
                onPeerVersusResume = { msgId ->
                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.Resume(msgId))
                },
                onPeerLeftGame = { msgId ->
                    app.enqueueVersusPeerNetEvent(VersusPeerNetEvent.PeerLeft(msgId))
                },
                onDisconnected = { VersusSignals.peerConnectionLost() },
                onError = { msg ->
                    main.post {
                        error = msg
                        hint = "Could not start match."
                    }
                },
                connectivityManager = cm,
                lanNetwork = gameNet,
            )
        holder[0] = session
        app.lanSession = session
        session.host()
    }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Text("Host on LAN", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        Text(
            "Your IP (give this to the other player):\n$ip\n\nPort 17339",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(16.dp))
        Text(hint, style = MaterialTheme.typography.bodyMedium)
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = { nav.popBackStack() }) { Text("Cancel") }
    }
}
