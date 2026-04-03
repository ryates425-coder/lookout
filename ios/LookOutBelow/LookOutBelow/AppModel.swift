import Combine
import Foundation

enum VersusUiResult {
    case none, youWinPeerOut, youLose, youWinDisconnect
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
}

final class AppModel: ObservableObject {
    @Published var lanSession: LanMatchSession?
}
