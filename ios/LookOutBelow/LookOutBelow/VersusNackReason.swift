import Foundation

/// Stable strings for `nack` JSON (Android + iOS).
struct VersusNackReason {
    private init() {}

    static let gameOver = "game_over"
    static let invalidState = "invalid_state"
    static let badPayload = "bad_payload"
    static let celebrationActive = "celebration_active"
}
