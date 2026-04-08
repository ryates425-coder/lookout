package com.lookoutbelow.tetris.net

import android.os.Handler
import android.os.Looper
import com.heroiclabs.nakama.AbstractSocketListener
import com.heroiclabs.nakama.Client
import com.heroiclabs.nakama.DefaultClient
import com.heroiclabs.nakama.MatchData
import com.heroiclabs.nakama.MatchPresenceEvent
import com.heroiclabs.nakama.Session
import com.heroiclabs.nakama.SocketClient
import com.heroiclabs.nakama.createMatchNamed
import com.lookoutbelow.tetris.nakama.authenticateDeviceSessionRest
import com.lookoutbelow.tetris.nakama.generateLookoutNakamaRoomCode
import com.lookoutbelow.tetris.nakama.lookoutNakamaRoomKeyFromCode
import com.lookoutbelow.tetris.nakama.normalizeNakamaConnection
import com.lookoutbelow.tetris.nakama.resolveLookoutNakamaJoinMatchId
import java.nio.charset.StandardCharsets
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

private const val NAKAMA_OP_APP: Long = 1

/**
 * Versus transport over Nakama relay: device auth (REST), named relay match, JSON lines as UTF-8
 * in [NAKAMA_OP_APP] match data payloads (same protocol as [HttpLanMatchSession]).
 */
class NakamaVersusSession(
    private val serverKey: String,
    hostRaw: String,
    port: Int,
    useSsl: Boolean,
    private val deviceId: String,
    private val onMatchSeed: (Long) -> Unit,
    private val onPeerEliminated: () -> Unit,
    private val onPeerGarbageRows: (rows: Int, msgId: Long?) -> Unit,
    private val onPeerVersusPause: (msgId: Long?) -> Unit,
    private val onPeerVersusResume: (msgId: Long?) -> Unit,
    private val onPeerLeftGame: (msgId: Long?) -> Unit,
    private val onDisconnected: () -> Unit,
    private val onError: (String) -> Unit,
) : VersusLanSession {
    private val conn = normalizeNakamaConnection(hostRaw, port, useSsl)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(true)
    private val closed = AtomicBoolean(false)

    @Volatile
    private var client: Client? = null

    @Volatile
    private var session: Session? = null

    @Volatile
    private var socket: SocketClient? = null

    @Volatile
    var matchId: String? = null
        private set

    @Volatile
    private var selfUserId: String = ""

    private var isHostSession = false

    @Volatile
    private var joinerReliableOutbound = false

    @Volatile
    private var hostPeerAcceptsReliable = false

    private val nextMsgId = AtomicLong(1)
    private val pendingReliable = ConcurrentHashMap<Long, PendingReliable>()
    private val retransmitExecutor =
        Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "tetris-nakama-retry").apply { isDaemon = true }
        }
    private val sendExecutor =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "tetris-nakama-send").apply { isDaemon = true }
        }

    private val sendLock = Any()
    private val dedupeLock = Any()
    private val dedupeOrder = ArrayDeque<Long>(128)
    private val dedupeSet = HashSet<Long>()
    private val pendingGarbageUntilReliable = ArrayDeque<Int>()
    @Volatile
    private var pendingSendLeftGame = false

    private var hostSeed: Long = 0
    private val hostMatchPublished = AtomicBoolean(false)

    override var onReliableNackFromPeer: ((Long, String) -> Unit)? = null
    override var onReliableSendExhausted: ((Long) -> Unit)? = null

    private data class PendingReliable(
        val line: String,
        var retryCount: Int,
    )

    private fun canSendReliable(): Boolean =
        if (isHostSession) hostPeerAcceptsReliable else joinerReliableOutbound

    private fun sendBytes(data: ByteArray) {
        sendExecutor.execute {
            if (closed.get()) return@execute
            val mid = matchId ?: return@execute
            val sock = socket ?: return@execute
            try {
                sock.sendMatchData(mid, NAKAMA_OP_APP, data)
            } catch (e: Exception) {
                if (!closed.get()) mainHandler.post { onError(e.message ?: "nakama send") }
            }
        }
    }

    private fun sendLineRawUnlocked(line: String) {
        sendBytes(line.toByteArray(StandardCharsets.UTF_8))
    }

    private fun sendLanCap() {
        sendLineRawUnlocked(MatchMessages.lanCapJson())
    }

    private val listener =
        object : AbstractSocketListener() {
            override fun onMatchData(matchData: MatchData) {
                if (matchData.opCode != NAKAMA_OP_APP) return
                val sender = matchData.presence?.userId ?: return
                val data = matchData.data ?: return
                val line =
                    try {
                        String(data, StandardCharsets.UTF_8).trim()
                    } catch (_: Exception) {
                        return
                    }
                if (line.isEmpty()) return
                if (shouldIgnoreSelfEcho(sender, line)) return
                processInboundLine(line)
            }

            override fun onMatchPresence(matchPresence: MatchPresenceEvent) {
                matchPresence.joins?.forEach { p ->
                    val uid = p.userId ?: return@forEach
                    if (uid != selfUserId &&
                        isHostSession &&
                        hostMatchPublished.compareAndSet(false, true)
                    ) {
                        sendBytes(MatchMessages.matchJson(hostSeed).toByteArray(StandardCharsets.UTF_8))
                        mainHandler.post { onMatchSeed(hostSeed) }
                    }
                }
            }

            override fun onDisconnect(t: Throwable?) {
                if (!closed.get()) {
                    mainHandler.post { onDisconnected() }
                }
            }

            override fun onError(error: com.heroiclabs.nakama.Error) {
                if (!closed.get()) {
                    mainHandler.post { onError(error.message ?: "nakama socket error") }
                }
            }
        }

    private fun shouldIgnoreSelfEcho(senderId: String, line: String): Boolean {
        if (senderId != selfUserId) return false
        return when {
            MatchMessages.isPing(line) -> true
            MatchMessages.parseLanCap(line) != null -> true
            MatchMessages.parseMatch(line) != null -> true
            MatchMessages.parseAck(line) != null -> true
            MatchMessages.parseNack(line) != null -> true
            MatchMessages.parseGarbageLine(line) != null -> true
            MatchMessages.isVersusPauseType(line) -> true
            MatchMessages.isVersusResumeType(line) -> true
            MatchMessages.isEliminated(line) -> true
            MatchMessages.isLeftGame(line) -> true
            else -> false
        }
    }

    /** Host: authenticate, create named relay match, share short room code via [onRoomReady]. Match seed is sent when a peer joins. */
    fun startHosting(displayName: String, hostSeed: Long, onRoomReady: (roomCode: String) -> Unit) {
        if (closed.get()) return
        isHostSession = true
        this.hostSeed = hostSeed
        hostMatchPublished.set(false)
        thread(name = "tetris-nakama-host") {
            try {
                if (closed.get()) return@thread
                val c = DefaultClient(serverKey, conn.host, conn.port, conn.useSsl)
                client = c
                val sess =
                    authenticateDeviceSessionRest(
                        conn.host,
                        conn.port,
                        conn.useSsl,
                        serverKey,
                        deviceId,
                        displayName.ifBlank { "Player" }.trim(),
                    )
                session = sess
                selfUserId = sess.userId
                val sock = c.createSocket(conn.port)
                socket = sock
                sock.connect(sess, listener).get()
                val roomCode = generateLookoutNakamaRoomCode()
                val roomKey = lookoutNakamaRoomKeyFromCode(roomCode)
                val created = sock.createMatchNamed(roomKey).get()
                matchId = created.matchId
                mainHandler.post { onRoomReady(roomCode) }
                thread(name = "tetris-nakama-hb", isDaemon = true) { hostHeartbeatLoop() }
            } catch (e: Exception) {
                if (!closed.get()) mainHandler.post { onError(e.message ?: "nakama host failed") }
            }
        }
    }

    /** Joiner: join relay match by 6-character code or full relay id. */
    fun connectJoiner(displayName: String, roomInput: String) {
        val resolved =
            resolveLookoutNakamaJoinMatchId(roomInput)
                ?: run {
                    mainHandler.post { onError("Invalid room code") }
                    return
                }
        if (closed.get()) return
        isHostSession = false
        thread(name = "tetris-nakama-join") {
            try {
                if (closed.get()) return@thread
                val c = DefaultClient(serverKey, conn.host, conn.port, conn.useSsl)
                client = c
                val sess =
                    authenticateDeviceSessionRest(
                        conn.host,
                        conn.port,
                        conn.useSsl,
                        serverKey,
                        deviceId,
                        displayName.ifBlank { "Player" }.trim(),
                    )
                session = sess
                selfUserId = sess.userId
                val sock = c.createSocket(conn.port)
                socket = sock
                sock.connect(sess, listener).get()
                matchId = resolved
                sock.joinMatch(resolved).get()
            } catch (e: Exception) {
                if (!closed.get()) mainHandler.post { onError(e.message ?: "nakama join failed") }
            }
        }
    }

    private fun hostHeartbeatLoop() {
        while (running.get() && isHostSession && !closed.get()) {
            try {
                Thread.sleep(12_000L)
            } catch (_: InterruptedException) {
                break
            }
            if (!running.get() || closed.get()) break
            sendBytes(MatchMessages.pingJson().toByteArray(StandardCharsets.UTF_8))
        }
    }

    private fun processInboundLine(line: String) {
        mainHandler.post {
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
                    if (isHostSession) {
                    } else {
                        synchronized(sendLock) {
                            if (proto >= MatchMessages.PROTO_V2) {
                                joinerReliableOutbound = true
                            }
                            flushPendingGarbageSendsLocked()
                        }
                        if (proto >= MatchMessages.PROTO_V2) {
                            sendLanCap()
                        }
                        onMatchSeed(seed)
                    }
                }
                MatchMessages.parseAck(line) != null -> {
                    pendingReliable.remove(MatchMessages.parseAck(line)!!)
                }
                MatchMessages.parseNack(line) != null -> {
                    val (mid, reason) = MatchMessages.parseNack(line)!!
                    pendingReliable.remove(mid)
                    onReliableNackFromPeer?.invoke(mid, reason)
                }
                MatchMessages.parseGarbageLine(line) != null -> {
                    val (rows, msgId) = MatchMessages.parseGarbageLine(line)!!
                    handleInboundGarbage(rows, msgId)
                }
                MatchMessages.isVersusPauseType(line) -> {
                    handleInboundPause(parseOptionalMsgId(line, "versusPause"))
                }
                MatchMessages.isVersusResumeType(line) -> {
                    handleInboundResume(parseOptionalMsgId(line, "versusResume"))
                }
                MatchMessages.isEliminated(line) -> onPeerEliminated()
                MatchMessages.isLeftGame(line) -> {
                    handleInboundLeftGame(parseOptionalMsgId(line, "leftGame"))
                }
            }
        }
    }

    private fun parseOptionalMsgId(line: String, expectedType: String): Long? =
        try {
            val o = JSONObject(line)
            when {
                o.optString("type") != expectedType -> null
                !o.has("msgId") -> null
                else -> o.getLong("msgId")
            }
        } catch (_: Exception) {
            null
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

    private fun handleInboundLeftGame(msgId: Long?) {
        if (msgId != null) {
            if (!rememberDedupe(msgId)) {
                sendAck(msgId)
                return
            }
        }
        onPeerLeftGame(msgId)
    }

    private fun queueReliableSend(msgId: Long, line: String) {
        pendingReliable[msgId] = PendingReliable(line, 0)
        synchronized(sendLock) {
            sendLineRawUnlocked(line)
        }
        scheduleRetry(msgId)
    }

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

    override fun sendAck(msgId: Long) {
        synchronized(sendLock) {
            sendLineRawUnlocked(MatchMessages.ackJson(msgId))
        }
    }

    override fun sendNack(msgId: Long, reason: String) {
        synchronized(sendLock) {
            sendLineRawUnlocked(MatchMessages.nackJson(msgId, reason))
        }
    }

    override fun sendEliminated(score: Int, lines: Int) {
        synchronized(sendLock) {
            sendLineRawUnlocked(MatchMessages.eliminatedJson(score, lines))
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
                sendLineRawUnlocked(MatchMessages.versusPauseJsonLegacy())
            }
        }
    }

    override fun sendVersusResume() {
        if (canSendReliable()) {
            val id = nextMsgId.getAndIncrement()
            queueReliableSend(id, MatchMessages.versusResumeJson(id))
        } else {
            synchronized(sendLock) {
                sendLineRawUnlocked(MatchMessages.versusResumeJsonLegacy())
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
        closed.set(true)
        running.set(false)
        onReliableNackFromPeer = null
        onReliableSendExhausted = null
        retransmitExecutor.shutdownNow()
        sendExecutor.shutdown()
        pendingReliable.clear()
        runCatching {
            val mid = matchId
            val sock = socket
            if (mid != null && sock != null) {
                sock.leaveMatch(mid).get()
            }
        }
        runCatching { socket?.disconnectSocket() }
        socket = null
        session = null
        client = null
        matchId = null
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
