import Foundation
import Network

private enum H2hNsd {
    static let httpPort: UInt16 = 28_765
    /// Bonjour type without trailing dot (Network.framework).
    static let bonjourType = "_lookoutbelow-h2h._tcp"

    static func localServiceName(instanceId: String, displayName: String) -> String {
        let hex4 = String(instanceId.replacingOccurrences(of: "-", with: "").suffix(4)).lowercased()
        let clean = displayName.trimmingCharacters(in: .whitespacesAndNewlines)
        let filtered = clean.filter { $0.isLetter || $0.isNumber }
        let n = filtered.isEmpty ? "Player" : String(filtered.prefix(20))
        let base = "h2h-\(hex4)-\(n)"
        return String(base.prefix(63))
    }

    static func parseDisplayLabel(serviceName: String) -> String {
        guard let r = try? NSRegularExpression(pattern: #"^h2h-[a-f0-9]{4}-(.+)$"#, options: .caseInsensitive),
              let m = r.firstMatch(in: serviceName, range: NSRange(location: 0, length: (serviceName as NSString).length)),
              let range = Range(m.range(at: 1), in: serviceName)
        else { return serviceName }
        let s = String(serviceName[range])
        return s.isEmpty ? serviceName : s
    }
}

final class HeadToHeadLobbyModel: ObservableObject {
    struct H2HPeer: Identifiable {
        let id: String
        let displayLabel: String
        let endpoint: NWEndpoint
    }

    @Published var peers: [H2HPeer] = []
    @Published var status: String = ""
    @Published var error: String?
    @Published var outgoingBusy = false

    @Published var nakamaRoomCode: String?

    @Published var onlineHostBusy = false

    var onMatchSeed: ((Int64) -> Void)?

    private weak var appModel: AppModel?
    private var userSettings: UserSettings?

    private let queue = DispatchQueue(label: "com.lookoutbelow.h2h")
    private var browser: NWBrowser?
    private var localPublishedName: String = ""
    private var hostingSession: HttpLanMatchSession?

    private var nakamaSession: NakamaVersusSession?

    func start(appModel: AppModel, userSettings: UserSettings) {
        stop()
        self.appModel = appModel
        self.userSettings = userSettings
        localPublishedName = H2hNsd.localServiceName(instanceId: userSettings.headToHeadInstanceId, displayName: userSettings.headToHeadScreenName)
        status = "Hosting and looking for players on this Wi‑Fi…"
        error = nil
        VersusBus.shared.reset()
        appModel.lanSession?.close()
        appModel.lanSession = nil

        let bonjour = NWListener.Service(name: localPublishedName, type: H2hNsd.bonjourType)
        let session = HttpLanMatchSession()
        let am = appModel
        session.advertisedHostDisplayName = userSettings.headToHeadScreenName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? "Player"
            : userSettings.headToHeadScreenName.trimmingCharacters(in: .whitespacesAndNewlines)
        session.onInboundVersusPause = { am.enqueueVersusPeerPause(ackMsgId: $0) }
        session.onInboundVersusResume = { am.enqueueVersusPeerResume(ackMsgId: $0) }
        session.onInboundVersusGarbage = { am.enqueueVersusPeerGarbage(rows: $0, ackMsgId: $1) }
        session.onMatchSeed = { [weak self] seed in
            DispatchQueue.main.async {
                guard let self, let hs = self.hostingSession else { return }
                self.stopBrowseOnly()
                am.lanSession = hs
                self.onMatchSeed?(seed)
            }
        }
        session.onPeerEliminated = { VersusBus.shared.peerEliminated() }
        session.onPeerLeftGame = { msgId in am.enqueueVersusPeerLeft(ackMsgId: msgId) }
        session.onDisconnected = { VersusBus.shared.peerConnectionLost() }
        session.onError = { [weak self] msg in
            DispatchQueue.main.async { self?.error = msg }
        }
        hostingSession = session
        guard session.beginHosting(bonjour: bonjour) else {
            hostingSession = nil
            error = "Could not start LAN match host."
            return
        }
        am.lanSession = session
        startBrowserOnly()
    }

    func stop() {
        stopBrowseOnly()
        nakamaSession?.close()
        nakamaSession = nil
        nakamaRoomCode = nil
        onlineHostBusy = false
        hostingSession?.close()
        if appModel?.lanSession === hostingSession {
            appModel?.lanSession = nil
        }
        hostingSession = nil
        peers = []
    }

    /// Online-only lobby: no LAN mDNS / HTTP host until the user taps Host online.
    func prepareOnlineLobby(appModel: AppModel, userSettings: UserSettings) {
        self.appModel = appModel
        self.userSettings = userSettings
        appModel.lanSession?.close()
        appModel.lanSession = nil
        VersusBus.shared.reset()
        stop()
        localPublishedName = H2hNsd.localServiceName(instanceId: userSettings.headToHeadInstanceId, displayName: userSettings.headToHeadScreenName)
        status = ""
        error = nil
    }

    private func wireNakamaSession(_ session: NakamaVersusSession) {
        guard let appModel else { return }
        session.onInboundVersusPause = { appModel.enqueueVersusPeerPause(ackMsgId: $0) }
        session.onInboundVersusResume = { appModel.enqueueVersusPeerResume(ackMsgId: $0) }
        session.onInboundVersusGarbage = { appModel.enqueueVersusPeerGarbage(rows: $0, ackMsgId: $1) }
        session.onMatchSeed = { [weak self] seed in
            DispatchQueue.main.async {
                guard let self else { return }
                appModel.lanSession = session
                self.outgoingBusy = false
                self.onlineHostBusy = false
                self.onMatchSeed?(seed)
            }
        }
        session.onPeerEliminated = { VersusBus.shared.peerEliminated() }
        session.onPeerLeftGame = { msgId in appModel.enqueueVersusPeerLeft(ackMsgId: msgId) }
        session.onDisconnected = { VersusBus.shared.peerConnectionLost() }
        session.onError = { [weak self] msg in
            DispatchQueue.main.async {
                session.close()
                if appModel.lanSession === session { appModel.lanSession = nil }
                self?.nakamaSession = nil
                self?.error = msg
                self?.outgoingBusy = false
                self?.onlineHostBusy = false
            }
        }
    }

    func beginOnlineNakamaHost() {
        guard let appModel, let userSettings else { return }
        if onlineHostBusy { return }
        let name = userSettings.headToHeadScreenName.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty {
            error = "Enter a screen name first."
            return
        }
        error = nil
        stop()
        onlineHostBusy = true
        VersusBus.shared.reset()
        let conn = LookoutNakamaConnection.fromBundle()
        let seed = Int64(Date().timeIntervalSince1970 * 1000) ^ Int64.random(in: .min ... .max)
        let session = NakamaVersusSession()
        wireNakamaSession(session)
        nakamaSession = session
        appModel.lanSession = session
        session.startHosting(displayName: name, hostSeed: seed, conn: conn) { [weak self] code in
            DispatchQueue.main.async {
                self?.nakamaRoomCode = code
                self?.onlineHostBusy = false
            }
        }
    }

    func joinOnlineNakama(roomCode: String) {
        guard let appModel, let userSettings else { return }
        if outgoingBusy { return }
        let name = userSettings.headToHeadScreenName.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty {
            error = "Enter a screen name first."
            return
        }
        let trimmed = roomCode.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            error = "Enter a room code."
            return
        }
        error = nil
        outgoingBusy = true
        stop()
        VersusBus.shared.reset()
        let conn = LookoutNakamaConnection.fromBundle()
        let session = NakamaVersusSession()
        wireNakamaSession(session)
        nakamaSession = session
        appModel.lanSession = session
        session.connectJoiner(displayName: name, roomInput: trimmed, conn: conn)
    }

    func refreshAdvertising(userSettings: UserSettings) {
        self.userSettings = userSettings
        localPublishedName = H2hNsd.localServiceName(instanceId: userSettings.headToHeadInstanceId, displayName: userSettings.headToHeadScreenName)
    }

    func challenge(peer: H2HPeer) {
        guard let appModel, let userSettings else { return }
        if outgoingBusy { return }
        let name = userSettings.headToHeadScreenName.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty {
            error = "Enter a screen name first."
            return
        }
        outgoingBusy = true
        error = nil
        status = "Connecting…"
        VersusBus.shared.reset()

        stopBrowseOnly()
        let prev = hostingSession
        hostingSession = nil
        prev?.close()
        if appModel.lanSession === prev {
            appModel.lanSession = nil
        }

        resolveHttpBaseUrl(endpoint: peer.endpoint) { [weak self] baseUrl in
            guard let self else { return }
            guard let baseUrl else {
                DispatchQueue.main.async {
                    self.error = "Could not resolve host."
                    self.outgoingBusy = false
                    if let am = self.appModel, let us = self.userSettings {
                        self.start(appModel: am, userSettings: us)
                    }
                }
                return
            }
            let session = HttpLanMatchSession()
            let am = appModel
            session.onInboundVersusPause = { am.enqueueVersusPeerPause(ackMsgId: $0) }
            session.onInboundVersusResume = { am.enqueueVersusPeerResume(ackMsgId: $0) }
            session.onInboundVersusGarbage = { am.enqueueVersusPeerGarbage(rows: $0, ackMsgId: $1) }
            session.onMatchSeed = { seed in
                DispatchQueue.main.async {
                    am.lanSession = session
                    self.outgoingBusy = false
                    self.onMatchSeed?(seed)
                }
            }
            session.onPeerEliminated = { VersusBus.shared.peerEliminated() }
            session.onPeerLeftGame = { msgId in am.enqueueVersusPeerLeft(ackMsgId: msgId) }
            session.onDisconnected = { VersusBus.shared.peerConnectionLost() }
            session.onError = { msg in
                DispatchQueue.main.async {
                    session.close()
                    if am.lanSession === session { am.lanSession = nil }
                    self.error = msg
                    self.outgoingBusy = false
                    self.status = "Hosting and looking for players on this Wi‑Fi…"
                    if let us = self.userSettings, let am = self.appModel {
                        self.start(appModel: am, userSettings: us)
                    }
                }
            }
            am.lanSession = session
            session.connectClient(displayName: name, baseUrl: baseUrl)
        }
    }

    private func startBrowserOnly() {
        let params = NWParameters.tcp
        let bw = NWBrowser(for: .bonjour(type: H2hNsd.bonjourType, domain: nil), using: params)
        bw.browseResultsChangedHandler = { [weak self] _, _ in
            self?.rebuildPeers()
        }
        bw.stateUpdateHandler = { [weak self] state in
            if case let .failed(err) = state {
                DispatchQueue.main.async { self?.error = err.debugDescription }
            }
        }
        bw.start(queue: queue)
        browser = bw
    }

    private func stopBrowseOnly() {
        browser?.cancel()
        browser = nil
    }

    private func rebuildPeers() {
        guard let browser, let userSettings else { return }
        var list: [H2HPeer] = []
        let myHex = String(userSettings.headToHeadInstanceId.replacingOccurrences(of: "-", with: "").suffix(4)).lowercased()
        for result in browser.browseResults {
            if case let .service(bName, _, _, _) = result.endpoint {
                if bName == localPublishedName { continue }
                if bName.lowercased().hasPrefix("h2h-\(myHex)-") { continue }
                let label = H2hNsd.parseDisplayLabel(serviceName: bName)
                list.append(H2HPeer(id: bName, displayLabel: label, endpoint: result.endpoint))
            }
        }
        list.sort { $0.displayLabel.lowercased() < $1.displayLabel.lowercased() }
        DispatchQueue.main.async { self.peers = list }
    }

    /// Establish TCP to Bonjour endpoint long enough to read resolved host:port for `http://…`.
    private func resolveHttpBaseUrl(endpoint: NWEndpoint, completion: @escaping (String?) -> Void) {
        var finished = false
        let finish: (String?) -> Void = { url in
            if finished { return }
            finished = true
            completion(url)
        }
        let conn = NWConnection(to: endpoint, using: .tcp)
        conn.stateUpdateHandler = { state in
            switch state {
            case .ready:
                defer { conn.cancel() }
                guard let path = conn.currentPath,
                      let re = path.remoteEndpoint,
                      case let .hostPort(host, port) = re
                else {
                    finish(nil)
                    return
                }
                let hostStr: String
                switch host {
                case .ipv4(let a):
                    hostStr = "\(a)"
                case .ipv6(let a):
                    hostStr = "[\(a)]"
                case .name(let n, _):
                    hostStr = n
                @unknown default:
                    hostStr = "\(host)"
                }
                finish("http://\(hostStr):\(port.rawValue)")
            case .failed, .cancelled:
                conn.cancel()
                finish(nil)
            default:
                break
            }
        }
        conn.start(queue: queue)
        queue.asyncAfter(deadline: .now() + 8) {
            conn.cancel()
            finish(nil)
        }
    }
}
