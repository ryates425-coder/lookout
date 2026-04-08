import Foundation

/// Wall-clock ms since 1970 for special-item regen + anti-grav effect end. Matches Android DataStore keys (ms).
struct SpecialItemCooldownDeadlines: Equatable {
    var antiGravLightCooldownUntilWallMs: Int64 = 0
    var antiGravHeavyCooldownUntilWallMs: Int64 = 0
    var antiGravEffectUntilWallMs: Int64 = 0
    var undoLastLockCooldownUntilWallMs: Int64 = 0
    var floodFillCooldownUntilWallMs: Int64 = 0
    var rowRemovePickSingleCooldownUntilWallMs: Int64 = 0
    var rowRemovePickBandCooldownUntilWallMs: Int64 = 0
    var bottomStrip1CooldownUntilWallMs: Int64 = 0
    var bottomStrip4CooldownUntilWallMs: Int64 = 0
    var boardClearCooldownUntilWallMs: Int64 = 0
}

enum SpecialItemCooldownPersistence {
    private static let light = "si_anti_grav_light_cd_until_wall_ms"
    private static let heavy = "si_anti_grav_heavy_cd_until_wall_ms"
    private static let effect = "si_anti_grav_effect_until_wall_ms"
    private static let undo = "si_undo_last_lock_cd_until_wall_ms"
    private static let flood = "si_flood_fill_cd_until_wall_ms"
    private static let rowSingle = "si_row_remove_single_cd_until_wall_ms"
    private static let rowBand = "si_row_remove_band_cd_until_wall_ms"
    private static let strip1 = "si_bottom_strip_1_cd_until_wall_ms"
    private static let strip4 = "si_bottom_strip_4_cd_until_wall_ms"
    private static let boardClear = "board_clear_cooldown_until_wall_ms"

    static func load() -> SpecialItemCooldownDeadlines {
        let d = UserDefaults.standard
        return SpecialItemCooldownDeadlines(
            antiGravLightCooldownUntilWallMs: Int64(d.integer(forKey: light)),
            antiGravHeavyCooldownUntilWallMs: Int64(d.integer(forKey: heavy)),
            antiGravEffectUntilWallMs: Int64(d.integer(forKey: effect)),
            undoLastLockCooldownUntilWallMs: Int64(d.integer(forKey: undo)),
            floodFillCooldownUntilWallMs: Int64(d.integer(forKey: flood)),
            rowRemovePickSingleCooldownUntilWallMs: Int64(d.integer(forKey: rowSingle)),
            rowRemovePickBandCooldownUntilWallMs: Int64(d.integer(forKey: rowBand)),
            bottomStrip1CooldownUntilWallMs: Int64(d.integer(forKey: strip1)),
            bottomStrip4CooldownUntilWallMs: Int64(d.integer(forKey: strip4)),
            boardClearCooldownUntilWallMs: Int64(d.integer(forKey: boardClear)),
        )
    }

    static func save(_ x: SpecialItemCooldownDeadlines) {
        let d = UserDefaults.standard
        d.set(Int(x.antiGravLightCooldownUntilWallMs), forKey: light)
        d.set(Int(x.antiGravHeavyCooldownUntilWallMs), forKey: heavy)
        d.set(Int(x.antiGravEffectUntilWallMs), forKey: effect)
        d.set(Int(x.undoLastLockCooldownUntilWallMs), forKey: undo)
        d.set(Int(x.floodFillCooldownUntilWallMs), forKey: flood)
        d.set(Int(x.rowRemovePickSingleCooldownUntilWallMs), forKey: rowSingle)
        d.set(Int(x.rowRemovePickBandCooldownUntilWallMs), forKey: rowBand)
        d.set(Int(x.bottomStrip1CooldownUntilWallMs), forKey: strip1)
        d.set(Int(x.bottomStrip4CooldownUntilWallMs), forKey: strip4)
        d.set(Int(x.boardClearCooldownUntilWallMs), forKey: boardClear)
    }
}
