package com.lookoutbelow.tetris.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lookoutbelow.tetris.TetrisApplication
import com.lookoutbelow.tetris.audio.TetrisAudio
import com.lookoutbelow.tetris.data.HighScoreStore
import com.lookoutbelow.tetris.game.GameEngine
import com.lookoutbelow.tetris.game.GameViewState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class GameViewModel(
    application: Application,
    val isSinglePlayer: Boolean,
    matchSeed: Long,
) : AndroidViewModel(application) {
    private val audio = TetrisAudio(application)
    private val highScoreStore = HighScoreStore(application)

    private val engine = GameEngine(matchSeed, audio::play)

    private val _state = MutableStateFlow(engine.snapshot())
    val state: StateFlow<GameViewState> = _state.asStateFlow()

    /** Local player topped out first (LAN only). Remote wins come from [VersusSignals]. */
    private val _localVersusResult = MutableStateFlow(VersusUiResult.NONE)
    val localVersusResult: StateFlow<VersusUiResult> = _localVersusResult.asStateFlow()

    private var localSentEliminated = false
    private var savedHighToStore = false

    private var tickJob: Job? = null

    init {
        VersusSignals.reset()
        _state.value = engine.snapshot()
        audio.startBgm()
        startTickLoop()
    }

    private fun notifyOpponentEliminated() {
        val s = _state.value
        if (!localSentEliminated) {
            localSentEliminated = true
            (getApplication() as TetrisApplication).lanSession?.sendEliminated(s.score, s.lines)
            if (_localVersusResult.value == VersusUiResult.NONE &&
                VersusSignals.result.value == VersusUiResult.NONE
            ) {
                _localVersusResult.value = VersusUiResult.YOU_LOSE
            }
        }
    }

    private fun maybePersistHighScore(snap: GameViewState) {
        if (!isSinglePlayer || !snap.isGameOver || savedHighToStore) return
        savedHighToStore = true
        viewModelScope.launch { highScoreStore.updateIfHigher(snap.score) }
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        tickJob =
            viewModelScope.launch {
                var last = android.os.SystemClock.uptimeMillis()
                while (isActive) {
                    delay(16)
                    val now = android.os.SystemClock.uptimeMillis()
                    val d = (now - last).coerceIn(1, 60)
                    last = now
                    engine.tick(d)
                    val snap = engine.snapshot()
                    _state.value = snap
                    maybePersistHighScore(snap)
                    if (snap.isGameOver && !isSinglePlayer) {
                        notifyOpponentEliminated()
                    }
                }
            }
    }

    fun moveLeft() {
        engine.moveLeft()
        _state.value = engine.snapshot()
    }

    fun moveRight() {
        engine.moveRight()
        _state.value = engine.snapshot()
    }

    fun softDrop() {
        engine.softDrop()
        _state.value = engine.snapshot()
    }

    fun rotate() {
        engine.rotateCw()
        _state.value = engine.snapshot()
    }

    fun hardDrop() {
        engine.hardDrop()
        _state.value = engine.snapshot()
        maybePersistHighScore(_state.value)
        if (_state.value.isGameOver && !isSinglePlayer) {
            notifyOpponentEliminated()
        }
    }

    fun togglePause() {
        engine.togglePause()
        _state.value = engine.snapshot()
    }

    override fun onCleared() {
        super.onCleared()
        tickJob?.cancel()
        audio.stopBgm()
        audio.release()
        val app = getApplication() as TetrisApplication
        app.lanSession?.close()
        app.lanSession = null
    }
}
