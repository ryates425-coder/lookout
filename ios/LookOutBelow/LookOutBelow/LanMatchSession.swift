import Foundation
import Network

/// JSON line protocol aligned with Android. Proto v2: `proto` on match, joiner sends `lanCap`, versus uses `msgId` + ack/nack + retransmit.
final class LanMatchSession {
    private static let protoV2 = 2
    private let queue = DispatchQueue(label: "com.lookoutbelow.tetris.lan")
    private var listener: NWListener?
    private var conn: NWConnection?
    private var recvBuffer = Data()
    private var running = true
    private var pendingHostSeed: Int64?
    private var heartbeat: DispatchSourceTimer?

    private var isHostSession = false
    private var joinerReliableOutbound = false
    private var hostPeerAcceptsReliable = false
    private var nextMsgId: Int64 = 1
    private var pendingReliable: [Int64: (line: String, retryCount: Int)] = [:]
    private let dedupeLock = NSLock()
    private var dedupeOrder: [Int64] = []
    private var dedupeSet = Set<Int64>()

    private var pendingGarbageUntilReliable: [Int] = []
    private var pendingSendLeftGame = false

    var onMatchSeed: ((Int64) -> Void)?
    var onPeerEliminated: (() -> Void)?
    var onPeerLeftGame: ((_ msgId: Int64?) -> Void)?
    var onDisconnected: (() -> Void)?
    var onError: ((String) -> Void)?
    var onReliableNackFromPeer: ((_ msgId: Int64, _ reason: String) -> Void)?
    var onReliableSendExhausted: ((_ msgId: Int64) -> Void)?

    var onInboundVersusPause: ((_ ackMsgId: Int64?) -> Void)?
    var onInboundVersusResume: ((_ ackMsgId: Int64?) -> Void)?
    var onInboundVersusGarbage: ((_ rows: Int, _ ackMsgId: Int64?) -> Void)?

    /// Called on the main queue once the host listener is ready (before a peer connects).
    var onHostListening: (() -> Void)?
    private var hostReadyNotified = false

    func host() {
        isHostSession = true
        hostReadyNotified = false
        let p = NWParameters.tcp
        let lis = NWListener(using: p, on: NWEndpoint.Port(rawValue: 17339)!)
        listener = lis
        lis.stateUpdateHandler = { [weak self] state in
            guard let self else { return }
            switch state {
            case .ready:
                if !self.hostReadyNotified {
                    self.hostReadyNotified = true
                    DispatchQueue.main.async { self.onHostListening?() }
                }
            case .failed(let err):
                self.onError?(err.debugDescription)
            default:
                break
            }
        }
        lis.newConnectionHandler = { [weak self] c in
            lis.cancel()
            self?.listener = nil
            let seed = Int64(Date().timeIntervalSince1970 * 1000) ^ Int64.random(in: .min ... .max)
            self?.pendingHostSeed = seed
            self?.attach(c)
            c.start(queue: self?.queue ?? .main)
        }
        lis.start(queue: queue)
    }

    func join(host ip: String) {
        isHostSession = false
        let endpoint = NWEndpoint.hostPort(host: NWEndpoint.Host(ip), port: NWEndpoint.Port(integerLiteral: 17339))
        let c = NWConnection(to: endpoint, using: .tcp)
        attach(c)
        c.start(queue: queue)
    }

    private func attach(_ c: NWConnection) {
        conn = c
        c.stateUpdateHandler = { [weak self] state in
            guard let self else { return }
            switch state {
            case .ready:
                if let seed = self.pendingHostSeed {
                    self.pendingHostSeed = nil
                    let matchLine =
                        "{\"type\":\"match\",\"seed\":\(seed),\"proto\":\(Self.protoV2)}"
                    self.sendLineOnQueue(matchLine)
                    DispatchQueue.main.async {
                        self.onMatchSeed?(seed)
                    }
                }
                self.receiveLoop()
                self.startHeartbeat()
            case .failed(let err):
                if self.running { self.onError?(err.debugDescription) }
                self.finishDisconnect()
            case .cancelled:
                self.finishDisconnect()
            default:
                break
            }
        }
    }

    private func receiveLoop() {
        conn?.receive(minimumIncompleteLength: 1, maximumLength: 64_000) { [weak self] data, _, isComplete, err in
            guard let self else { return }
            if let err {
                if self.running { self.finishDisconnect() }
                return
            }
            if let data, !data.isEmpty {
                self.recvBuffer.append(data)
                self.drainLines()
            }
            if isComplete {
                self.finishDisconnect()
                return
            }
            self.receiveLoop()
        }
    }

    private func drainLines() {
        while let r = recvBuffer.range(of: Data([10])) {
            let line = recvBuffer.subdata(in: 0 ..< r.lowerBound)
            recvBuffer.removeSubrange(0 ..< r.upperBound)
            if let s = String(data: line, encoding: .utf8) {
                handleLine(s.trimmingCharacters(in: .whitespacesAndNewlines))
            }
        }
    }

    private func jsonDict(_ line: String) -> [String: Any]? {
        guard let d = line.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: d) as? [String: Any] else { return nil }
        return obj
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

    private func handleLine(_ line: String) {
        guard let obj = jsonDict(line), let type = obj["type"] as? String else { return }
        switch type {
        case "ping":
            return
        case "lanCap":
            let proto = (obj["proto"] as? Int) ?? (obj["proto"] as? NSNumber).map { $0.intValue } ?? Self.protoV2
            if isHostSession && proto >= Self.protoV2 {
                hostPeerAcceptsReliable = true
            }
            flushPendingGarbage()
        case "match":
            let seed: Int64? =
                (obj["seed"] as? Int64) ?? (obj["seed"] as? NSNumber).map { $0.int64Value }
            let proto = (obj["proto"] as? Int) ?? (obj["proto"] as? NSNumber).map { $0.intValue } ?? 1
            if let seed {
                if !isHostSession && proto >= Self.protoV2 {
                    joinerReliableOutbound = true
                    sendLanCap()
                }
                flushPendingGarbage()
                DispatchQueue.main.async { self.onMatchSeed?(seed) }
            }
        case "ack":
            if let num = obj["msgId"] as? NSNumber {
                handleInboundAck(num.int64Value)
            } else if let mid = obj["msgId"] as? Int64 {
                handleInboundAck(mid)
            }
        case "nack":
            let mid: Int64? =
                (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map { $0.int64Value }
            let reason = (obj["reason"] as? String) ?? VersusNackReason.badPayload
            if let mid { handleInboundNack(mid, reason: reason) }
        case "garbage":
            let rows: Int? =
                (obj["rows"] as? Int) ?? (obj["rows"] as? NSNumber).map { $0.intValue }
            guard let rows, rows > 0 else { return }
            let msgId: Int64? =
                (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map { $0.int64Value }
            handleInboundGarbage(rows: rows, msgId: msgId)
        case "versusPause":
            let msgId: Int64? =
                (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map { $0.int64Value }
            handleInboundPause(msgId: msgId)
        case "versusResume":
            let msgId: Int64? =
                (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map { $0.int64Value }
            handleInboundResume(msgId: msgId)
        case "eliminated":
            DispatchQueue.main.async { self.onPeerEliminated?() }
        case "leftGame":
            let msgId: Int64? =
                (obj["msgId"] as? Int64) ?? (obj["msgId"] as? NSNumber).map { $0.int64Value }
            handleInboundLeftGame(msgId: msgId)
        default:
            break
        }
    }

    private func canSendReliable() -> Bool {
        if isHostSession { return hostPeerAcceptsReliable }
        return joinerReliableOutbound
    }

    private func sendLanCap() {
        let line = "{\"type\":\"lanCap\",\"proto\":\(Self.protoV2)}"
        sendLineOnQueue(line)
    }

    private func handleInboundAck(_ msgId: Int64) {
        pendingReliable.removeValue(forKey: msgId)
    }

    private func handleInboundNack(_ msgId: Int64, reason: String) {
        pendingReliable.removeValue(forKey: msgId)
        DispatchQueue.main.async { [weak self] in
            self?.onReliableNackFromPeer?(msgId, reason)
        }
    }

    private func handleInboundGarbage(rows: Int, msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onInboundVersusGarbage?(rows, msgId)
    }

    private func handleInboundPause(msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onInboundVersusPause?(msgId)
    }

    private func handleInboundResume(msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onInboundVersusResume?(msgId)
    }

    private func handleInboundLeftGame(msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onPeerLeftGame?(msgId)
    }

    /// Call only from `queue`.
    private func queueReliableSend(msgId: Int64, line: String) {
        pendingReliable[msgId] = (line, 0)
        sendLineRaw(line)
        scheduleRetry(msgId: msgId)
    }

    /// Retransmit with exponential backoff until ack or session close — never drop after a fixed count.
    private func scheduleRetry(msgId: Int64) {
        guard let entry = pendingReliable[msgId] else { return }
        let exp = min(entry.retryCount, 6)
        let delayMs = min(30_000, 400 * (1 << exp))
        queue.asyncAfter(deadline: .now() + .milliseconds(delayMs)) { [weak self] in
            guard let self, self.running else { return }
            guard var p = self.pendingReliable[msgId] else { return }
            p.retryCount += 1
            self.pendingReliable[msgId] = p
            self.sendLineOnQueue(p.line)
            if self.pendingReliable[msgId] != nil {
                self.scheduleRetry(msgId: msgId)
            }
        }
    }

    private func flushPendingGarbage() {
        while canSendReliable(), !pendingGarbageUntilReliable.isEmpty {
            let r = pendingGarbageUntilReliable.removeFirst()
            let id = nextMsgId
            nextMsgId += 1
            let line = "{\"type\":\"garbage\",\"rows\":\(r),\"msgId\":\(id)}"
            queueReliableSend(msgId: id, line: line)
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

    private func sendLineOnQueue(_ s: String) {
        queue.async { [weak self] in
            self?.sendLineRaw(s)
        }
    }

    private func sendLineRaw(_ s: String) {
        var data = Data(s.utf8)
        data.append(10)
        conn?.send(content: data, isComplete: false, completion: .contentProcessed { _ in })
    }

    func sendAck(_ msgId: Int64) {
        sendLineOnQueue("{\"type\":\"ack\",\"msgId\":\(msgId)}")
    }

    func sendNack(_ msgId: Int64, reason: String) {
        let esc =
            reason
            .replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "\"", with: "\\\"")
        sendLineOnQueue("{\"type\":\"nack\",\"msgId\":\(msgId),\"reason\":\"\(esc)\"}")
    }

    func sendEliminated(score: Int, lines: Int) {
        sendLineOnQueue("{\"type\":\"eliminated\",\"score\":\(score),\"lines\":\(lines)}")
    }

    func sendLeftGame() {
        // Synchronous with respect to the connection queue so `IOSGameViewModel.stop` does not
        // call `close` before the leave line is submitted (do not call from this `queue` to avoid deadlock).
        queue.sync { [weak self] in
            guard let self else { return }
            if !self.canSendReliable() {
                self.pendingSendLeftGame = true
                return
            }
            self.flushPendingGarbage()
            self.sendLeftGameReliable()
        }
    }

    func sendGarbageRows(rows: Int) {
        guard rows > 0 else { return }
        queue.async { [weak self] in
            guard let self else { return }
            if !self.canSendReliable() {
                self.pendingGarbageUntilReliable.append(rows)
                return
            }
            self.flushPendingGarbage()
            let id = self.nextMsgId
            self.nextMsgId += 1
            let line = "{\"type\":\"garbage\",\"rows\":\(rows),\"msgId\":\(id)}"
            self.queueReliableSend(msgId: id, line: line)
        }
    }

    func sendVersusPause() {
        queue.async { [weak self] in
            guard let self else { return }
            if self.canSendReliable() {
                let id = self.nextMsgId
                self.nextMsgId += 1
                let line = "{\"type\":\"versusPause\",\"msgId\":\(id)}"
                self.queueReliableSend(msgId: id, line: line)
            } else {
                self.sendLineRaw("{\"type\":\"versusPause\"}")
            }
        }
    }

    func sendVersusResume() {
        queue.async { [weak self] in
            guard let self else { return }
            if self.canSendReliable() {
                let id = self.nextMsgId
                self.nextMsgId += 1
                let line = "{\"type\":\"versusResume\",\"msgId\":\(id)}"
                self.queueReliableSend(msgId: id, line: line)
            } else {
                self.sendLineRaw("{\"type\":\"versusResume\"}")
            }
        }
    }

    private func startHeartbeat() {
        cancelHeartbeat()
        let t = DispatchSource.makeTimerSource(queue: queue)
        t.schedule(deadline: .now() + .seconds(12), repeating: .seconds(12))
        t.setEventHandler { [weak self] in
            guard let self, self.running else { return }
            self.sendLineRaw("{\"type\":\"ping\"}")
        }
        t.resume()
        heartbeat = t
    }

    private func cancelHeartbeat() {
        heartbeat?.cancel()
        heartbeat = nil
    }

    private func finishDisconnect() {
        guard running else { return }
        cancelHeartbeat()
        running = false
        pendingReliable.removeAll()
        DispatchQueue.main.async {
            self.onDisconnected?()
        }
    }

    func close() {
        running = false
        onInboundVersusPause = nil
        onInboundVersusResume = nil
        onInboundVersusGarbage = nil
        onReliableNackFromPeer = nil
        onReliableSendExhausted = nil
        pendingReliable.removeAll()
        pendingGarbageUntilReliable.removeAll()
        pendingSendLeftGame = false
        cancelHeartbeat()
        listener?.cancel()
        listener = nil
        conn?.cancel()
        conn = nil
        recvBuffer.removeAll()
        dedupeLock.lock()
        dedupeOrder.removeAll()
        dedupeSet.removeAll()
        dedupeLock.unlock()
    }
}

extension LanMatchSession: VersusLanSession {}

