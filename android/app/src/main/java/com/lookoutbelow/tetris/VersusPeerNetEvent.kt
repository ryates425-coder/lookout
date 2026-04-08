package com.lookoutbelow.tetris

/** Inbound LAN messages for the active versus game (pause / resume before garbage). */
sealed class VersusPeerNetEvent {
    data class Pause(val ackMsgId: Long?) : VersusPeerNetEvent()

    data class Resume(val ackMsgId: Long?) : VersusPeerNetEvent()

    data class GarbageRows(val rows: Int, val ackMsgId: Long?) : VersusPeerNetEvent()

    /** Peer quit the match; process before buffered garbage. [ackMsgId] non-null: ack after applying. */
    data class PeerLeft(val ackMsgId: Long?) : VersusPeerNetEvent()
}
