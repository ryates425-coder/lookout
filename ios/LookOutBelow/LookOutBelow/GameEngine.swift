import Foundation

final class GameEngine {
    private var bag: BagRandomizer
    private var board: [Int]
    private var currentType: TetrominoType?
    private var currentRotation = 0
    private var currentRow = 0
    private var currentCol = 0
    private var nextType: TetrominoType
    private var score = 0
    private var lines = 0
    private var level = 1
    private var isGameOver = false
    private(set) var isPaused = false

    private var fallAccumMs: Double = 0
    private var lockAccumMs: Double = 0
    private var locking = false

    private let onSound: (GameSoundEvent) -> Void

    init(seed: Int64, onSound: @escaping (GameSoundEvent) -> Void = { _ in }) {
        bag = BagRandomizer(seed: seed)
        board = [Int](repeating: 0, count: GameConfig.cols * GameConfig.rows)
        self.onSound = onSound
        nextType = bag.next()
        spawn()
    }

    private func idx(_ r: Int, _ c: Int) -> Int { r * GameConfig.cols + c }

    private func occupied(_ r: Int, _ c: Int) -> Bool {
        if c < 0 || c >= GameConfig.cols { return true }
        if r >= GameConfig.rows { return true }
        if r < 0 { return false }
        return board[idx(r, c)] != 0
    }

    private func fits(_ t: TetrominoType, _ rot: Int, _ row: Int, _ col: Int) -> Bool {
        for (dr, dc) in PieceShapes.cells(t, rotation: rot) {
            let r = row + dr
            let c = col + dc
            if occupied(r, c) { return false }
        }
        return true
    }

    private func spawn() {
        let t = nextType
        nextType = bag.next()
        currentType = t
        currentRotation = 0
        currentRow = 0
        currentCol = 3
        if !fits(t, currentRotation, currentRow, currentCol) {
            isGameOver = true
            onSound(.gameOver)
        }
        locking = false
        lockAccumMs = 0
        fallAccumMs = 0
    }

    func restart(seed: Int64) {
        bag = BagRandomizer(seed: seed)
        board = [Int](repeating: 0, count: GameConfig.cols * GameConfig.rows)
        score = 0
        lines = 0
        level = 1
        isGameOver = false
        isPaused = false
        fallAccumMs = 0
        lockAccumMs = 0
        locking = false
        nextType = bag.next()
        spawn()
    }

    func togglePause() {
        if !isGameOver { isPaused.toggle() }
    }

    func tick(deltaMs: Double) {
        if isGameOver || isPaused { return }
        guard let type = currentType else { return }
        if locking {
            lockAccumMs += deltaMs
            if lockAccumMs >= GameConfig.lockDelayMs {
                merge()
            }
            return
        }
        fallAccumMs += deltaMs
        let g = GameConfig.gravityMs(level: level)
        while fallAccumMs >= g {
            fallAccumMs -= g
            if fits(type, currentRotation, currentRow + 1, currentCol) {
                currentRow += 1
            } else {
                locking = true
                lockAccumMs = 0
                break
            }
        }
    }

    @discardableResult
    func moveLeft() -> Bool {
        if isGameOver || isPaused { return false }
        guard let type = currentType else { return false }
        if fits(type, currentRotation, currentRow, currentCol - 1) {
            currentCol -= 1
            resetLockOnMove()
            onSound(.move)
            return true
        }
        return false
    }

    @discardableResult
    func moveRight() -> Bool {
        if isGameOver || isPaused { return false }
        guard let type = currentType else { return false }
        if fits(type, currentRotation, currentRow, currentCol + 1) {
            currentCol += 1
            resetLockOnMove()
            onSound(.move)
            return true
        }
        return false
    }

    @discardableResult
    func softDrop() -> Bool {
        if isGameOver || isPaused { return false }
        guard let type = currentType else { return false }
        if fits(type, currentRotation, currentRow + 1, currentCol) {
            currentRow += 1
            score += 1
            resetLockOnMove()
            onSound(.drop)
            return true
        }
        return false
    }

    @discardableResult
    func rotateCw() -> Bool {
        if isGameOver || isPaused { return false }
        guard let type = currentType else { return false }
        let nrot = (currentRotation + 1) % PieceShapes.rotationCount(type)
        let kicks = [(0, 0), (-1, 0), (1, 0), (0, -1), (-1, -1), (1, -1), (0, 1), (-2, 0), (2, 0)]
        for (kr, kc) in kicks {
            if fits(type, nrot, currentRow + kr, currentCol + kc) {
                currentRotation = nrot
                currentRow += kr
                currentCol += kc
                resetLockOnMove()
                onSound(.rotate)
                return true
            }
        }
        return false
    }

    func hardDrop() {
        if isGameOver || isPaused { return }
        guard let type = currentType else { return }
        var drop = 0
        while fits(type, currentRotation, currentRow + 1, currentCol) {
            currentRow += 1
            drop += 1
        }
        score += drop * 2
        onSound(.drop)
        merge()
    }

    private func resetLockOnMove() {
        if locking {
            guard let type = currentType else { return }
            if fits(type, currentRotation, currentRow + 1, currentCol) {
                locking = false
                lockAccumMs = 0
            } else {
                lockAccumMs = 0
            }
        }
    }

    private func merge() {
        guard let type = currentType else { return }
        for (dr, dc) in PieceShapes.cells(type, rotation: currentRotation) {
            let r = currentRow + dr
            let c = currentCol + dc
            if r >= 0 && r < GameConfig.rows && c >= 0 && c < GameConfig.cols {
                board[idx(r, c)] = type.rawValue
            }
        }
        onSound(.lock)
        let cleared = clearLines()
        if cleared == 4 { onSound(.tetris) }
        else if cleared > 0 { onSound(.lineClear) }
        spawn()
    }

    private func clearLines() -> Int {
        var cleared = 0
        var r = GameConfig.rows - 1
        while r >= 0 {
            var full = true
            for c in 0 ..< GameConfig.cols {
                if board[idx(r, c)] == 0 {
                    full = false
                    break
                }
            }
            if full {
                cleared += 1
                if r > 0 {
                    for rr in stride(from: r, through: 1, by: -1) {
                        for c in 0 ..< GameConfig.cols {
                            board[idx(rr, c)] = board[idx(rr - 1, c)]
                        }
                    }
                }
                for c in 0 ..< GameConfig.cols {
                    board[idx(0, c)] = 0
                }
            } else {
                r -= 1
            }
        }
        if cleared > 0 {
            let lineScore: Int
            switch cleared {
            case 1: lineScore = 100 * level
            case 2: lineScore = 300 * level
            case 3: lineScore = 500 * level
            default: lineScore = 800 * level
            }
            score += lineScore
            lines += cleared
            level = max(1, lines / GameConfig.linesPerLevel + 1)
        }
        return cleared
    }

    func snapshot() -> GameViewState {
        GameViewState(
            board: board,
            currentType: currentType,
            currentRotation: currentRotation,
            currentRow: currentRow,
            currentCol: currentCol,
            nextType: nextType,
            score: score,
            lines: lines,
            level: level,
            isGameOver: isGameOver,
            isPaused: isPaused
        )
    }
}
