import Foundation

enum TetrominoType: Int, CaseIterable {
    case I = 1, O = 2, T = 3, S = 4, Z = 5, J = 6, L = 7
}

enum SpecialItemKind: Hashable {
    /// Bottom button: ~33% slower gravity (longer drop interval).
    case antiGravityLight
    /// Middle button: ~75% slower gravity.
    case antiGravityHeavy
    /// Top button: remove last locked piece (long cooldown).
    case undoLastLock
    /// Index 3: flood-fill encapsulated cavities, then clear lines.
    case floodFill
    /// Index 4: remove bottom row (animated; no lines/score).
    case removeBottom1Row
    /// Index 5: remove bottom four rows (animated; no lines/score).
    case removeBottom4Rows
    /// Index 6: pick a locked block; remove that row only (animated; no lines/score).
    case rowRemovePickSingle
    /// Index 7: pick a locked block; remove that row and up to three below (animated; no lines/score).
    case rowRemovePickBand
}

struct SpecialItemSlotState: Hashable {
    var kind: SpecialItemKind
    /// Seconds until the button can be used again; 0 when ready.
    var cooldownRemaining: TimeInterval
}

enum GameSoundEvent {
    case move, rotate, drop, lock, lineClear, tetris, gameOver, levelUp, undo, floodFill, rowStrip
}

struct GameConfig {
    static let cols = 10
    static let rows = 22
    static let hiddenRows = 2
    static let visibleRows = rows - hiddenRows
    /// Upper bound for the settings “starting level” picker.
    static let settingsStartLevelMax = 50
    static let lockDelayMs: Double = 500
    /// Celebration overlay + gravity freeze after clearing level goals (seconds).
    static let levelCelebrationSeconds: TimeInterval = 2.5
    /// Anti-gravity item effect duration (seconds).
    static let antiGravItemDurationSeconds: TimeInterval = 12
    /// Cooldown before the 33% anti-grav button can be used again.
    static let antiGravLightCooldownSeconds: TimeInterval = 60
    /// Cooldown before the 75% anti-grav button can be used again.
    static let antiGravHeavyCooldownSeconds: TimeInterval = 120
    /// Drop interval multiplier for light anti-grav: 1 / (1 − 0.33).
    static let antiGravLightIntervalMultiplier = 1.0 / (1.0 - 0.33)
    /// Drop interval multiplier for heavy anti-grav: 1 / (1 − 0.75).
    static let antiGravHeavyIntervalMultiplier = 1.0 / 0.25
    /// Cooldown for “undo last lock” (8 minutes).
    static let undoLastLockCooldownSeconds: TimeInterval = 480
    /// Cooldown after flood fill (30 minutes).
    static let floodFillCooldownSeconds: TimeInterval = 1800
    /// Cell type id written by flood fill (O block).
    static let floodFillBlockId: Int = TetrominoType.O.rawValue
    /// Cooldown after remove-bottom-1-row (5 minutes).
    static let bottomStrip1CooldownSeconds: TimeInterval = 300
    /// Cooldown after remove-bottom-4-rows (10 minutes).
    static let bottomStrip4CooldownSeconds: TimeInterval = 600
    /// Cooldown after pick-single-row (10 minutes).
    static let rowRemovePickSingleCooldownSeconds: TimeInterval = 600
    /// Cooldown after pick-row band (20 minutes).
    static let rowRemovePickBandCooldownSeconds: TimeInterval = 1200
    static let undoSeqActiveExitSeconds: TimeInterval = 0.42
    static let undoSeqLockedExitSeconds: TimeInterval = 0.48
    static let undoSeqLockedEnterSeconds: TimeInterval = 0.54
    static var undoSeqExitRowUnits: Double { Double(rows + 8) }
    static let undoSeqEnterLiftRows: Double = 14
    /// Pause before rows are removed in an exploding-piece line clear (seconds).
    static let explodingLineClearAnimSeconds: TimeInterval = 0.72
    /// Pause + VFX for standard (non-exploding) line clears (seconds).
    static let normalLineClearAnimSeconds: TimeInterval = 0.38
    /// Incoming versus garbage uses the same flash as a normal line clear before rows apply.
    static var versusGarbageLineAnimSeconds: TimeInterval { normalLineClearAnimSeconds }
    /// 1…10; line/score goals repeat every 10 displayed levels.
    private static func levelGoalTier(level: Int) -> Int {
        let l = max(level, 1)
        return ((l - 1) % 10) + 1
    }

    /// Each level ÷ this vs previous; decade opens (11, 21, …) use [decadeOpenSpeedup] vs anchor 10 below.
    private static let levelToLevelSpeedup = 1.10
    private static let decadeOpenSpeedup = 1.25
    private static let inLevelRampStrengthBase = 0.40
    private static let inLevelRampStrengthPerDecade = 1.15

    static func levelLineGoal(level: Int) -> Int {
        let tier = levelGoalTier(level: level)
        return min(50, 6 + tier * 2)
    }

    static func levelScoreGoal(level: Int) -> Int {
        let tier = levelGoalTier(level: level)
        return 700 + (tier - 1) * 1100
    }

    /// XOR mixed into the match seed for exploding-piece RNG only; bag order unchanged.
    static let explodingRngSeedXor: Int64 = 1_234_567_890_123_456_789

    /// XOR for level 11–40 start garbage only (isolated from exploding-piece RNG).
    static let levelStartGarbageRngXor: Int64 = 0x6EEB_47F1_9A2B_C8D3

    /// Default exploding spawn chance (0–100) when no user preference is saved.
    static let defaultExplodingPiecePercent = 2

    /// Base ramp window for levels 1–10 (matches Android).
    static let levelGravityRampDurationBaseMs: Double = 50_000
    static let levelGravityRampDurationMinMs: Double = 14_000
    /// Each 10-level block multiplies duration by this; below 1 means a faster time-based ramp.
    private static let levelGravityRampPerBlockScale: Double = 0.80

    static let defaultGravityRampAggression = 50

    static func gravityRampShapeGamma(aggression: Int) -> Double {
        let a = min(100, max(0, aggression))
        return min(0.98, max(0.42, 0.98 - 0.0074 * Double(a)))
    }

    static func gravityRampDurationMultiplier(aggression: Int) -> Double {
        let t = Double(min(100, max(0, aggression))) / 100.0
        return 1.12 - t * 0.42
    }

    /// Time mode: ms of stacking per 1.0 ramp-progress unit (shrinks each 10 levels); progress is unbounded.
    static func levelGravityRampDurationMs(level: Int, aggression: Int) -> Double {
        let block = max(0, (max(level, 1) - 1) / 10)
        let baseDur =
            levelGravityRampDurationBaseMs
            * pow(levelGravityRampPerBlockScale, Double(block))
        let mult = gravityRampDurationMultiplier(aggression: aggression)
        let dur = baseDur * mult
        return max(levelGravityRampDurationMinMs, dur)
    }

    private static func gravityTierFrames(tier: Int) -> Int {
        switch max(1, min(10, tier)) {
        case 1: return 48
        case 2: return 43
        case 3: return 38
        case 4: return 33
        case 5: return 28
        case 6: return 23
        case 7: return 18
        case 8: return 13
        case 9: return 8
        default: return 6
        }
    }

    /// Drop interval at tier start (same 1…10 pattern every 10 displayed levels).
    static func gravityTierMs(tier: Int) -> Double {
        Double(gravityTierFrames(tier: tier)) * 16.67
    }

    static func levelStartDropIntervalMs(level: Int) -> Double {
        let l = max(level, 1)
        let g1 = gravityTierMs(tier: 1)
        let decadeIdx = (l - 1) / 10
        let offset = (l - 1) % 10
        return g1 / pow(decadeOpenSpeedup, Double(decadeIdx)) / pow(levelToLevelSpeedup, Double(offset))
    }

    /// Drop interval at level start (same as `levelStartDropIntervalMs`).
    static func gravityMs(level: Int) -> Double {
        levelStartDropIntervalMs(level: level)
    }

    private static func inLevelRampStrength(level: Int, aggression: Int) -> Double {
        let decade = (max(level, 1) - 1) / 10
        let base = inLevelRampStrengthBase * pow(inLevelRampStrengthPerDecade, Double(decade))
        let agg = (50.0 + Double(min(100, max(0, aggression)))) / 100.0
        return base * agg
    }

    /// interval = levelStart / (1 + strength × progress^γ); strength rises each 10 levels.
    static func gravityMsWithinLevel(level: Int, rampProgress: Double, aggression: Int) -> Double {
        let start = max(1, levelStartDropIntervalMs(level: level))
        let rate = max(0, inLevelRampStrength(level: level, aggression: aggression))
        let gamma = gravityRampShapeGamma(aggression: aggression)
        let p = pow(max(0, rampProgress), gamma)
        let mult = 1.0 + rate * p
        return max(1, start / mult)
    }
}

struct GameViewState {
    var board: [Int]
    /// Same count as `board`; locked cells from an exploding piece stay marked until cleared.
    var boardExploding: [Bool]
    var currentType: TetrominoType?
    /// True if the active piece will place exploding minos when locked.
    var currentPieceExploding: Bool
    var currentRotation: Int
    var currentRow: Int
    var currentCol: Int
    /// Next three pieces after the current one locks, in spawn order.
    var upcomingThree: [TetrominoType]
    /// Exploding flags for each `upcomingThree` entry (same order).
    var upcomingThreeExploding: [Bool]
    var score: Int
    var lines: Int
    var level: Int
    var levelProgressLines: Int
    var levelGoalLines: Int
    var levelProgressScore: Int
    var levelGoalScore: Int
    /// Ramp progress × 100, rounded (can exceed 100; time/goal units, not “% of max speed”). Ignores anti-grav.
    var gravityPercentOfInLevelMax: Int
    var celebrationActive: Bool
    var isGameOver: Bool
    var isPaused: Bool
    /// Board rows in the active line-clear animation (empty when inactive).
    var lineClearAnimationRows: [Int]
    /// 0...1 progress through the hold (exploding vs normal duration).
    var lineClearAnimationProgress: Float
    /// True during exploding line-clear VFX; false during default clear VFX.
    var lineClearAnimationIsExploding: Bool
    /// Board row where the active piece would land (hard drop), same column/rotation.
    var ghostRow: Int
    /// Single-player special items (stack UI + server-free gameplay).
    var specialItemsEnabled: Bool
    /// Slots 0…7. Sidebar shows 3,6,7,5,4,2,1,0 top to bottom.
    var specialItemSlots: [SpecialItemSlotState]
    var antiGravEffectActive: Bool
    /// Seconds left on the anti-gravity buff (0 when inactive).
    var antiGravEffectRemaining: TimeInterval
    var undoLastLockAvailable: Bool
    var undoSequencePhase: Int
    var undoSequenceProgress: Float
    var undoSequenceLockedOverlay: [UndoLastLockAnimCell]
    var undoSequenceRewindPieceType: TetrominoType?
    var undoSequenceRewindPieceExploding: Bool
    /// Flood fill armed: tap an empty cell on the stack, or tap the item again to cancel.
    var floodFillPickingActive: Bool
    /// Single-row pick armed: tap a locked block to clear that row, or tap item to cancel.
    var rowRemovePickSingleArmed: Bool
    /// Band pick armed: tap a locked block to clear that row + up to three below.
    var rowRemovePickBandArmed: Bool
}

struct UndoLastLockAnimCell: Hashable {
    var row: Int
    var col: Int
    var typeId: Int
    var exploding: Bool
}
