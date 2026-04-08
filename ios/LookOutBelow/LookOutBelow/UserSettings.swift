import Combine
import Foundation

/// Persisted game preferences (ghost piece, sound).
final class UserSettings: ObservableObject {
    private enum Keys {
        static let ghost = "tetris_settings_ghost_piece"
        static let sound = "tetris_settings_sound"
        static let explodingPercent = "tetris_settings_exploding_percent"
        static let zeroSpecialItemRegen = "tetris_settings_zero_special_item_regen"
        static let preferredStartLevel = "tetris_settings_preferred_start_level"
        static let gravityRampUsesGoalProgress = "tetris_settings_gravity_ramp_goal_progress"
        static let gravityRampAggression = "tetris_settings_gravity_ramp_aggression"
        static let headToHeadScreenName = "tetris_h2h_screen_name"
        static let headToHeadInstanceId = "tetris_h2h_instance_id"
    }

    @Published var showGhostPiece: Bool {
        didSet { UserDefaults.standard.set(showGhostPiece, forKey: Keys.ghost) }
    }

    @Published var soundEnabled: Bool {
        didSet { UserDefaults.standard.set(soundEnabled, forKey: Keys.sound) }
    }

    /// 0...100
    @Published var explodingPiecePercent: Int {
        didSet { UserDefaults.standard.set(explodingPiecePercent, forKey: Keys.explodingPercent) }
    }

    /// When true, special items have no post-use cooldown (effect / undo VFX still apply).
    @Published var zeroSpecialItemRegen: Bool {
        didSet { UserDefaults.standard.set(zeroSpecialItemRegen, forKey: Keys.zeroSpecialItemRegen) }
    }

    /// 1…`GameConfig.settingsStartLevelMax`; used when starting a new single-player run from the title screen.
    @Published var preferredStartLevel: Int {
        didSet {
            let clamped = min(GameConfig.settingsStartLevelMax, max(1, preferredStartLevel))
            if clamped != preferredStartLevel {
                preferredStartLevel = clamped
                return
            }
            UserDefaults.standard.set(clamped, forKey: Keys.preferredStartLevel)
        }
    }

    /// When true, ramp progress uses line + score vs goals; when false, active time (time unit shrinks per 10 levels).
    @Published var gravityRampUsesGoalProgress: Bool {
        didSet {
            UserDefaults.standard.set(gravityRampUsesGoalProgress, forKey: Keys.gravityRampUsesGoalProgress)
        }
    }

    /// 0…100; scales in-level gravity ramp strength.
    @Published var gravityRampAggression: Int {
        didSet {
            let clamped = min(100, max(0, gravityRampAggression))
            if clamped != gravityRampAggression {
                gravityRampAggression = clamped
                return
            }
            UserDefaults.standard.set(clamped, forKey: Keys.gravityRampAggression)
        }
    }

    @Published var headToHeadScreenName: String {
        didSet { UserDefaults.standard.set(headToHeadScreenName, forKey: Keys.headToHeadScreenName) }
    }

    /// Stable device id for Bonjour self-filter (`h2h-{hex4}-…` service names).
    private(set) var headToHeadInstanceId: String

    init() {
        let d = UserDefaults.standard
        if d.object(forKey: Keys.ghost) == nil {
            showGhostPiece = false
        } else {
            showGhostPiece = d.bool(forKey: Keys.ghost)
        }
        if d.object(forKey: Keys.sound) == nil {
            soundEnabled = true
        } else {
            soundEnabled = d.bool(forKey: Keys.sound)
        }
        if d.object(forKey: Keys.explodingPercent) == nil {
            explodingPiecePercent = GameConfig.defaultExplodingPiecePercent
        } else {
            explodingPiecePercent = min(100, max(0, d.integer(forKey: Keys.explodingPercent)))
        }
        if d.object(forKey: Keys.zeroSpecialItemRegen) == nil {
            zeroSpecialItemRegen = false
        } else {
            zeroSpecialItemRegen = d.bool(forKey: Keys.zeroSpecialItemRegen)
        }
        if d.object(forKey: Keys.preferredStartLevel) == nil {
            preferredStartLevel = 1
        } else {
            let raw = d.integer(forKey: Keys.preferredStartLevel)
            preferredStartLevel = min(GameConfig.settingsStartLevelMax, max(1, raw))
        }
        if d.object(forKey: Keys.gravityRampUsesGoalProgress) == nil {
            gravityRampUsesGoalProgress = false
        } else {
            gravityRampUsesGoalProgress = d.bool(forKey: Keys.gravityRampUsesGoalProgress)
        }
        if d.object(forKey: Keys.gravityRampAggression) == nil {
            gravityRampAggression = GameConfig.defaultGravityRampAggression
        } else {
            gravityRampAggression = min(100, max(0, d.integer(forKey: Keys.gravityRampAggression)))
        }
        if let existing = d.string(forKey: Keys.headToHeadInstanceId), !existing.isEmpty {
            headToHeadInstanceId = existing
        } else {
            let u = UUID().uuidString
            headToHeadInstanceId = u
            d.set(u, forKey: Keys.headToHeadInstanceId)
        }
        headToHeadScreenName = d.string(forKey: Keys.headToHeadScreenName) ?? ""
    }
}
