package com.lookoutbelow.tetris.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lookoutbelow.tetris.TetrisApplication
import com.lookoutbelow.tetris.VersusNackReason
import com.lookoutbelow.tetris.audio.TetrisAudio
import com.lookoutbelow.tetris.data.GameSettingsStore
import com.lookoutbelow.tetris.data.SpecialItemCooldownDeadlines
import com.lookoutbelow.tetris.data.SpecialItemCooldownsStore
import com.lookoutbelow.tetris.data.HighScoreStore
import com.lookoutbelow.tetris.data.SinglePlayerProgressStore
import com.lookoutbelow.tetris.game.GameEngine
import com.lookoutbelow.tetris.game.GameViewState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class GameViewModel(
    application: Application,
    val isSinglePlayer: Boolean,
    matchSeed: Long,
    singlePlayerStartLevel: Int = 1,
) : AndroidViewModel(application) {
    private val audio = TetrisAudio(application)
    private val highScoreStore = HighScoreStore(application)
    private val settingsStore = GameSettingsStore(application)
    private val singleProgressStore = SinglePlayerProgressStore(application)
    private val specialItemCooldownsStore = SpecialItemCooldownsStore(application)

    val showGhostPiece: StateFlow<Boolean> =
        settingsStore.showGhostPiece.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            false,
        )

    private val engine =
        GameEngine(
            seed = matchSeed,
            specialItemsMode = isSinglePlayer,
            onSound = audio::play,
        )

    private val _state = MutableStateFlow(engine.snapshot())
    val state: StateFlow<GameViewState> = _state.asStateFlow()

    /** Local player topped out first (LAN only). Remote wins come from [VersusSignals]. */
    private val _localVersusResult = MutableStateFlow(VersusUiResult.NONE)
    val localVersusResult: StateFlow<VersusUiResult> = _localVersusResult.asStateFlow()

    private val _versusCountdown = MutableStateFlow<Int?>(null)
    val versusCountdown: StateFlow<Int?> = _versusCountdown.asStateFlow()

    /**
     * Versus only: when paused, true if this device sent the pause (only that player may resume).
     */
    private val _versusPauseInitiatedByLocal = MutableStateFlow(false)
    val versusPauseInitiatedByLocal: StateFlow<Boolean> =
        _versusPauseInitiatedByLocal.asStateFlow()

    private var localSentEliminated = false
    private var savedHighToStore = false
    private var savedContinueLevelToStore = false

    private var tickJob: Job? = null
    private var versusResumeJob: Job? = null
    private var lastPersistedSpecialCooldowns: SpecialItemCooldownDeadlines? = null

    init {
        VersusSignals.reset()
        if (isSinglePlayer && singlePlayerStartLevel > 1) {
            engine.restart(matchSeed, singlePlayerStartLevel)
        }
        _state.value = engine.snapshot()
        viewModelScope.launch {
            settingsStore.soundEnabled.collect { enabled ->
                audio.soundEnabled = enabled
                if (enabled) {
                    audio.startBgm()
                } else {
                    audio.stopBgm()
                }
            }
        }
        viewModelScope.launch {
            settingsStore.explodingPiecePercent.collect { p -> engine.explodingPiecePercent = p }
        }
        viewModelScope.launch {
            settingsStore.zeroSpecialItemRegen.collect { z -> engine.zeroSpecialItemRegen = z }
        }
        viewModelScope.launch {
            settingsStore.gravityRampUsesGoalProgress.collect { g -> engine.gravityRampUsesGoalProgress = g }
        }
        viewModelScope.launch {
            settingsStore.gravityRampAggression.collect { a -> engine.gravityRampAggression = a }
        }
        viewModelScope.launch {
            if (!isSinglePlayer) return@launch
            specialItemCooldownsStore.deadlines.collect { d -> engine.applySpecialItemCooldownDeadlines(d) }
        }
        if (!isSinglePlayer) {
            val app = getApplication() as TetrisApplication
            engine.versusMode = true
            engine.onVersusAttackLines = { cleared ->
                app.lanSession?.sendGarbageRows(cleared)
            }
            engine.onVersusGarbageCommitted = { ack ->
                if (ack != null) app.lanSession?.sendAck(ack)
            }
            app.versusPeerGarbageRowsHandler = { rows, ackId ->
                val sess = app.lanSession
                if (_state.value.isGameOver) {
                    if (ackId != null) sess?.sendNack(ackId, VersusNackReason.GAME_OVER)
                } else {
                    engine.applyVersusGarbageRows(rows, ackId)
                    val snap = engine.snapshot()
                    _state.value = snap
                    if (snap.isGameOver) notifyOpponentEliminated()
                }
            }
            app.versusPeerPauseHandler = { ackId ->
                val sess = app.lanSession
                when {
                    _state.value.isGameOver -> {
                        if (ackId != null) sess?.sendNack(ackId, VersusNackReason.GAME_OVER)
                    }
                    _state.value.celebrationActive -> {
                        if (ackId != null) sess?.sendNack(ackId, VersusNackReason.CELEBRATION_ACTIVE)
                    }
                    else -> {
                        engine.setPausedExternal(true)
                        _versusPauseInitiatedByLocal.value = false
                        _state.value = engine.snapshot()
                        if (ackId != null) {
                            if (_state.value.isPaused) {
                                sess?.sendAck(ackId)
                            } else {
                                sess?.sendNack(ackId, VersusNackReason.INVALID_STATE)
                            }
                        }
                    }
                }
            }
            app.versusPeerResumeHandler = { ackId ->
                val sess = app.lanSession
                when {
                    _state.value.isGameOver -> {
                        if (ackId != null) sess?.sendNack(ackId, VersusNackReason.GAME_OVER)
                    }
                    _state.value.celebrationActive -> {
                        if (ackId != null) sess?.sendNack(ackId, VersusNackReason.CELEBRATION_ACTIVE)
                    }
                    else -> beginVersusResumeCountdown(sendToPeer = false, peerAckMsgId = ackId)
                }
            }
            app.versusPeerLeftHandler = { ackId ->
                val sess = app.lanSession
                if (_state.value.isGameOver) {
                    if (ackId != null) sess?.sendAck(ackId)
                } else {
                    VersusSignals.peerLeftGame()
                    engine.forceVersusEndByRemote()
                    _state.value = engine.snapshot()
                    if (ackId != null) sess?.sendAck(ackId)
                }
            }
            app.flushVersusPeerInbox()
        }
        startTickLoop()
    }

    private fun beginVersusResumeCountdown(sendToPeer: Boolean, peerAckMsgId: Long? = null) {
        if (isSinglePlayer) return
        // Initiator must actually be paused; peer resume always runs countdown (recovers missed pause).
        if (sendToPeer && !_state.value.isPaused) return
        val app = getApplication() as TetrisApplication
        if (!sendToPeer && peerAckMsgId != null && versusResumeJob?.isActive == true) {
            app.lanSession?.sendNack(peerAckMsgId, VersusNackReason.INVALID_STATE)
            return
        }
        if (versusResumeJob?.isActive == true) return
        versusResumeJob?.cancel()
        versusResumeJob =
            viewModelScope.launch {
                if (sendToPeer) {
                    app.lanSession?.sendVersusResume()
                }
                for (n in listOf(3, 2, 1)) {
                    _versusCountdown.value = n
                    delay(1_000)
                }
                _versusCountdown.value = null
                engine.setPausedExternal(false)
                _versusPauseInitiatedByLocal.value = false
                val snap = engine.snapshot()
                _state.value = snap
                if (snap.isGameOver) notifyOpponentEliminated()
                if (peerAckMsgId != null) {
                    if (!snap.isPaused) {
                        app.lanSession?.sendAck(peerAckMsgId)
                    } else {
                        app.lanSession?.sendNack(peerAckMsgId, VersusNackReason.INVALID_STATE)
                    }
                }
            }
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

    private fun maybePersistContinueLevel(snap: GameViewState) {
        if (!isSinglePlayer || !snap.isGameOver || savedContinueLevelToStore) return
        savedContinueLevelToStore = true
        viewModelScope.launch { singleProgressStore.updateContinueLevelIfHigher(snap.level) }
    }

    /** Call before leaving the game (back / Exit). Does nothing if multiplayer or already game over. */
    fun persistSinglePlayerLevelOnExit() {
        if (!isSinglePlayer || _state.value.isGameOver) return
        val level = _state.value.level
        runBlocking { singleProgressStore.updateContinueLevelIfHigher(level) }
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        tickJob =
            viewModelScope.launch {
                var last = android.os.SystemClock.uptimeMillis()
                while (isActive) {
                    delay(16)
                    if (!isSinglePlayer) {
                        val remote = VersusSignals.result.value
                        val localLose = _localVersusResult.value == VersusUiResult.YOU_LOSE
                        if ((remote != VersusUiResult.NONE || localLose) && !_state.value.isGameOver) {
                            engine.forceVersusEndByRemote()
                        }
                    }
                    val now = android.os.SystemClock.uptimeMillis()
                    val d = (now - last).coerceIn(1, 60)
                    last = now
                    engine.tick(d)
                    val snap = engine.snapshot()
                    _state.value = snap
                    if (isSinglePlayer) {
                        val cd = engine.exportSpecialItemCooldownDeadlines()
                        when {
                            lastPersistedSpecialCooldowns == null -> lastPersistedSpecialCooldowns = cd
                            cd != lastPersistedSpecialCooldowns -> {
                                lastPersistedSpecialCooldowns = cd
                                specialItemCooldownsStore.setAll(cd)
                            }
                        }
                    }
                    maybePersistHighScore(snap)
                    maybePersistContinueLevel(snap)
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
        maybePersistContinueLevel(_state.value)
        if (_state.value.isGameOver && !isSinglePlayer) {
            notifyOpponentEliminated()
        }
    }

    fun togglePause() {
        if (_state.value.celebrationActive) return
        if (!isSinglePlayer) {
            togglePauseVersus()
            return
        }
        engine.togglePause()
        _state.value = engine.snapshot()
    }

    private fun togglePauseVersus() {
        if (_state.value.isGameOver) return
        if (!_state.value.isPaused) {
            engine.setPausedExternal(true)
            _versusPauseInitiatedByLocal.value = true
            (getApplication() as TetrisApplication).lanSession?.sendVersusPause()
            _state.value = engine.snapshot()
            return
        }
        if (!_versusPauseInitiatedByLocal.value) return
        beginVersusResumeCountdown(sendToPeer = true)
    }

    /** [stackIndexFromBottom] is 0 for the bottom slot in the item stack. */
    fun useSpecialItem(stackIndexFromBottom: Int) {
        if (engine.tryUseSpecialItem(stackIndexFromBottom)) {
            _state.value = engine.snapshot()
        }
    }

    fun applyFloodFillBoardCell(row: Int, col: Int) {
        if (engine.applyFloodFillAtCell(row, col)) {
            val snap = engine.snapshot()
            _state.value = snap
            maybePersistHighScore(snap)
            maybePersistContinueLevel(snap)
            if (snap.isGameOver && !isSinglePlayer) {
                notifyOpponentEliminated()
            }
        }
    }

    fun applyRowRemovePickBoardCell(row: Int, col: Int) {
        if (engine.applyRowRemovePickAtCell(row, col)) {
            val snap = engine.snapshot()
            _state.value = snap
            maybePersistHighScore(snap)
            maybePersistContinueLevel(snap)
            if (snap.isGameOver && !isSinglePlayer) {
                notifyOpponentEliminated()
            }
        }
    }

    override fun onCleared() {
        persistSinglePlayerLevelOnExit()
        if (isSinglePlayer) {
            runBlocking {
                specialItemCooldownsStore.setAll(engine.exportSpecialItemCooldownDeadlines())
            }
        }
        val app = getApplication() as TetrisApplication
        if (!isSinglePlayer) {
            try {
                app.lanSession?.sendLeftGame()
            } catch (_: Exception) {
            }
            VersusSignals.reset()
            engine.onVersusGarbageCommitted = null
            app.versusPeerGarbageRowsHandler = null
            app.versusPeerPauseHandler = null
            app.versusPeerResumeHandler = null
            app.versusPeerLeftHandler = null
            app.clearVersusPeerInbox()
        }
        super.onCleared()
        versusResumeJob?.cancel()
        tickJob?.cancel()
        audio.stopBgm()
        audio.release()
        app.lanSession?.close()
        app.lanSession = null
    }
}
