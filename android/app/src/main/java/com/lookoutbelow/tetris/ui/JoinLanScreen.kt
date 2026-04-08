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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
fun JoinLanScreen(nav: NavController) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as TetrisApplication
    var ip by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val main = remember { Handler(Looper.getMainLooper()) }

    BackHandler {
        app.lanSession?.close()
        app.lanSession = null
        nav.popBackStack()
    }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Text("Join host", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(
            "Enter the host phone’s IPv4 address (from the host screen). Same Wi‑Fi network.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = ip,
            onValueChange = { ip = it; error = null },
            label = { Text("Host IP") },
            singleLine = true,
        )
        Spacer(Modifier.height(16.dp))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (busy) return@Button
                val host = ip.trim()
                if (host.isEmpty()) {
                    error = "Enter an IP address."
                    return@Button
                }
                busy = true
                error = null
                VersusSignals.reset()
                app.lanSession?.close()
                val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val resolved =
                    try {
                        InetAddress.getByName(host)
                    } catch (_: Exception) {
                        error = "Invalid IP address."
                        busy = false
                        return@Button
                    }
                val joinNet = NetUtil.preferredLanNetwork(cm, resolved as? Inet4Address)
                val holder = arrayOfNulls<LanMatchSession>(1)
                val session =
                    LanMatchSession(
                        onMatchSeed = { seed ->
                            main.post {
                                app.lanSession = holder[0]
                                nav.navigate("game/versus/$seed") { launchSingleTop = true }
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
                                busy = false
                                holder[0]?.close()
                                if (app.lanSession === holder[0]) {
                                    app.lanSession = null
                                }
                            }
                        },
                        connectivityManager = null,
                        lanNetwork = joinNet,
                    )
                holder[0] = session
                app.lanSession = session
                val joinLocalBind: InetAddress? =
                    if (joinNet == null) {
                        try {
                            if (resolved is Inet4Address) {
                                NetUtil.lanIpv4OnSameSubnet24As(resolved)?.let { InetAddress.getByName(it) }
                            } else {
                                null
                            }
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        null
                    }
                session.join(host, joinLocalBind)
            },
            enabled = !busy,
        ) {
            Text(if (busy) "Connecting…" else "Connect")
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = { nav.popBackStack() }) { Text("Back") }
    }
}
