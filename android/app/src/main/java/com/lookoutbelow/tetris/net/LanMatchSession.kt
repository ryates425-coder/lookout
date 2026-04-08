package com.lookoutbelow.tetris.net

import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.ArrayDeque
import java.util.HashSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.math.min
import org.json.JSONObject

private data class PendingReliable(
    val line: String,
    var retryCount: Int,
)

/**
 * Full-duplex TCP on LAN. Proto v2: [MatchMessages.PROTO_V2] in match, joiner sends [MatchMessages.TYPE_LAN_CAP],
 * versus lines use msgId with ack/nack and retransmit until ack/nack.
 */
class LanMatchSession(
    private val port: Int = 17339,
    private val heartbeatIntervalMs: Long = 12_000L,
    private val onMatchSeed: (Long) -> Unit,
    private val onPeerEliminated: () -> Unit,
    private val onPeerGarbageRows: (rows: Int, msgId: Long?) -> Unit,
    private val onPeerVersusPause: (msgId: Long?) -> Unit,
    private val onPeerVersusResume: (msgId: Long?) -> Unit,
    private val onPeerLeftGame: (msgId: Long?) -> Unit,
    private val onDisconnected: () -> Unit,
    private val onError: (String) -> Unit,
    /** Invoked on the main thread once the host TCP socket is bound and listening (before accept). */
    private val onHostListening: (() -> Unit)? = null,
    /** When set with [connectivityManager], [host] uses [ConnectivityManager.bindProcessToNetwork] while listening. */
    private val connectivityManager: ConnectivityManager? = null,
    /** Wi‑Fi/LAN [Network] for this match — [join] uses [Network.bindSocket]; host uses process bind (see above). */
    private val lanNetwork: Network? = null,
) : VersusLanSession {
    private val running = AtomicBoolean(true)
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var socket: Socket? = null

    private var writer: PrintWriter? = null
    private var readThread: Thread? = null
    private var heartbeatThread: Thread? = null

    /** Set when [host] is used, cleared when [join] is used. */
    private var isHostSession = false

    @Volatile
    private var joinerReliableOutbound = false

    @Volatile
    private var hostPeerAcceptsReliable = false

    private val nextMsgId = AtomicLong(1)
    private val pendingReliable = ConcurrentHashMap<Long, PendingReliable>()
    private val retransmitExecutor =
        Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "tetris-lan-retry").apply { isDaemon = true }
        }

    private val sendLock = Any()
    private val dedupeLock = Any()
    private val dedupeOrder = ArrayDeque<Long>(128)
    private val dedupeSet = HashSet<Long>()

    /**
     * Versus garbage queued until proto-v2 reliable outbound is ready (host waits for joiner's lanCap).
     * Never use the legacy one-shot path for garbage — it can race the handshake and drops retries.
     */
    private val pendingGarbageUntilReliable = ArrayDeque<Int>()

    @Volatile
    private var pendingSendLeftGame = false

    private val mainHandler = Handler(Looper.getMainLooper())

    private companion object {
        const val JOIN_CONNECT_TIMEOUT_MS = 25_000
    }

    /** Inbound nack for a msgId we sent (main thread). */
    override var onReliableNackFromPeer: ((Long, String) -> Unit)? = null

    /** Gave up retransmitting a msgId (main thread). */
    override var onReliableSendExhausted: ((Long) -> Unit)? = null

    private fun canSendReliable(): Boolean =
        if (isHostSession) hostPeerAcceptsReliable else joinerReliableOutbound

    private fun sendLineRawUnlocked(line: String) {
        writer?.println(line)
        writer?.flush()
        try {
            socket?.getOutputStream()?.flush()
        } catch (_: Exception) {
        }
    }

    private fun sendLanCap() {
        synchronized(sendLock) {
            try {
                sendLineRawUnlocked(MatchMessages.lanCapJson())
            } catch (_: Exception) {
            }
        }
    }

    override fun sendAck(msgId: Long) {
        synchronized(sendLock) {
            try {
                sendLineRawUnlocked(MatchMessages.ackJson(msgId))
            } catch (_: Exception) {
            }
        }
    }

    override fun sendNack(msgId: Long, reason: String) {
        synchronized(sendLock) {
            try {
                sendLineRawUnlocked(MatchMessages.nackJson(msgId, reason))
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Binds wildcard `0.0.0.0` with [SO_REUSEADDR] on [port]. The inviter advertises a concrete LAN
     * IPv4 in the invite; the joiner connects to that address, which still reaches this listener.
     *
     * @param unused Kept for API compatibility (legacy per-IP bind proved unreliable on some devices).
     */
    fun host(@Suppress("UNUSED_PARAMETER") unused: InetAddress? = null) {
        isHostSession = true
        thread(name = "tetris-lan-host") {
            var boundProcessTo: Network? = null
            try {
                val cm = connectivityManager
                val net = lanNetwork
                if (net != null && cm != null && cm.bindProcessToNetwork(net)) {
                    boundProcessTo = net
                }
                val gamePort = port
                val ss = ServerSocket()
                ss.reuseAddress = true
                // Explicit IPv4 wildcard — dual-stack / implicit bind is inconsistent on some devices.
                ss.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), gamePort))
                serverSocket = ss
                val notifyListening = onHostListening
                if (notifyListening != null) {
                    mainHandler.post { notifyListening() }
                }
                val s = ss.accept()
                try {
                    ss.close()
                } catch (_: Exception) {
                }
                serverSocket = null
                if (boundProcessTo != null && cm != null) {
                    cm.bindProcessToNetwork(null)
                    boundProcessTo = null
                }
                if (!running.get()) {
                    s.close()
                    return@thread
                }
                attachSocket(s)
                val seed = System.currentTimeMillis() xor System.nanoTime()
                synchronized(sendLock) {
                    sendLineRawUnlocked(MatchMessages.matchJson(seed))
                }
                onMatchSeed(seed)
                startReadLoop()
                startHeartbeat()
            } catch (e: Exception) {
                if (running.get()) onError(e.message ?: "host failed")
            } finally {
                val cm = connectivityManager
                if (boundProcessTo != null && cm != null) {
                    cm.bindProcessToNetwork(null)
                }
            }
        }
    }

    /**
     * @param localIpv4Bind When non-null (IPv4), bind the client socket to this address before connect so
     *   traffic uses the same LAN interface as the host (avoids VPN/cellular and odd `from /::` routes).
     */
    fun join(hostAddress: String, localIpv4Bind: InetAddress? = null) {
        isHostSession = false
        thread(name = "tetris-lan-join") {
            try {
                val remote = InetAddress.getByName(hostAddress.trim())
                val shouldBind =
                    localIpv4Bind is Inet4Address &&
                        remote is Inet4Address &&
                        !localIpv4Bind.isLoopbackAddress
                val gamePort = port
                val net = lanNetwork
                val tryLocal = shouldBind && net == null
                fun openJoin(boundNet: Network?, useLocalBind: Boolean): Socket =
                    Socket().apply {
                        reuseAddress = true
                        tcpNoDelay = true
                        boundNet?.bindSocket(this)
                        if (useLocalBind) {
                            bind(InetSocketAddress(localIpv4Bind!!, 0))
                        }
                        connect(InetSocketAddress(remote, gamePort), JOIN_CONNECT_TIMEOUT_MS)
                    }
                val s: Socket =
                    try {
                        openJoin(net, tryLocal)
                    } catch (e1: Exception) {
                        try {
                            when {
                                tryLocal -> openJoin(net, false)
                                net != null -> openJoin(null, false)
                                else -> throw e1
                            }
                        } catch (_: Exception) {
                            throw e1
                        }
                    }
                if (!running.get()) {
                    s.close()
                    return@thread
                }
                attachSocket(s)
                startReadLoop()
                startHeartbeat()
            } catch (e: Exception) {
                if (running.get()) onError(e.message ?: "join failed")
            }
        }
    }

    private fun attachSocket(s: Socket) {
        socket = s
        s.tcpNoDelay = true
        try {
            s.keepAlive = true
        } catch (_: Exception) {
        }
        writer = PrintWriter(s.getOutputStream(), true)
    }

    private fun rememberDedupe(msgId: Long): Boolean {
        synchronized(dedupeLock) {
            if (dedupeSet.contains(msgId)) return false
            dedupeSet.add(msgId)
            dedupeOrder.addLast(msgId)
            while (dedupeOrder.size > 128) {
                val old = dedupeOrder.removeFirst()
                dedupeSet.remove(old)
            }
            return true
        }
    }

    private fun handleInboundAck(msgId: Long) {
        pendingReliable.remove(msgId)
    }

    private fun handleInboundNack(msgId: Long, reason: String) {
        pendingReliable.remove(msgId)
        mainHandler.post {
            onReliableNackFromPeer?.invoke(msgId, reason)
        }
    }

    private fun queueReliableSend(msgId: Long, line: String) {
        pendingReliable[msgId] = PendingReliable(line, 0)
        synchronized(sendLock) {
            try {
                sendLineRawUnlocked(line)
            } catch (_: Exception) {
            }
        }
        scheduleRetry(msgId)
    }

    /**
     * Retransmit until ack removes the entry or [close] stops the session. Bounded exponential backoff
     * caps at 30s so we never drop garbage (or pause/resume) after a fixed retry count.
     */
    private fun scheduleRetry(msgId: Long) {
        val p = pendingReliable[msgId] ?: return
        val exp = min(p.retryCount, 6)
        val delayMs = min(30_000L, 400L * (1L shl exp))
        retransmitExecutor.schedule(
            {
                if (!running.get()) return@schedule
                val pr = pendingReliable[msgId] ?: return@schedule
                pr.retryCount++
                synchronized(sendLock) {
                    try {
                        sendLineRawUnlocked(pr.line)
                    } catch (_: Exception) {
                    }
                }
                if (pendingReliable.containsKey(msgId)) {
                    scheduleRetry(msgId)
                }
            },
            delayMs,
            TimeUnit.MILLISECONDS,
        )
    }

    /** Call only with [sendLock] held. */
    private fun flushPendingGarbageSendsLocked() {
        while (canSendReliable() && pendingGarbageUntilReliable.isNotEmpty()) {
            val r = pendingGarbageUntilReliable.removeFirst()
            val id = nextMsgId.getAndIncrement()
            val line = MatchMessages.garbageRowsJson(r, id)
            pendingReliable[id] = PendingReliable(line, 0)
            try {
                sendLineRawUnlocked(line)
            } catch (_: Exception) {
            }
            scheduleRetry(id)
        }
        if (pendingSendLeftGame && canSendReliable()) {
            pendingSendLeftGame = false
            sendLeftGameReliableLocked()
        }
    }

    private fun sendLeftGameReliableLocked() {
        val id = nextMsgId.getAndIncrement()
        val line = MatchMessages.leftGameJson(id)
        pendingReliable[id] = PendingReliable(line, 0)
        try {
            sendLineRawUnlocked(line)
        } catch (_: Exception) {
        }
        scheduleRetry(id)
    }

    private fun handleInboundLeftGame(msgId: Long?) {
        if (msgId != null) {
            if (!rememberDedupe(msgId)) {
                sendAck(msgId)
                return
            }
        }
        mainHandler.post { onPeerLeftGame(msgId) }
    }

    private fun handleInboundGarbage(rows: Int, msgId: Long?) {
        if (msgId != null) {
            if (!rememberDedupe(msgId)) {
                sendAck(msgId)
                return
            }
        }
        onPeerGarbageRows(rows, msgId)
    }

    private fun handleInboundPause(msgId: Long?) {
        if (msgId != null) {
            if (!rememberDedupe(msgId)) {
                sendAck(msgId)
                return
            }
        }
        onPeerVersusPause(msgId)
    }

    private fun handleInboundResume(msgId: Long?) {
        if (msgId != null) {
            if (!rememberDedupe(msgId)) {
                sendAck(msgId)
                return
            }
        }
        onPeerVersusResume(msgId)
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
                            MatchMessages.isPing(line) -> {
                            }
                            MatchMessages.parseLanCap(line) != null -> {
                                val p = MatchMessages.parseLanCap(line)!!
                                synchronized(sendLock) {
                                    if (isHostSession && p >= MatchMessages.PROTO_V2) {
                                        hostPeerAcceptsReliable = true
                                    }
                                    flushPendingGarbageSendsLocked()
                                }
                            }
                            MatchMessages.parseMatch(line) != null -> {
                                val (seed, proto) = MatchMessages.parseMatch(line)!!
                                synchronized(sendLock) {
                                    if (!isHostSession && proto >= MatchMessages.PROTO_V2) {
                                        joinerReliableOutbound = true
                                    }
                                    flushPendingGarbageSendsLocked()
                                }
                                if (!isHostSession && proto >= MatchMessages.PROTO_V2) {
                                    sendLanCap()
                                }
                                onMatchSeed(seed)
                            }
                            MatchMessages.parseAck(line) != null -> {
                                handleInboundAck(MatchMessages.parseAck(line)!!)
                            }
                            MatchMessages.parseNack(line) != null -> {
                                val (mid, reason) = MatchMessages.parseNack(line)!!
                                handleInboundNack(mid, reason)
                            }
                            MatchMessages.parseGarbageLine(line) != null -> {
                                val (rows, msgId) = MatchMessages.parseGarbageLine(line)!!
                                handleInboundGarbage(rows, msgId)
                            }
                            MatchMessages.isVersusPauseType(line) -> {
                                val msgId = parseOptionalMsgId(line, "versusPause")
                                handleInboundPause(msgId)
                            }
                            MatchMessages.isVersusResumeType(line) -> {
                                val msgId = parseOptionalMsgId(line, "versusResume")
                                handleInboundResume(msgId)
                            }
                            MatchMessages.isEliminated(line) -> onPeerEliminated()
                            MatchMessages.isLeftGame(line) -> {
                                handleInboundLeftGame(parseOptionalMsgId(line, "leftGame"))
                            }
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    if (running.get()) mainHandler.post { onDisconnected() }
                }
            }
    }

    private fun parseOptionalMsgId(line: String, expectedType: String): Long? {
        return try {
            val o = JSONObject(line)
            when {
                o.optString("type") != expectedType -> null
                !o.has("msgId") -> null
                else -> o.getLong("msgId")
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun startHeartbeat() {
        heartbeatThread?.interrupt()
        heartbeatThread =
            thread(name = "tetris-lan-heartbeat", isDaemon = true) {
                while (running.get()) {
                    try {
                        Thread.sleep(heartbeatIntervalMs)
                    } catch (_: InterruptedException) {
                        break
                    }
                    if (!running.get()) break
                    try {
                        synchronized(sendLock) {
                            sendLineRawUnlocked(MatchMessages.pingJson())
                        }
                    } catch (_: Exception) {
                        break
                    }
                }
            }
    }

    override fun sendEliminated(score: Int, lines: Int) {
        synchronized(sendLock) {
            try {
                sendLineRawUnlocked(MatchMessages.eliminatedJson(score, lines))
            } catch (_: Exception) {
            }
        }
    }

    override fun sendGarbageRows(rows: Int) {
        if (rows <= 0) return
        synchronized(sendLock) {
            if (!canSendReliable()) {
                pendingGarbageUntilReliable.addLast(rows)
                return
            }
            flushPendingGarbageSendsLocked()
            val id = nextMsgId.getAndIncrement()
            queueReliableSend(id, MatchMessages.garbageRowsJson(rows, id))
        }
    }

    override fun sendVersusPause() {
        if (canSendReliable()) {
            val id = nextMsgId.getAndIncrement()
            queueReliableSend(id, MatchMessages.versusPauseJson(id))
        } else {
            synchronized(sendLock) {
                try {
                    sendLineRawUnlocked(MatchMessages.versusPauseJsonLegacy())
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun sendVersusResume() {
        if (canSendReliable()) {
            val id = nextMsgId.getAndIncrement()
            queueReliableSend(id, MatchMessages.versusResumeJson(id))
        } else {
            synchronized(sendLock) {
                try {
                    sendLineRawUnlocked(MatchMessages.versusResumeJsonLegacy())
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun sendLeftGame() {
        synchronized(sendLock) {
            if (!canSendReliable()) {
                pendingSendLeftGame = true
                return
            }
            flushPendingGarbageSendsLocked()
            sendLeftGameReliableLocked()
        }
    }

    override fun close() {
        running.set(false)
        onReliableNackFromPeer = null
        onReliableSendExhausted = null
        try {
            retransmitExecutor.shutdownNow()
        } catch (_: Exception) {
        }
        pendingReliable.clear()
        try {
            heartbeatThread?.interrupt()
        } catch (_: Exception) {
        }
        heartbeatThread = null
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
        synchronized(dedupeLock) {
            dedupeOrder.clear()
            dedupeSet.clear()
        }
        synchronized(sendLock) {
            pendingGarbageUntilReliable.clear()
            pendingSendLeftGame = false
        }
    }
}
