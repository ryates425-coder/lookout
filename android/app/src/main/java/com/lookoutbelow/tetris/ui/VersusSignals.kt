package com.lookoutbelow.tetris.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VersusUiResult {
    NONE,
    YOU_WIN_PEER_OUT,
    YOU_LOSE,
    YOU_WIN_DISCONNECT,
    /** Opponent exited deliberately ([VersusLanSession.sendLeftGame]). */
    YOU_WIN_PEER_LEFT,
}

/** Match outcome only — peer garbage / pause / resume use [com.lookoutbelow.tetris.TetrisApplication] handlers. */
object VersusSignals {
    private val _result = MutableStateFlow(VersusUiResult.NONE)
    val result: StateFlow<VersusUiResult> = _result.asStateFlow()

    fun reset() {
        _result.value = VersusUiResult.NONE
    }

    fun peerEliminated() {
        if (_result.value == VersusUiResult.NONE) {
            _result.value = VersusUiResult.YOU_WIN_PEER_OUT
        }
    }

    fun peerConnectionLost() {
        if (_result.value == VersusUiResult.NONE) {
            _result.value = VersusUiResult.YOU_WIN_DISCONNECT
        }
    }

    fun peerLeftGame() {
        if (_result.value == VersusUiResult.NONE) {
            _result.value = VersusUiResult.YOU_WIN_PEER_LEFT
        }
    }
}
