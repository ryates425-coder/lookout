import Combine
import Foundation
import QuartzCore

/// Drives the engine on a display link and wires LAN + high score (single player).
final class IOSGameViewModel: ObservableObject {
    @Published private(set) var state: GameViewState
    @Published private(set) var localVersusResult: VersusUiResult = .none

    let isSinglePlayer: Bool

    private let audio = TetrisAudio()
    private let engine: GameEngine
    private var displayLink: CADisplayLink?
    private var linkTarget: DisplayTarget?
    private var lastTick: CFTimeInterval = 0
    private var localSentEliminated = false
    private var savedHigh = false

    private weak var appModel: AppModel?

    init(seed: Int64, single: Bool, appModel: AppModel?) {
        isSinglePlayer = single
        self.appModel = appModel
        let a = audio
        engine = GameEngine(seed: seed) { ev in a.play(ev) }
        state = engine.snapshot()
        VersusBus.shared.reset()
        a.startBgm()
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
        engine.tick(deltaMs: d)
        state = engine.snapshot()
        if isSinglePlayer, state.isGameOver, !savedHigh {
            savedHigh = true
            persistHighScore(state.score)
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
        if !isSinglePlayer, state.isGameOver {
            notifyOpponentEliminated()
        }
    }

    func togglePause() {
        engine.togglePause()
        state = engine.snapshot()
    }

    func stop() {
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
