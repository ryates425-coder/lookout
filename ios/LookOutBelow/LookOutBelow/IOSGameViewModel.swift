import Combine
import Foundation
import QuartzCore

/// Drives the engine on a display link and wires LAN + high score (single player).
final class IOSGameViewModel: ObservableObject {
    @Published private(set) var state: GameViewState
    @Published private(set) var localVersusResult: VersusUiResult = .none

    /// Versus resume countdown (3…1); `nil` when idle.
    @Published private(set) var versusCountdown: Int? = nil
    /// Versus: local player sent the pause (only they may resume).
    @Published private(set) var versusPauseWeInitiated = false

    let isSinglePlayer: Bool

    private let audio = TetrisAudio()
    private let engine: GameEngine
    private var displayLink: CADisplayLink?
    private var linkTarget: DisplayTarget?
    private var lastTick: CFTimeInterval = 0
    private var localSentEliminated = false
    private var savedHigh = false
    private var savedContinueLevel = false

    private static let savedStartLevelKey = "tetris_saved_single_start_level"

    private weak var appModel: AppModel?
    private var cancellables = Set<AnyCancellable>()
    private var versusResumeTask: Task<Void, Never>?
    private var lastPersistedSpecialCooldowns: SpecialItemCooldownDeadlines?

    init(seed: Int64, single: Bool, appModel: AppModel?, userSettings: UserSettings, singleStartLevel: Int = 1) {
        isSinglePlayer = single
        self.appModel = appModel
        let a = audio
        engine = GameEngine(seed: seed, specialItemsMode: single) { ev in a.play(ev) }
        if single {
            engine.applySpecialItemCooldownDeadlines(SpecialItemCooldownPersistence.load())
        }
        engine.explodingPiecePercent = userSettings.explodingPiecePercent
        engine.zeroSpecialItemRegen = userSettings.zeroSpecialItemRegen
        engine.gravityRampUsesGoalProgress = userSettings.gravityRampUsesGoalProgress
        if single, singleStartLevel > 1 {
            engine.restart(seed: seed, startLevel: singleStartLevel)
        }
        state = engine.snapshot()
        VersusBus.shared.reset()
        audio.soundEnabled = userSettings.soundEnabled
        if userSettings.soundEnabled {
            audio.startBgm()
        }
        userSettings.$soundEnabled
            .receive(on: DispatchQueue.main)
            .sink { [weak self] on in
                guard let self else { return }
                self.audio.soundEnabled = on
                if on {
                    self.audio.startBgm()
                } else {
                    self.audio.stopBgm()
                }
            }
            .store(in: &cancellables)
        userSettings.$explodingPiecePercent
            .receive(on: DispatchQueue.main)
            .sink { [weak self] p in
                self?.engine.explodingPiecePercent = p
            }
            .store(in: &cancellables)
        userSettings.$zeroSpecialItemRegen
            .receive(on: DispatchQueue.main)
            .sink { [weak self] z in
                self?.engine.zeroSpecialItemRegen = z
            }
            .store(in: &cancellables)
        userSettings.$gravityRampUsesGoalProgress
            .receive(on: DispatchQueue.main)
            .sink { [weak self] g in
                self?.engine.gravityRampUsesGoalProgress = g
            }
            .store(in: &cancellables)
        userSettings.$gravityRampAggression
            .receive(on: DispatchQueue.main)
            .sink { [weak self] a in
                self?.engine.gravityRampAggression = a
            }
            .store(in: &cancellables)
        if !single, let appModel {
            engine.versusMode = true
            engine.onVersusAttackLines = { [weak appModel] n in
                appModel?.lanSession?.sendGarbageRows(rows: n)
            }
            engine.onVersusGarbageCommitted = { [weak appModel] ack in
                if let ack { appModel?.lanSession?.sendAck(ack) }
            }
            appModel.onVersusPeerGarbageHandler = { [weak self] rows, ackId in
                guard let self else { return }
                let sess = appModel.lanSession
                if self.state.isGameOver {
                    if let ackId { sess?.sendNack(ackId, reason: VersusNackReason.gameOver) }
                    return
                }
                self.engine.applyVersusGarbage(rows: rows, ackMsgId: ackId)
                self.state = self.engine.snapshot()
                if self.state.isGameOver { self.notifyOpponentEliminated() }
            }
            appModel.onVersusPeerPauseHandler = { [weak self] ackId in
                guard let self else { return }
                let sess = appModel.lanSession
                if self.state.isGameOver {
                    if let ackId { sess?.sendNack(ackId, reason: VersusNackReason.gameOver) }
                    return
                }
                if self.state.celebrationActive {
                    if let ackId { sess?.sendNack(ackId, reason: VersusNackReason.celebrationActive) }
                    return
                }
                self.engine.setPausedDirect(true)
                self.versusPauseWeInitiated = false
                self.state = self.engine.snapshot()
                if let ackId {
                    if self.state.isPaused {
                        sess?.sendAck(ackId)
                    } else {
                        sess?.sendNack(ackId, reason: VersusNackReason.invalidState)
                    }
                }
            }
            appModel.onVersusPeerResumeHandler = { [weak self] ackId in
                guard let self else { return }
                let sess = appModel.lanSession
                if self.state.isGameOver {
                    if let ackId { sess?.sendNack(ackId, reason: VersusNackReason.gameOver) }
                    return
                }
                if self.state.celebrationActive {
                    if let ackId { sess?.sendNack(ackId, reason: VersusNackReason.celebrationActive) }
                    return
                }
                self.beginVersusResumeCountdown(sendToPeer: false, peerAckMsgId: ackId)
            }
            appModel.onVersusPeerLeftHandler = { [weak self] ackId in
                guard let self else { return }
                let sess = appModel.lanSession
                if self.state.isGameOver {
                    if let ackId { sess?.sendAck(ackId) }
                    return
                }
                VersusBus.shared.peerLeftGame()
                self.engine.forceVersusEndByRemote()
                self.state = self.engine.snapshot()
                if let ackId { sess?.sendAck(ackId) }
            }
            appModel.flushVersusPeerInbox()
        }
        lastTick = CACurrentMediaTime()
        let target = DisplayTarget { [weak self] in self?.step() }
        linkTarget = target
        let link = CADisplayLink(target: target, selector: #selector(DisplayTarget.fire))
        link.add(to: .main, forMode: .common)
        displayLink = link
    }

    private func step() {
        let now = CACurrentMediaTime()
        let d = min(max((now - lastTick) * 1000, 1), 60)
        lastTick = now
        if !isSinglePlayer {
            let remote = VersusBus.shared.result
            let localLose = localVersusResult == .youLose
            if (remote != .none || localLose) && !state.isGameOver {
                engine.forceVersusEndByRemote()
            }
        }
        engine.tick(deltaMs: d)
        state = engine.snapshot()
        if isSinglePlayer {
            let cd = engine.exportSpecialItemCooldownDeadlines()
            if lastPersistedSpecialCooldowns == nil {
                lastPersistedSpecialCooldowns = cd
            } else if cd != lastPersistedSpecialCooldowns {
                lastPersistedSpecialCooldowns = cd
                SpecialItemCooldownPersistence.save(cd)
            }
        }
        if isSinglePlayer, state.isGameOver, !savedHigh {
            savedHigh = true
            persistHighScore(state.score)
        }
        if isSinglePlayer, state.isGameOver, !savedContinueLevel {
            savedContinueLevel = true
            persistContinueLevelIfHigher(state.level)
        }
        if !isSinglePlayer, state.isGameOver {
            notifyOpponentEliminated()
        }
    }

    private func persistHighScore(_ s: Int) {
        let k = "tetris_high_score_single"
        if s > UserDefaults.standard.integer(forKey: k) {
            UserDefaults.standard.set(s, forKey: k)
        }
    }

    private func persistContinueLevelIfHigher(_ level: Int) {
        let v = max(1, level)
        let stored = UserDefaults.standard.integer(forKey: Self.savedStartLevelKey)
        if v > stored {
            UserDefaults.standard.set(v, forKey: Self.savedStartLevelKey)
        }
    }

    private func notifyOpponentEliminated() {
        if localSentEliminated { return }
        localSentEliminated = true
        appModel?.lanSession?.sendEliminated(score: state.score, lines: state.lines)
        if localVersusResult == .none, VersusBus.shared.result == .none {
            localVersusResult = .youLose
        }
    }

    func moveLeft() {
        engine.moveLeft()
        state = engine.snapshot()
    }

    func moveRight() {
        engine.moveRight()
        state = engine.snapshot()
    }

    func softDrop() {
        engine.softDrop()
        state = engine.snapshot()
    }

    func rotate() {
        engine.rotateCw()
        state = engine.snapshot()
    }

    func hardDrop() {
        engine.hardDrop()
        state = engine.snapshot()
        if isSinglePlayer, state.isGameOver, !savedHigh {
            savedHigh = true
            persistHighScore(state.score)
        }
        if isSinglePlayer, state.isGameOver, !savedContinueLevel {
            savedContinueLevel = true
            persistContinueLevelIfHigher(state.level)
        }
        if !isSinglePlayer, state.isGameOver {
            notifyOpponentEliminated()
        }
    }

    func togglePause() {
        if state.celebrationActive { return }
        if isSinglePlayer {
            engine.togglePause()
            state = engine.snapshot()
            return
        }
        if state.isGameOver { return }
        if !state.isPaused {
            engine.setPausedDirect(true)
            versusPauseWeInitiated = true
            appModel?.lanSession?.sendVersusPause()
            state = engine.snapshot()
            return
        }
        if !versusPauseWeInitiated { return }
        beginVersusResumeCountdown(sendToPeer: true)
    }

    private func beginVersusResumeCountdown(sendToPeer: Bool, peerAckMsgId: Int64? = nil) {
        if isSinglePlayer { return }
        if sendToPeer && !state.isPaused { return }
        if !sendToPeer, let peerAckMsgId, let t = versusResumeTask, !t.isCancelled {
            appModel?.lanSession?.sendNack(peerAckMsgId, reason: VersusNackReason.invalidState)
            return
        }
        if let t = versusResumeTask, !t.isCancelled { return }
        versusResumeTask?.cancel()
        versusResumeTask = Task { @MainActor [weak self] in
            guard let self else { return }
            defer { self.versusResumeTask = nil }
            if sendToPeer {
                self.appModel?.lanSession?.sendVersusResume()
            }
            for n in [3, 2, 1] {
                if Task.isCancelled { return }
                self.versusCountdown = n
                try? await Task.sleep(nanoseconds: 1_000_000_000)
            }
            if Task.isCancelled { return }
            self.versusCountdown = nil
            self.engine.setPausedDirect(false)
            self.versusPauseWeInitiated = false
            self.state = self.engine.snapshot()
            if !self.isSinglePlayer, self.state.isGameOver {
                self.notifyOpponentEliminated()
            }
            if let peerAckMsgId {
                let sess = self.appModel?.lanSession
                if !self.state.isPaused {
                    sess?.sendAck(peerAckMsgId)
                } else {
                    sess?.sendNack(peerAckMsgId, reason: VersusNackReason.invalidState)
                }
            }
        }
    }

    func useSpecialItem(stackIndexFromBottom: Int) {
        if engine.tryUseSpecialItem(stackIndexFromBottom: stackIndexFromBottom) {
            state = engine.snapshot()
        }
    }

    func applyFloodFillBoard(row: Int, col: Int) {
        if engine.applyFloodFillAtCell(row: row, col: col) {
            let s = engine.snapshot()
            state = s
            if isSinglePlayer, s.isGameOver, !savedHigh {
                savedHigh = true
                persistHighScore(s.score)
            }
            if isSinglePlayer, s.isGameOver, !savedContinueLevel {
                savedContinueLevel = true
                persistContinueLevelIfHigher(s.level)
            }
            if !isSinglePlayer, s.isGameOver {
                notifyOpponentEliminated()
            }
        }
    }

    func applyRowRemovePickBoard(row: Int, col: Int) {
        if engine.applyRowRemovePickAtCell(row: row, col: col) {
            let s = engine.snapshot()
            state = s
            if isSinglePlayer, s.isGameOver, !savedHigh {
                savedHigh = true
                persistHighScore(s.score)
            }
            if isSinglePlayer, s.isGameOver, !savedContinueLevel {
                savedContinueLevel = true
                persistContinueLevelIfHigher(s.level)
            }
            if !isSinglePlayer, s.isGameOver {
                notifyOpponentEliminated()
            }
        }
    }

    func stop() {
        versusResumeTask?.cancel()
        versusResumeTask = nil
        if !isSinglePlayer {
            appModel?.lanSession?.sendLeftGame()
        }
        if !isSinglePlayer {
            engine.onVersusGarbageCommitted = nil
            appModel?.onVersusPeerGarbageHandler = nil
            appModel?.onVersusPeerPauseHandler = nil
            appModel?.onVersusPeerResumeHandler = nil
            appModel?.onVersusPeerLeftHandler = nil
            appModel?.clearVersusPeerInbox()
        }
        if isSinglePlayer {
            SpecialItemCooldownPersistence.save(engine.exportSpecialItemCooldownDeadlines())
        }
        if isSinglePlayer, !state.isGameOver {
            persistContinueLevelIfHigher(state.level)
        }
        displayLink?.invalidate()
        displayLink = nil
        linkTarget = nil
        audio.stopBgm()
        appModel?.lanSession?.close()
        appModel?.lanSession = nil
    }

    deinit { stop() }
}

private final class DisplayTarget: NSObject {
    let callback: () -> Void
    init(_ cb: @escaping () -> Void) {
        callback = cb
    }

    @objc func fire() {
        callback()
    }
}
