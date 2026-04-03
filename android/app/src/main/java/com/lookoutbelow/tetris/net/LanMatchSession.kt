package com.lookoutbelow.tetris.net

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** TCP session on LAN. Host picks seed and sends match message; either side can send eliminated. */
class LanMatchSession(
    private val port: Int = 17339,
    private val onMatchSeed: (Long) -> Unit,
    private val onPeerEliminated: () -> Unit,
    private val onDisconnected: () -> Unit,
    private val onError: (String) -> Unit,
) {
    private val running = AtomicBoolean(true)
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var socket: Socket? = null
    private var writer: PrintWriter? = null
    private var readThread: Thread? = null

    fun host() {
        thread(name = "tetris-lan-host") {
            try {
                val ss = ServerSocket(port, 50, InetAddress.getByName("0.0.0.0"))
                serverSocket = ss
                val s = ss.accept()
                try {
                    ss.close()
                } catch (_: Exception) {
                }
                serverSocket = null
                if (!running.get()) {
                    s.close()
                    return@thread
                }
                attachSocket(s)
                val seed = System.currentTimeMillis() xor System.nanoTime()
                writer?.println(MatchMessages.matchJson(seed))
                writer?.flush()
                onMatchSeed(seed)
                startReadLoop()
            } catch (e: Exception) {
                if (running.get()) onError(e.message ?: "host failed")
            }
        }
    }

    fun join(hostAddress: String) {
        thread(name = "tetris-lan-join") {
            try {
                val s = Socket(hostAddress, port)
                if (!running.get()) {
                    s.close()
                    return@thread
                }
                attachSocket(s)
                startReadLoop()
            } catch (e: Exception) {
                if (running.get()) onError(e.message ?: "join failed")
            }
        }
    }

    private fun attachSocket(s: Socket) {
        socket = s
        s.tcpNoDelay = true
        writer = PrintWriter(s.getOutputStream(), true)
    }

    private fun startReadLoop() {
        val s = socket ?: return
        readThread?.interrupt()
        readThread =
            thread(name = "tetris-lan-read") {
                try {
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                    while (running.get()) {
                        val line = reader.readLine() ?: break
                        when {
                            MatchMessages.parseSeed(line) != null -> {
                                val seed = MatchMessages.parseSeed(line)!!
                                onMatchSeed(seed)
                            }
                            MatchMessages.isEliminated(line) -> onPeerEliminated()
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    if (running.get()) onDisconnected()
                }
            }
    }

    fun sendEliminated(score: Int, lines: Int) {
        try {
            writer?.println(MatchMessages.eliminatedJson(score, lines))
            writer?.flush()
        } catch (_: Exception) {
        }
    }

    fun close() {
        running.set(false)
        try {
            readThread?.interrupt()
        } catch (_: Exception) {
        }
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        socket = null
        writer = null
    }
}
