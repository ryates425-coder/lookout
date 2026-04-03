import Foundation

enum TetrominoType: Int, CaseIterable {
    case I = 1, O = 2, T = 3, S = 4, Z = 5, J = 6, L = 7
}

enum GameSoundEvent {
    case move, rotate, drop, lock, lineClear, tetris, gameOver
}

struct GameConfig {
    static let cols = 10
    static let rows = 22
    static let hiddenRows = 2
    static let visibleRows = rows - hiddenRows
    static let lockDelayMs: Double = 500
    static let linesPerLevel = 10

    static func gravityMs(level: Int) -> Double {
        let l = min(max(level, 1), 20)
        let frames: Int
        switch l {
        case 1: frames = 48
        case 2: frames = 43
        case 3: frames = 38
        case 4: frames = 33
        case 5: frames = 28
        case 6: frames = 23
        case 7: frames = 18
        case 8: frames = 13
        case 9: frames = 8
        case 10: frames = 6
        case 11, 12, 13: frames = 5
        case 14, 15, 16: frames = 4
        case 17, 18, 19: frames = 3
        default: frames = 2
        }
        return Double(frames) * 16.67
    }
}

struct GameViewState {
    var board: [Int]
    var currentType: TetrominoType?
    var currentRotation: Int
    var currentRow: Int
    var currentCol: Int
    var nextType: TetrominoType
    var score: Int
    var lines: Int
    var level: Int
    var isGameOver: Bool
    var isPaused: Bool
}
