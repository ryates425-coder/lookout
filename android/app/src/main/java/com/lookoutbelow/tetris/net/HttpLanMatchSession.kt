package com.lookoutbelow.tetris.net

import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.HashSet
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.math.min
import org.json.JSONObject

private const val NANO_READ_TIMEOUT_MS = 5 * 60 * 1000

/** Locx-style HTTP long-poll transport; same JSON line protocol as [LanMatchSession]. */
class HttpLanMatchSession(
    private val onMatchSeed: (Long) -> Unit,
    private val onPeerEliminated: () -> Unit,
    private val onPeerGarbageRows: (rows: Int, msgId: Long?) -> Unit,
    private val onPeerVersusPause: (msgId: Long?) -> Unit,
    private val onPeerVersusResume: (msgId: Long?) -> Unit,
    private val onPeerLeftGame: (msgId: Long?) -> Unit,
    private val onDisconnected: () -> Unit,
    private val onError: (String) -> Unit,
    private val onHostListening: (() -> Unit)? = null,
    private val connectivityManager: ConnectivityManager? = null,
    private val bindNetwork: Network? = null,
) : VersusLanSession {
    private val running = AtomicBoolean(true)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val httpPort = VersusHeadToHeadConfig.LAN_HTTP_PORT

    @Volatile
    var advertisedHostDisplayName: String = ""

    override var onReliableNackFromPeer: ((Long, String) -> Unit)? = null
    override var onReliableSendExhausted: ((Long) -> Unit)? = null

    private var nano: GameHttpServer? = null
    private var processNetworkBound: Network? = null

    private val peerLock = Any()
    private var gamePeer: HttpPeer? = null

    private data class HttpPeer(val token: String, val outbound: LinkedBlockingQueue<String>)

    @Volatile
    private var clientBaseUrl: String? = null
    @Volatile
    private var clientToken: String? = null
    private var clientThread: Thread? = null

    private var isHostSession = false
    @Volatile
    private var joinerReliableOutbound = false
    @Volatile
    private var hostPeerAcceptsReliable = false
    private val nextMsgId = AtomicLong(1)
    private val pendingReliable = ConcurrentHashMap<Long, PendingReliable>()
    private val retransmitExecutor =
        Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "tetris-http-lan-retry").apply { isDaemon = true }
        }
    private val sendLock = Any()
    private val dedupeLock = Any()
    private val dedupeOrder = ArrayDeque<Long>(128)
    private val dedupeSet = HashSet<Long>()

    /** Versus garbage queued until reliable outbound is negotiated (host waits for joiner's lanCap). */
    private val pendingGarbageUntilReliable = ArrayDeque<Int>()

    @Volatile
    private var pendingSendLeftGame = false

    private val clientSendExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "tetris-http-client-send").apply { isDaemon = true }
    }

    private data class PendingReliable(
        val line: String,
        var retryCount: Int,
    )

    private fun canSendReliable(): Boolean =
        if (isHostSession) hostPeerAcceptsReliable else joinerReliableOutbound

    /** Start NanoHTTPD; call [onHostListening] when listening. */
    fun beginHosting(): Boolean {
        isHostSession = true
        return try {
            val cm = connectivityManager
            val net = bindNetwork
            if (net != null && cm != null && cm.bindProcessToNetwork(net)) {
                processNetworkBound = net
            }
            val s = GameHttpServer()
            nano = s
            s.start(NANO_READ_TIMEOUT_MS, false)
            mainHandler.post { onHostListening?.invoke() }
            thread(name = "tetris-http-heartbeat", isDaemon = true) { hostHeartbeatLoop() }
            true
        } catch (e: Exception) {
            unbindProcessNetwork()
            onError(e.message ?: "http host")
            false
        }
    }

    /** Joiner: POST hello then poll loop. */
    fun connectClient(displayName: String, baseUrl: String) {
        isHostSession = false
        clientThread?.interrupt()
        clientThread =
            thread(name = "tetris-http-client") {
                try {
                    val base = baseUrl.trimEnd('/')
                    val hello =
                        JSONObject()
                            .put("type", "clientHello")
                            .put("displayName", displayName.trim().ifBlank { "Player" })
                            .put("proto", MatchMessages.PROTO_V2)
                            .toString()
                            .toByteArray(StandardCharsets.UTF_8)
                    val conn =
                        (URL("$base/lookoutbelow/v1/hello").openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            setRequestProperty("Content-Type", "application/json; charset=utf-8")
                            doOutput = true
                            connectTimeout = 15_000
                            readTimeout = 15_000
                        }
                    conn.outputStream.use { it.write(hello) }
                    val code = conn.responseCode
                    if (code != 200) {
                        mainHandler.post { onError("hello http $code") }
                        conn.disconnect()
                        return@thread
                    }
                    val tok = conn.getHeaderField(VersusHeadToHeadConfig.HTTP_TOKEN_HEADER)
                    if (tok.isNullOrBlank()) {
                        mainHandler.post { onError("missing token") }
                        conn.disconnect()
                        return@thread
                    }
                    val body = conn.inputStream.use { it.readBytes().decodeToString().trim() }
                    conn.disconnect()
                    clientBaseUrl = base
                    clientToken = tok
                    if (body.isNotEmpty()) {
                        processInboundLine(body)
                    }
                    while (running.get() && clientToken == tok) {
                        val pollConn =
                            (URL(
                                "$base/lookoutbelow/v1/poll?token=${
                                    URLEncoder.encode(
                                        tok,
                                        Charsets.UTF_8.name(),
                                    )
                                }",
                            ).openConnection() as HttpURLConnection).apply {
                                requestMethod = "GET"
                                connectTimeout = 15_000
                                readTimeout = 120_000
                            }
                        val pollCode =
                            try {
                                pollConn.responseCode
                            } catch (e: Exception) {
                                if (running.get()) mainHandler.post { onError(e.message ?: "poll") }
                                pollConn.disconnect()
                                break
                            }
                        if (pollCode == HttpURLConnection.HTTP_NO_CONTENT) {
                            pollConn.disconnect()
                            continue
                        }
                        if (pollCode != 200) {
                            if (running.get()) mainHandler.post { onError("poll http $pollCode") }
                            pollConn.disconnect()
                            break
                        }
                        val chunk = pollConn.inputStream.use { it.readBytes().decodeToString().trim() }
                        pollConn.disconnect()
                        if (chunk.isNotEmpty()) {
                            processInboundLine(chunk)
                        }
                    }
                } catch (e: Exception) {
                    if (running.get()) mainHandler.post { onError(e.message ?: "client") }
                } finally {
                    if (running.get()) mainHandler.post { onDisconnected() }
                }
            }
    }

    private fun hostHeartbeatLoop() {
        while (running.get() && isHostSession && nano != null) {
            try {
                Thread.sleep(12_000L)
            } catch (_: InterruptedException) {
                break
            }
            if (!running.get()) break
            synchronized(peerLock) {
                val p = gamePeer ?: return@synchronized
                p.outbound.offer(MatchMessages.pingJson())
            }
        }
    }

    private inner class GameHttpServer : NanoHTTPD(httpPort) {
        override fun useGzipWhenAccepted(r: NanoHTTPD.Response): Boolean = false

        override fun serve(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
            val path = session.uri.substringBefore('?').let { p -> if (p.startsWith("/")) p else "/$p" }
            return try {
                when (session.method) {
                    NanoHTTPD.Method.POST ->
                        when (path) {
                            "/lookoutbelow/v1/hello" -> serveHello(session)
                            "/lookoutbelow/v1/send" -> serveSend(session)
                            else -> plain(NanoHTTPD.Response.Status.NOT_FOUND, "not found")
                        }
                    NanoHTTPD.Method.GET ->
                        when (path) {
                            "/lookoutbelow/v1/poll" -> servePoll(session)
                            "/lookoutbelow/v1/session_info" -> serveSessionInfo()
                            else -> plain(NanoHTTPD.Response.Status.NOT_FOUND, "not found")
                        }
                    else -> plain(NanoHTTPD.Response.Status.NOT_FOUND, "not found")
                }
            } catch (e: Exception) {
                plain(NanoHTTPD.Response.Status.INTERNAL_ERROR, e.message ?: "error")
            }
        }
    }

    private fun serveSessionInfo(): NanoHTTPD.Response {
        val json = JSONObject().put("hostDisplayName", advertisedHostDisplayName).toString()
        val bytes = json.toByteArray(StandardCharsets.UTF_8)
        return NanoHTTPD.newFixedLengthResponse(
            NanoHTTPD.Response.Status.OK,
            "application/json; charset=utf-8",
            ByteArrayInputStream(bytes),
            bytes.size.toLong(),
        )
    }

    private fun serveHello(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val body = readRequestBody(session)
        val text = body.decodeToString().trim()
        val jo =
            try {
                JSONObject(text)
            } catch (_: Exception) {
                return plain(NanoHTTPD.Response.Status.BAD_REQUEST, "json")
            }
        if (jo.optString("type") != "clientHello") {
            return plain(NanoHTTPD.Response.Status.BAD_REQUEST, "expected clientHello")
        }
        jo.optString("displayName", "Player") // reserved for future host UI
        val seed = System.currentTimeMillis() xor System.nanoTime()
        val token: String
        synchronized(peerLock) {
            if (gamePeer != null) {
                return plain(NanoHTTPD.Response.Status.BAD_REQUEST, "room full")
            }
            token = UUID.randomUUID().toString()
            gamePeer = HttpPeer(token, LinkedBlockingQueue())
        }
        mainHandler.post { onMatchSeed(seed) }
        val matchLine = MatchMessages.matchJson(seed)
        val bytes = matchLine.toByteArray(StandardCharsets.UTF_8)
        return NanoHTTPD.newFixedLengthResponse(
            NanoHTTPD.Response.Status.OK,
            "text/plain; charset=utf-8",
            ByteArrayInputStream(bytes),
            bytes.size.toLong(),
        ).apply { addHeader(VersusHeadToHeadConfig.HTTP_TOKEN_HEADER, token) }
    }

    private fun serveSend(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val token =
            session.parameters["token"]?.firstOrNull()
                ?: return plain(NanoHTTPD.Response.Status.BAD_REQUEST, "token")
        val body = readRequestBody(session)
        val line = body.decodeToString().trim()
        if (line.isEmpty()) {
            return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.NO_CONTENT, NanoHTTPD.MIME_PLAINTEXT, "")
        }
        synchronized(peerLock) {
            val p = gamePeer
            if (p == null || p.token != token) {
                return plain(NanoHTTPD.Response.Status.NOT_FOUND, "peer")
            }
        }
        processInboundLine(line)
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.NO_CONTENT, NanoHTTPD.MIME_PLAINTEXT, "")
    }

    private fun servePoll(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val token =
            session.parameters["token"]?.firstOrNull()
                ?: return plain(NanoHTTPD.Response.Status.BAD_REQUEST, "token")
        val q =
            synchronized(peerLock) {
                val p = gamePeer
                if (p == null || p.token != token) {
                    return plain(NanoHTTPD.Response.Status.NOT_FOUND, "peer")
                }
                p.outbound
            }
        val line = q.poll(55, TimeUnit.SECONDS)
        return if (line == null) {
            NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.NO_CONTENT, NanoHTTPD.MIME_PLAINTEXT, "")
        } else {
            val bytes = line.toByteArray(StandardCharsets.UTF_8)
            NanoHTTPD.newFixedLengthResponse(
                NanoHTTPD.Response.Status.OK,
                "text/plain; charset=utf-8",
                ByteArrayInputStream(bytes),
                bytes.size.toLong(),
            )
        }
    }

    private fun plain(status: NanoHTTPD.Response.Status, msg: String): NanoHTTPD.Response =
        NanoHTTPD.newFixedLengthResponse(status, NanoHTTPD.MIME_PLAINTEXT, msg)

    private fun readRequestBody(session: NanoHTTPD.IHTTPSession): ByteArray {
        val rawLen = session.headers["content-length"] ?: return ByteArray(0)
        val len = rawLen.toIntOrNull() ?: 0
        if (len <= 0) return ByteArray(0)
        val buf = ByteArray(len)
        var off = 0
        val input = session.inputStream
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n <= 0) break
            off += n
        }
        return if (off == len) buf else buf.copyOf(off)
    }

    private fun sendLineToPeer(line: String) {
        if (isHostSession) {
            synchronized(peerLock) {
                gamePeer?.outbound?.offer(line)
            }
        } else {
            val base = clientBaseUrl ?: return
            val tok = clientToken ?: return
            clientSendExecutor.execute {
                // Do not bail when [running] is false: [close] may run on the main thread
                // while this POST is still queued; we still need to deliver teardown lines (e.g. leftGame).
                runCatching {
                    val conn =
                        (URL(
                            "$base/lookoutbelow/v1/send?token=${
                                URLEncoder.encode(
                                    tok,
                                    Charsets.UTF_8.name(),
                                )
                            }",
                        ).openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                            doOutput = true
                            connectTimeout = 15_000
                            readTimeout = 30_000
                        }
                    conn.outputStream.use { out ->
                        out.write(line.toByteArray(StandardCharsets.UTF_8))
                    }
                    val c = conn.responseCode
                    conn.disconnect()
                    if (c != HttpURLConnection.HTTP_NO_CONTENT && running.get()) {
                        mainHandler.post { onError("send http $c") }
                    }
                }.onFailure { e ->
                    if (running.get()) mainHandler.post { onError(e.message ?: "send") }
                }
            }
        }
    }

    private fun sendLineRawUnlocked(line: String) {
        sendLineToPeer(line)
    }

    private fun sendLanCap() {
        sendLineRawUnlocked(MatchMessages.lanCapJson())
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
                        // Host already published seed in HTTP hello response.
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
        onPeerLeftGame(msgId)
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

    private fun unbindProcessNetwork() {
        val cm = connectivityManager
        if (processNetworkBound != null && cm != null) {
            cm.bindProcessToNetwork(null)
            processNetworkBound = null
        }
    }

    override fun close() {
        running.set(false)
        onReliableNackFromPeer = null
        onReliableSendExhausted = null
        clientThread?.interrupt()
        clientThread = null
        try {
            retransmitExecutor.shutdownNow()
        } catch (_: Exception) {
        }
        pendingReliable.clear()
        try {
            clientSendExecutor.shutdown()
            if (!clientSendExecutor.awaitTermination(3, TimeUnit.SECONDS)) {
                clientSendExecutor.shutdownNow()
            }
        } catch (_: InterruptedException) {
            clientSendExecutor.shutdownNow()
            Thread.currentThread().interrupt()
        } catch (_: Exception) {
            clientSendExecutor.shutdownNow()
        }
        clientToken = null
        clientBaseUrl = null
        try {
            nano?.stop()
        } catch (_: Exception) {
        }
        nano = null
        synchronized(peerLock) {
            gamePeer = null
        }
        unbindProcessNetwork()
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
