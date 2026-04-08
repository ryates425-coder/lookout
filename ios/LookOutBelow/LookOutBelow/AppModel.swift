import Combine
import Foundation

enum VersusUiResult {
    case none, youWinPeerOut, youLose, youWinDisconnect, youWinPeerLeft
}

final class VersusBus: ObservableObject {
    static let shared = VersusBus()

    @Published private(set) var result: VersusUiResult = .none

    func reset() {
        result = .none
    }

    func peerEliminated() {
        if result == .none { result = .youWinPeerOut }
    }

    func peerConnectionLost() {
        if result == .none { result = .youWinDisconnect }
    }

    func peerLeftGame() {
        if result == .none { result = .youWinPeerLeft }
    }
}

private enum VersusPeerInboxItem {
    case pause(ackMsgId: Int64?)
    case resume(ackMsgId: Int64?)
    case peerLeft(ackMsgId: Int64?)
    case garbage(rows: Int, ackMsgId: Int64?)
}

/// Queues inbound LAN versus messages until the game VM installs handlers (avoids losing pause before navigation finishes).
final class AppModel: ObservableObject {
    @Published var lanSession: VersusLanSession?

    var onVersusPeerPauseHandler: ((_ ackMsgId: Int64?) -> Void)?
    var onVersusPeerResumeHandler: ((_ ackMsgId: Int64?) -> Void)?
    var onVersusPeerLeftHandler: ((_ ackMsgId: Int64?) -> Void)?
    var onVersusPeerGarbageHandler: ((_ rows: Int, _ ackMsgId: Int64?) -> Void)?

    private let inboxLock = NSLock()
    private var inbox: [VersusPeerInboxItem] = []
    private var flushScheduled = false

    /// Pause/resume are inserted at the front so they run before pending garbage.
    func enqueueVersusPeerPause(ackMsgId: Int64?) {
        inboxLock.lock()
        inbox.insert(.pause(ackMsgId: ackMsgId), at: 0)
        inboxLock.unlock()
        scheduleVersusFlush()
    }

    func enqueueVersusPeerResume(ackMsgId: Int64?) {
        inboxLock.lock()
        inbox.insert(.resume(ackMsgId: ackMsgId), at: 0)
        inboxLock.unlock()
        scheduleVersusFlush()
    }

    func enqueueVersusPeerLeft(ackMsgId: Int64?) {
        inboxLock.lock()
        inbox.insert(.peerLeft(ackMsgId: ackMsgId), at: 0)
        inboxLock.unlock()
        scheduleVersusFlush()
    }

    func enqueueVersusPeerGarbage(rows: Int, ackMsgId: Int64?) {
        guard rows > 0 else { return }
        inboxLock.lock()
        inbox.append(.garbage(rows: rows, ackMsgId: ackMsgId))
        inboxLock.unlock()
        scheduleVersusFlush()
    }

    private func scheduleVersusFlush() {
        inboxLock.lock()
        if flushScheduled {
            inboxLock.unlock()
            return
        }
        flushScheduled = true
        inboxLock.unlock()
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.inboxLock.lock()
            self.flushScheduled = false
            self.inboxLock.unlock()
            self.drainVersusInboxOnMain()
        }
    }

    /// Call from main after handlers are installed so early-arriving messages apply.
    func flushVersusPeerInbox() {
        if Thread.isMainThread {
            drainVersusInboxOnMain()
        } else {
            DispatchQueue.main.async { [weak self] in
                self?.drainVersusInboxOnMain()
            }
        }
    }

    private func drainVersusInboxOnMain() {
        while true {
            inboxLock.lock()
            guard !inbox.isEmpty else {
                inboxLock.unlock()
                return
            }
            let item = inbox.removeFirst()
            inboxLock.unlock()

            switch item {
            case let .pause(ackId):
                if let h = onVersusPeerPauseHandler {
                    h(ackId)
                } else {
                    inboxLock.lock()
                    inbox.insert(.pause(ackMsgId: ackId), at: 0)
                    inboxLock.unlock()
                    return
                }
            case let .resume(ackId):
                if let h = onVersusPeerResumeHandler {
                    h(ackId)
                } else {
                    inboxLock.lock()
                    inbox.insert(.resume(ackMsgId: ackId), at: 0)
                    inboxLock.unlock()
                    return
                }
            case let .peerLeft(ackId):
                if let h = onVersusPeerLeftHandler {
                    h(ackId)
                } else {
                    inboxLock.lock()
                    inbox.insert(.peerLeft(ackMsgId: ackId), at: 0)
                    inboxLock.unlock()
                    return
                }
            case let .garbage(rows, ackId):
                if let h = onVersusPeerGarbageHandler {
                    h(rows, ackId)
                } else {
                    inboxLock.lock()
                    inbox.insert(.garbage(rows: rows, ackMsgId: ackId), at: 0)
                    inboxLock.unlock()
                    return
                }
            }
        }
    }

    func clearVersusPeerInbox() {
        inboxLock.lock()
        inbox.removeAll()
        inboxLock.unlock()
    }
}
