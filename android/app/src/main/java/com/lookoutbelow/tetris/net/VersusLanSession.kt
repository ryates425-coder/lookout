package com.lookoutbelow.tetris.net

/** Active LAN versus transport ([LanMatchSession] TCP or [HttpLanMatchSession] Locx-style HTTP). */
interface VersusLanSession {
    var onReliableNackFromPeer: ((Long, String) -> Unit)?
    var onReliableSendExhausted: ((Long) -> Unit)?

    fun sendAck(msgId: Long)
    fun sendNack(msgId: Long, reason: String)
    fun sendEliminated(score: Int, lines: Int)
    fun sendGarbageRows(rows: Int)
    fun sendVersusPause()
    fun sendVersusResume()
    fun sendLeftGame()
    fun close()
}
