import Foundation
import Network

private enum LookoutH2hHttp {
    static let port: UInt16 = 28_765
    static let tokenHeader = "X-LookOut-Below-Token"
}

/// Locx-style HTTP long-poll; same JSON lines as [LanMatchSession].
final class HttpLanMatchSession: VersusLanSession {
    var onMatchSeed: ((Int64) -> Void)?
    var onPeerEliminated: (() -> Void)?
    var onPeerLeftGame: ((_ msgId: Int64?) -> Void)?
    var onInboundVersusPause: ((_ ackMsgId: Int64?) -> Void)?
    var onInboundVersusResume: ((_ ackMsgId: Int64?) -> Void)?
    var onInboundVersusGarbage: ((_ rows: Int, _ ackMsgId: Int64?) -> Void)?
    var onDisconnected: (() -> Void)?
    var onError: ((String) -> Void)?
    var onReliableNackFromPeer: ((_ msgId: Int64, _ reason: String) -> Void)?
    var onReliableSendExhausted: ((_ msgId: Int64) -> Void)?

    var advertisedHostDisplayName: String = ""

    private let queue = DispatchQueue(label: "com.lookoutbelow.tetris.httplan")
    /// Completion handlers run off the main thread so `sendLeftGame` can wait without deadlock.
    private let blockingSendSession: URLSession = {
        let op = OperationQueue()
        op.maxConcurrentOperationCount = 4
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 5
        c.timeoutIntervalForResource = 8
        return URLSession(configuration: c, delegate: nil, delegateQueue: op)
    }()
    private var http: LanHttpServer?
    private var clientTask: Task<Void, Never>?
    private var running = true

    private let sync = NSLock()
    private var gamePeer: HttpPeer?
    private var clientBaseUrl: String?
    private var clientToken: String?

    private var isHostSession = false
    private var joinerReliableOutbound = false
    private var hostPeerAcceptsReliable = false
    private var nextMsgId: Int64 = 1
    private var pendingReliable: [Int64: (line: String, retry: Int)] = [:]
    private let dedupeLock = NSLock()
    private var dedupeOrder: [Int64] = []
    private var dedupeSet = Set<Int64>()

    private var pendingGarbageUntilReliable: [Int] = []
    private var pendingSendLeftGame = false

    private final class HttpPeer {
        let token: String
        private let cond = NSCondition()
        private var lines: [String] = []

        init(token: String) {
            self.token = token
        }

        func take(timeout: TimeInterval) -> String? {
            cond.lock()
            defer { cond.unlock() }
            let deadline = Date().addingTimeInterval(timeout)
            while lines.isEmpty {
                if !cond.wait(until: deadline) { return nil }
            }
            return lines.removeFirst()
        }

        func offer(_ s: String) {
            cond.lock()
            lines.append(s)
            cond.signal()
            cond.unlock()
        }
    }

    func beginHosting(bonjour: NWListener.Service?) -> Bool {
        isHostSession = true
        let srv = LanHttpServer(port: LookoutH2hHttp.port, bonjourService: bonjour) { [weak self] req -> (Int, [String: String], Data) in
            guard let self else { return (404, [:], Data()) }
            return self.handle(req: req)
        }
        http = srv
        srv.start()
        Task.detached { [weak self] in await self?.hostHeartbeatLoop() }
        return true
    }

    func connectClient(displayName: String, baseUrl: String) {
        isHostSession = false
        clientTask?.cancel()
        clientTask = Task { [weak self] in
            await self?.clientRun(displayName: displayName, baseUrl: baseUrl)
        }
    }

    private func hostHeartbeatLoop() async {
        while running && isHostSession && http != nil {
            try? await Task.sleep(nanoseconds: 12_000_000_000)
            guard running else { break }
            sync.lock()
            let p = gamePeer
            sync.unlock()
            p?.offer("{\"type\":\"ping\"}")
        }
    }

    private func handle(req: LanHttpRequest) -> (Int, [String: String], Data) {
        switch (req.method, req.path) {
        case ("GET", "/lookoutbelow/v1/session_info"):
            let data = try! JSONSerialization.data(withJSONObject: ["hostDisplayName": advertisedHostDisplayName])
            return (200, ["Content-Type": "application/json; charset=utf-8"], data)
        case ("POST", "/lookoutbelow/v1/hello"):
            return serveHello(body: req.body)
        case ("POST", "/lookoutbelow/v1/send"):
            return serveSend(query: req.query, body: req.body)
        case ("GET", "/lookoutbelow/v1/poll"):
            return servePoll(query: req.query)
        default:
            return (404, ["Content-Type": "text/plain"], Data("not found".utf8))
        }
    }

    private func serveHello(body: Data) -> (Int, [String: String], Data) {
        guard let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
              (obj["type"] as? String) == "clientHello"
        else {
            return (400, ["Content-Type": "text/plain"], Data("expected clientHello".utf8))
        }
        let seed = Int64(Date().timeIntervalSince1970 * 1000) ^ Int64.random(in: .min ... .max)
        let token: String
        sync.lock()
        if gamePeer != nil {
            sync.unlock()
            return (400, ["Content-Type": "text/plain"], Data("room full".utf8))
        }
        let t = UUID().uuidString
        gamePeer = HttpPeer(token: t)
        token = t
        sync.unlock()
        DispatchQueue.main.async { self.onMatchSeed?(seed) }
        let matchLine = "{\"type\":\"match\",\"seed\":\(seed),\"proto\":2}"
        let bytes = Data(matchLine.utf8)
        let headers: [String: String] = [
            "Content-Type": "text/plain; charset=utf-8",
            LookoutH2hHttp.tokenHeader: token,
        ]
        return (200, headers, bytes)
    }

    private func serveSend(query: [String: String], body: Data) -> (Int, [String: String], Data) {
        guard let token = query["token"] else { return (400, [:], Data()) }
        let line = String(data: body, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if line.isEmpty { return (204, [:], Data()) }
        sync.lock()
        let ok = gamePeer?.token == token
        sync.unlock()
        guard ok else { return (404, [:], Data()) }
        processInboundLine(line)
        return (204, [:], Data())
    }

    private func servePoll(query: [String: String]) -> (Int, [String: String], Data) {
        guard let token = query["token"] else { return (400, [:], Data()) }
        sync.lock()
        let p = gamePeer
        sync.unlock()
        guard let p, p.token == token else { return (404, [:], Data()) }
        if let line = p.take(timeout: 55) {
            return (200, ["Content-Type": "text/plain; charset=utf-8"], Data(line.utf8))
        }
        return (204, [:], Data())
    }

    /// - Parameter waitUntilSent: When true (client only), blocks until the POST finishes or times out so teardown can run after `sendLeftGame` without racing `close()`.
    private func sendLineToPeer(_ line: String, waitUntilSent: Bool = false) {
        if isHostSession {
            sync.lock()
            let p = gamePeer
            sync.unlock()
            p?.offer(line)
        } else {
            guard let base = clientBaseUrl, let tok = clientToken else { return }
            var comp = URLComponents(string: "\(base)/lookoutbelow/v1/send")
            comp?.queryItems = [URLQueryItem(name: "token", value: tok)]
            guard let url = comp?.url else { return }
            var req = URLRequest(url: url)
            req.httpMethod = "POST"
            req.setValue("text/plain; charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.httpBody = Data(line.utf8)
            if waitUntilSent {
                let sem = DispatchSemaphore(value: 0)
                let task = blockingSendSession.dataTask(with: req) { [weak self] _, resp, err in
                    defer { sem.signal() }
                    guard let self, self.running else { return }
                    if let http = resp as? HTTPURLResponse, http.statusCode == 204 { return }
                    let msg = err?.localizedDescription ?? "send http"
                    DispatchQueue.main.async { self.onError?(msg) }
                }
                task.resume()
                _ = sem.wait(timeout: .now() + 5)
            } else {
                Task {
                    do {
                        let (_, resp) = try await URLSession.shared.data(for: req)
                        guard let http = resp as? HTTPURLResponse, http.statusCode == 204 else {
                            if running { DispatchQueue.main.async { self.onError?("send http") } }
                            return
                        }
                    } catch {
                        if running { DispatchQueue.main.async { self.onError?(error.localizedDescription) } }
                    }
                }
            }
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
            let proto = (obj["proto"] as? Int) ?? 2
            if isHostSession && proto >= 2 { hostPeerAcceptsReliable = true }
            flushPendingGarbage()
        case "match":
            let seed = (obj["seed"] as? Int64) ?? (obj["seed"] as? NSNumber).map { $0.int64Value } ?? 0
            let proto = (obj["proto"] as? Int) ?? (obj["proto"] as? NSNumber).map { $0.intValue } ?? 1
            if isHostSession {
                break
            }
            if proto >= 2 {
                joinerReliableOutbound = true
                sendLanCap()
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
            handleLeftGame(msgId: parseMsgId(obj))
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

    private func handleLeftGame(msgId: Int64?) {
        if let msgId {
            if !rememberDedupe(msgId) {
                sendAck(msgId)
                return
            }
        }
        onPeerLeftGame?(msgId)
    }

    private func canSendReliable() -> Bool {
        isHostSession ? hostPeerAcceptsReliable : joinerReliableOutbound
    }

    private func sendLanCap() {
        sendLineToPeer("{\"type\":\"lanCap\",\"proto\":2}")
    }

    private func queueReliableSend(msgId: Int64, line: String, waitUntilSent: Bool = false) {
        pendingReliable[msgId] = (line: line, retry: 0)
        sendLineToPeer(line, waitUntilSent: waitUntilSent)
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
        queueReliableSend(msgId: id, line: "{\"type\":\"leftGame\",\"msgId\":\(id)}", waitUntilSent: true)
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
        let run: () -> Void = { [weak self] in
            guard let self else { return }
            if !self.canSendReliable() {
                self.pendingSendLeftGame = true
                return
            }
            self.flushPendingGarbage()
            self.sendLeftGameReliable()
        }
        if Thread.isMainThread {
            run()
        } else {
            DispatchQueue.main.sync(execute: run)
        }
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

    private func clientRun(displayName: String, baseUrl: String) async {
        let base = baseUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        do {
            let hello: [String: Any] = [
                "type": "clientHello",
                "displayName": displayName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Player" : displayName,
                "proto": 2,
            ]
            let helloData = try JSONSerialization.data(withJSONObject: hello)
            guard let helloUrl = URL(string: "\(base)/lookoutbelow/v1/hello") else { throw URLError(.badURL) }
            var hreq = URLRequest(url: helloUrl)
            hreq.httpMethod = "POST"
            hreq.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            hreq.httpBody = helloData
            let (welcome, hresp) = try await URLSession.shared.data(for: hreq)
            guard let http = hresp as? HTTPURLResponse, http.statusCode == 200 else {
                DispatchQueue.main.async { self.onError?("hello http") }
                return
            }
            let tok = http.value(forHTTPHeaderField: LookoutH2hHttp.tokenHeader)
                ?? http.value(forHTTPHeaderField: "x-look-out-below-token")
            guard let assigned = tok else {
                DispatchQueue.main.async { self.onError?("missing token") }
                return
            }
            clientBaseUrl = base
            clientToken = assigned
            if let s = String(data: welcome, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty {
                processInboundLine(s)
            }
            try await pollLoop(base: base, tok: assigned)
        } catch {
            if !Task.isCancelled {
                DispatchQueue.main.async { self.onError?(error.localizedDescription) }
            }
        }
        if running {
            DispatchQueue.main.async { self.onDisconnected?() }
        }
    }

    private func pollLoop(base: String, tok: String) async throws {
        while running && clientToken == tok {
            var comp = URLComponents(string: "\(base)/lookoutbelow/v1/poll")
            comp?.queryItems = [URLQueryItem(name: "token", value: tok)]
            guard let url = comp?.url else { break }
            var preq = URLRequest(url: url)
            preq.httpMethod = "GET"
            let (data, presp) = try await URLSession.shared.data(for: preq)
            guard let phttp = presp as? HTTPURLResponse else { break }
            if phttp.statusCode == 204 { continue }
            if phttp.statusCode != 200 { break }
            if let s = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty {
                processInboundLine(s)
            }
        }
    }

    func close() {
        running = false
        clientTask?.cancel()
        clientTask = nil
        clientToken = nil
        clientBaseUrl = nil
        http?.stop()
        http = nil
        sync.lock()
        gamePeer = nil
        sync.unlock()
        pendingReliable.removeAll()
        onReliableNackFromPeer = nil
        onReliableSendExhausted = nil
        dedupeLock.lock()
        dedupeOrder.removeAll()
        dedupeSet.removeAll()
        dedupeLock.unlock()
        pendingGarbageUntilReliable.removeAll()
        pendingSendLeftGame = false
    }
}
