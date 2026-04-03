import Foundation
import Network

/// TCP match sync on port 17339 (same JSON line protocol as Android).
final class LanMatchSession {
    private let queue = DispatchQueue(label: "com.lookoutbelow.tetris.lan")
    private var listener: NWListener?
    private var conn: NWConnection?
    private var recvBuffer = Data()
    private var running = true
    private var pendingHostSeed: Int64?

    var onMatchSeed: ((Int64) -> Void)?
    var onPeerEliminated: (() -> Void)?
    var onDisconnected: (() -> Void)?
    var onError: ((String) -> Void)?

    func host() {
        let p = NWParameters.tcp
        let lis = NWListener(using: p, on: NWEndpoint.Port(rawValue: 17339)!)
        listener = lis
        lis.stateUpdateHandler = { [weak self] state in
            if case let .failed(err) = state {
                self?.onError?(err.debugDescription)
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
                    self.sendLine("{\"type\":\"match\",\"seed\":\(seed)}")
                    DispatchQueue.main.async {
                        self.onMatchSeed?(seed)
                    }
                }
                self.receiveLoop()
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

    private func handleLine(_ line: String) {
        if line.contains("\"type\":\"match\""), let seed = parseSeed(line) {
            DispatchQueue.main.async {
                self.onMatchSeed?(seed)
            }
        } else if line.contains("\"type\":\"eliminated\"") {
            DispatchQueue.main.async {
                self.onPeerEliminated?()
            }
        }
    }

    private func parseSeed(_ line: String) -> Int64? {
        guard let r = line.range(of: "\"seed\":") else { return nil }
        let tail = line[r.upperBound...].trimmingCharacters(in: .whitespaces)
        let num = tail.prefix { $0.isNumber || $0 == "-" }
        return Int64(num)
    }

    func sendEliminated(score: Int, lines: Int) {
        sendLine("{\"type\":\"eliminated\",\"score\":\(score),\"lines\":\(lines)}")
    }

    private func sendLine(_ s: String) {
        var data = Data(s.utf8)
        data.append(10)
        conn?.send(content: data, isComplete: false, completion: .contentProcessed { _ in })
    }

    private func finishDisconnect() {
        guard running else { return }
        running = false
        DispatchQueue.main.async {
            self.onDisconnected?()
        }
    }

    func close() {
        running = false
        listener?.cancel()
        listener = nil
        conn?.cancel()
        conn = nil
        recvBuffer.removeAll()
    }
}
