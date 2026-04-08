import Foundation
import Nakama

private let nakamaOpApp = 1

/// Versus transport over Nakama relay; JSON lines as UTF-8 in opcode [nakamaOpApp] payloads.
final class NakamaVersusSession: VersusLanSession {
    var onReliableNackFromPeer: ((Int64, String) -> Void)?
    var onReliableSendExhausted: ((Int64) -> Void)?

    var onPeerEliminated: (() -> Void)?
    var onPeerLeftGame: ((_ msgId: Int64?) -> Void)?
    var onInboundVersusPause: ((_ ackMsgId: Int64?) -> Void)?
    var onInboundVersusResume: ((_ ackMsgId: Int64?) -> Void)?
    var onInboundVersusGarbage: ((_ rows: Int, _ ackMsgId: Int64?) -> Void)?
    var onMatchSeed: ((Int64) -> Void)?
    var onDisconnected: (() -> Void)?
    var onError: ((String) -> Void)?

    private var grpcClient: GrpcClient?
    private var nakamaSession: Session?
    private var socket: SocketProtocol?
    private var matchId: String?
    private var selfUserId: String = ""

    private var running = true
    private var closed = false
    private var isHostSession = false
    private var joinerReliableOutbound = false
    private var hostPeerAcceptsReliable = false
    private var nextMsgId: Int64 = 1
    private var pendingReliable: [Int64: (line: String, retry: Int)] = [:]
    private var pendingGarbageUntilReliable: [Int] = []
    private var pendingSendLeftGame = false

    private let dedupeLock = NSLock()
    private var dedupeOrder: [Int64] = []
    private var dedupeSet = Set<Int64>()

    private let queue = DispatchQueue(label: "com.lookoutbelow.nakama.versus")

    private var hostSeed: Int64 = 0
    private var hostMatchPublished = false

    private func canSendReliable() -> Bool {
        isHostSession ? hostPeerAcceptsReliable : joinerReliableOutbound
    }

    func startHosting(displayName: String, hostSeed: Int64, conn: LookoutNakamaConnection, onRoomReady: @escaping (String) -> Void) {
        if closed { return }
        isHostSession = true
        self.hostSeed = hostSeed
        hostMatchPublished = false
        Task { await runHost(displayName: displayName, conn: conn, onRoomReady: onRoomReady) }
    }

    func connectJoiner(displayName: String, roomInput: String, conn: LookoutNakamaConnection) {
        if closed { return }
        guard let mid = LookoutNakamaRoomCode.resolveJoinMatchId(input: roomInput) else {
            DispatchQueue.main.async { self.onError?("Invalid room code") }
            return
        }
        isHostSession = false
        Task { await runJoin(displayName: displayName, matchId: mid, conn: conn) }
    }

    private func wireHandlers(socket sock: SocketProtocol) {
        sock.onMatchData = { [weak self] md in
            guard let self else { return }
            guard md.opCode == Int64(nakamaOpApp), md.hasPresence else { return }
            let sender = md.presence.userID
            guard let line = String(data: md.data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines),
                  !line.isEmpty
            else { return }
            if self.shouldIgnoreSelfEcho(sender: sender, line: line) { return }
            self.processInboundLine(line)
        }
        sock.onMatchPresence = { [weak self] ev in
            guard let self else { return }
            for p in ev.joins where p.userID != self.selfUserId && self.isHostSession && !self.hostMatchPublished {
                self.hostMatchPublished = true
                let matchLine =
                    "{\"type\":\"match\",\"seed\":\(self.hostSeed),\"proto\":2}"
                Task { await self.sendLineRaw(matchLine) }
                DispatchQueue.main.async { self.onMatchSeed?(self.hostSeed) }
            }
        }
        sock.onDisconnect = { [weak self] in
            guard let self, !self.closed else { return }
            DispatchQueue.main.async { self.onDisconnected?() }
        }
        sock.onError = { [weak self] err in
            guard let self, !self.closed else { return }
            DispatchQueue.main.async { self.onError?(err.localizedDescription) }
        }
    }

    private func connectSocket(_ sock: SocketProtocol, session: Session) async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            var finished = false
            sock.onConnect = {
                if !finished {
                    finished = true
                    cont.resume()
                }
            }
            sock.onError = { err in
                if !finished {
                    finished = true
                    cont.resume(throwing: err)
                }
            }
            sock.connect(session: session, appearOnline: nil)
        }
    }

    private func shouldIgnoreSelfEcho(sender: String, line: String) -> Bool {
        guard sender == selfUserId else { return false }
        guard let obj = try? JSONSerialization.jsonObject(with: Data(line.utf8)) as? [String: Any],
              let type = obj["type"] as? String
        else { return false }
        switch type {
        case "ping", "lanCap", "match", "ack", "nack", "garbage", "versusPause", "versusResume", "eliminated", "leftGame":
            return true
        default:
            return false
        }
    }

    private func runHost(displayName: String, conn: LookoutNakamaConnection, onRoomReady: @escaping (String) -> Void) async {
        do {
            let client = GrpcClient(serverKey: conn.serverKey, host: conn.host, port: conn.port, ssl: conn.ssl)
            grpcClient = client
            let deviceId = LookoutNakamaDeviceId.resolve()
            let session = try await LookoutNakamaRestAuth.authenticateDevice(
                host: conn.host,
                port: conn.port,
                ssl: conn.ssl,
                serverKey: conn.serverKey,
                deviceId: deviceId,
                username: displayName,
            )
            nakamaSession = session
            selfUserId = session.userId
            let sock = client.createSocket()
            socket = sock
            try await connectSocket(sock, session: session)
            wireHandlers(socket: sock)
            let roomCode = LookoutNakamaRoomCode.generate()
            let key = LookoutNakamaRoomCode.roomKey(normalizedCode: roomCode)
            let m = try await sock.createMatch(name: key)
            matchId = m.matchID
            await MainActor.run { onRoomReady(roomCode) }
            Task { await self.hostHeartbeatLoop(sock: sock) }
        } catch {
            if !closed {
                await MainActor.run { self.onError?(error.localizedDescription) }
            }
        }
    }

    private func runJoin(displayName: String, matchId mid: String, conn: LookoutNakamaConnection) async {
        do {
            let client = GrpcClient(serverKey: conn.serverKey, host: conn.host, port: conn.port, ssl: conn.ssl)
            grpcClient = client
            let deviceId = LookoutNakamaDeviceId.resolve()
            let session = try await LookoutNakamaRestAuth.authenticateDevice(
                host: conn.host,
                port: conn.port,
                ssl: conn.ssl,
                serverKey: conn.serverKey,
                deviceId: deviceId,
                username: displayName,
            )
            nakamaSession = session
            selfUserId = session.userId
            let sock = client.createSocket()
            socket = sock
            try await connectSocket(sock, session: session)
            wireHandlers(socket: sock)
            matchId = mid
            _ = try await sock.joinMatch(matchId: mid, metadata: nil)
        } catch {
            if !closed {
                await MainActor.run { self.onError?(error.localizedDescription) }
            }
        }
    }

    private func hostHeartbeatLoop(sock: SocketProtocol) async {
        while running && !closed && isHostSession {
            try? await Task.sleep(nanoseconds: 12_000_000_000)
            guard running, !closed, let mid = matchId else { break }
            try? await sock.sendMatchData(matchId: mid, opCode: nakamaOpApp, data: Data("{\"type\":\"ping\"}".utf8), presences: nil)
        }
    }

    private func processInboundLine(_ line: String) {
        DispatchQueue.main.async { [weak self] in
            self?.dispatchLine(line)
        }
    }

    private func dispatchLine(_ line: String) {
        guard let obj = try? JSONSerialization.jsonObject(with: Data(line.utf8)) as? [String: Any],
              let type = obj["type"] as? String
        else { return }
        switch type {
        case "ping":
            break
        case "lanCap":
            let proto = (obj["proto"] as? Int) ?? (obj["proto"] as? NSNumber).map { $0.intValue } ?? 2
            if isHostSession, proto >= 2 { hostPeerAcceptsReliable = true }
            flushPendingGarbage()
        case "match":
            let seed = (obj["seed"] as? Int64) ?? (obj["seed"] as? NSNumber).map { $0.int64Value } ?? 0
            let proto = (obj["proto"] as? Int) ?? (obj["proto"] as? NSNumber).map { $0.intValue } ?? 1
            if isHostSession { break }
            if proto >= 2 {
                joinerReliableOutbound = true
                Task { await sendLineRaw("{\"type\":\"lanCap\",\"proto\":2}") }
            }
            flushPendingGarbage()
            onMatchSeed?(seed)
        case "ack":
            if let mid = (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map({ $0.int64Value }) {
                pendingReliable.removeValue(forKey: mid)
            }
        case "nack":
            let mid = (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map { $0.int64Value }
            let reason = (obj["reason"] as? String) ?? VersusNackReason.badPayload
            if let mid {
                pendingReliable.removeValue(forKey: mid)
                onReliableNackFromPeer?(mid, reason)
            }
        case "garbage":
            let rows = (obj["rows"] as? Int) ?? (obj["rows"] as? NSNumber).map { $0.intValue } ?? 0
            let msgId: Int64? = (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map { $0.int64Value }
            handleGarbage(rows: rows, msgId: msgId)
        case "versusPause":
            handlePause(msgId: parseMsgId(obj))
        case "versusResume":
            handleResume(msgId: parseMsgId(obj))
        case "eliminated":
            onPeerEliminated?()
        case "leftGame":
            handleLeft(msgId: parseMsgId(obj))
        default:
            break
        }
    }

    private func parseMsgId(_ obj: [String: Any]) -> Int64? {
        (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map { $0.int64Value }
    }

    private func rememberDedupe(_ msgId: Int64) -> Bool {
        dedupeLock.lock()
        defer { dedupeLock.unlock() }
        if dedupeSet.contains(msgId) { return false }
        dedupeSet.insert(msgId)
        dedupeOrder.append(msgId)
        while dedupeOrder.count > 128 {
            let old = dedupeOrder.removeFirst()
            dedupeSet.remove(old)
        }
        return true
    }

    private func handleGarbage(rows: Int, msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onInboundVersusGarbage?(rows, msgId)
    }

    private func handlePause(msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onInboundVersusPause?(msgId)
    }

    private func handleResume(msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onInboundVersusResume?(msgId)
    }

    private func handleLeft(msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onPeerLeftGame?(msgId)
    }

    private func sendLineRaw(_ line: String) async {
        guard let mid = matchId, let sock = socket, running, !closed else { return }
        do {
            try await sock.sendMatchData(matchId: mid, opCode: nakamaOpApp, data: Data(line.utf8), presences: nil)
        } catch {
            if !closed {
                await MainActor.run { self.onError?(error.localizedDescription) }
            }
        }
    }

    private func sendLineToPeer(_ line: String) {
        Task { await sendLineRaw(line) }
    }

    private func queueReliableSend(msgId: Int64, line: String) {
        pendingReliable[msgId] = (line: line, retry: 0)
        sendLineToPeer(line)
        scheduleRetry(msgId: msgId)
    }

    private func flushPendingGarbage() {
        while canSendReliable(), !pendingGarbageUntilReliable.isEmpty {
            let r = pendingGarbageUntilReliable.removeFirst()
            let id = nextMsgId
            nextMsgId += 1
            queueReliableSend(msgId: id, line: "{\"type\":\"garbage\",\"rows\":\(r),\"msgId\":\(id)}")
        }
        if pendingSendLeftGame, canSendReliable() {
            pendingSendLeftGame = false
            sendLeftGameReliable()
        }
    }

    private func sendLeftGameReliable() {
        let id = nextMsgId
        nextMsgId += 1
        queueReliableSend(msgId: id, line: "{\"type\":\"leftGame\",\"msgId\":\(id)}")
    }

    private func scheduleRetry(msgId: Int64) {
        guard let entry = pendingReliable[msgId] else { return }
        let exp = min(entry.retry, 6)
        let delayMs = min(30_000, 400 * (1 << exp))
        queue.asyncAfter(deadline: .now() + .milliseconds(delayMs)) { [weak self] in
            guard let self, self.running else { return }
            guard var p = self.pendingReliable[msgId] else { return }
            p.retry += 1
            self.pendingReliable[msgId] = p
            self.sendLineToPeer(p.line)
            if self.pendingReliable[msgId] != nil {
                self.scheduleRetry(msgId: msgId)
            }
        }
    }

    func sendAck(_ msgId: Int64) {
        sendLineToPeer("{\"type\":\"ack\",\"msgId\":\(msgId)}")
    }

    func sendNack(_ msgId: Int64, reason: String) {
        let esc = reason.replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: "\"", with: "\\\"")
        sendLineToPeer("{\"type\":\"nack\",\"msgId\":\(msgId),\"reason\":\"\(esc)\"}")
    }

    func sendEliminated(score: Int, lines: Int) {
        sendLineToPeer("{\"type\":\"eliminated\",\"score\":\(score),\"lines\":\(lines)}")
    }

    func sendLeftGame() {
        if !canSendReliable() {
            pendingSendLeftGame = true
            return
        }
        flushPendingGarbage()
        sendLeftGameReliable()
    }

    func sendGarbageRows(rows: Int) {
        guard rows > 0 else { return }
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            if !self.canSendReliable() {
                self.pendingGarbageUntilReliable.append(rows)
                return
            }
            self.flushPendingGarbage()
            let id = self.nextMsgId
            self.nextMsgId += 1
            self.queueReliableSend(msgId: id, line: "{\"type\":\"garbage\",\"rows\":\(rows),\"msgId\":\(id)}")
        }
    }

    func sendVersusPause() {
        if canSendReliable() {
            let id = nextMsgId
            nextMsgId += 1
            queueReliableSend(msgId: id, line: "{\"type\":\"versusPause\",\"msgId\":\(id)}")
        } else {
            sendLineToPeer("{\"type\":\"versusPause\"}")
        }
    }

    func sendVersusResume() {
        if canSendReliable() {
            let id = nextMsgId
            nextMsgId += 1
            queueReliableSend(msgId: id, line: "{\"type\":\"versusResume\",\"msgId\":\(id)}")
        } else {
            sendLineToPeer("{\"type\":\"versusResume\"}")
        }
    }

    func close() {
        closed = true
        running = false
        onReliableNackFromPeer = nil
        onReliableSendExhausted = nil
        pendingReliable.removeAll()
        Task { [weak self] in
            guard let self else { return }
            if let mid = self.matchId, let sock = self.socket {
                try? await sock.leaveMatch(matchId: mid)
            }
            self.socket?.disconnect()
            self.socket = nil
            if let c = self.grpcClient {
                try? await c.disconnect()
            }
            self.grpcClient = nil
            self.nakamaSession = nil
            self.matchId = nil
        }
        dedupeLock.lock()
        dedupeOrder.removeAll()
        dedupeSet.removeAll()
        dedupeLock.unlock()
        pendingGarbageUntilReliable.removeAll()
        pendingSendLeftGame = false
    }
}
