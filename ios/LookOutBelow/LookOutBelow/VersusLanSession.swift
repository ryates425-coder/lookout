import Foundation

/// Active LAN versus link ([LanMatchSession] TCP or [HttpLanMatchSession] HTTP, Locx-style).
protocol VersusLanSession: AnyObject {
    var onReliableNackFromPeer: ((_ msgId: Int64, _ reason: String) -> Void)? { get set }
    var onReliableSendExhausted: ((_ msgId: Int64) -> Void)? { get set }
    func sendAck(_ msgId: Int64)
    func sendNack(_ msgId: Int64, reason: String)
    func sendEliminated(score: Int, lines: Int)
    func sendGarbageRows(rows: Int)
    func sendVersusPause()
    func sendVersusResume()
    func sendLeftGame()
    func close()
}
