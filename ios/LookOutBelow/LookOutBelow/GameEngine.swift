import Foundation

private struct LineClearPlan {
    let rowsToRemove: Set<Int>
    let clearedCount: Int
    let lineScore: Int
    let fullRowCount: Int
    let deferForExplosionAnim: Bool
    let countsTowardStats: Bool
}

private enum RowRemovePickArm {
    case none
    case single
    case band
}

final class GameEngine {
    /// Chance each spawn is an exploding piece: 0...100 (%).
    var explodingPiecePercent: Int = GameConfig.defaultExplodingPiecePercent
    /// When true, special items skip button cooldown after use; active buff and undo VFX still gate reuse.
    var zeroSpecialItemRegen: Bool = false
    /// When true, ramp progress = mean(line/goal, score/goal); when false, stacking time / ramp duration unit.
    var gravityRampUsesGoalProgress: Bool = false
    /// 0…100; scales ramp strength and curve (~1× near 50). Decade also stiffens ramp in `GameConfig`.
    var gravityRampAggression: Int = GameConfig.defaultGravityRampAggression

    private var bag: BagRandomizer
    private var explodingRng: PortableRandom
    private var gameSeed: Int64
    private var board: [Int]
    private var currentType: TetrominoType?
    private var currentPieceExploding = false
    private var currentRotation = 0
    private var currentRow = 0
    private var currentCol = 0
    private var nextType: TetrominoType
    private var nextType2: TetrominoType
    private var nextType3: TetrominoType
    private var nextExploding: Bool
    private var nextExploding2: Bool
    private var nextExploding3: Bool
    private var boardExploding: [Bool]
    private var boardPieceId: [Int]
    private var nextPieceId = 0
    private var score = 0
    private var lines = 0
    private var level = 1
    private var levelBaselineLines = 0
    private var levelBaselineScore = 0
    private var levelGravityElapsedMs: Double = 0
    private var freezeTicksUntilUptime: TimeInterval = 0
    private var isGameOver = false
    private(set) var isPaused = false

    var versusMode = false
    var onVersusAttackLines: ((Int) -> Void)?
    /// After incoming garbage is committed (post-VFX), once per `applyVersusGarbage` batch.
    var onVersusGarbageCommitted: ((Int64?) -> Void)?

    private struct VersusGarbageBatch {
        let rows: Int
        let ackMsgId: Int64?
    }

    private var versusGarbageBatchQueue: [VersusGarbageBatch] = []
    private var versusGarbagePendingApply = 0
    private var versusGarbagePendingAck: Int64?
    private var versusGarbageAnimStartUptime: TimeInterval = 0
    private var versusGarbageAnimEndUptime: TimeInterval = 0

    private var fallAccumMs: Double = 0
    private var lockAccumMs: Double = 0
    private var locking = false

    private var pendingLineClear: LineClearPlan?
    private var pendingLineClearIsExplodingVfx = false
    private var lineClearAnimStartUptime: TimeInterval = 0
    private var lineClearAnimEndUptime: TimeInterval = 0
    private var pendingLineClearFromFloodFill = false

    private struct LastLockedPiece {
        let pieceId: Int
        let cells: [(Int, Int)]
    }

    private var lastLockedPiece: LastLockedPiece?
    private var undoLastLockCooldownUntilWallMs: Int64 = 0

    private var floodFillPicking = false
    private var floodFillCooldownUntilWallMs: Int64 = 0
    private var rowRemovePickArm: RowRemovePickArm = .none
    private var rowRemovePickSingleCooldownUntilWallMs: Int64 = 0
    private var rowRemovePickBandCooldownUntilWallMs: Int64 = 0
    private var bottomStrip1CooldownUntilWallMs: Int64 = 0
    private var bottomStrip4CooldownUntilWallMs: Int64 = 0
    private var boardClearCooldownUntilWallMs: Int64 = 0

    private func gameplayPickingBlocksActions() -> Bool {
        floodFillPicking || rowRemovePickArm != .none
    }

    private struct UndoRewindSnapshot {
        let pieceType: TetrominoType
        let pieceExploding: Bool
        let nextType: TetrominoType
        let nextType2: TetrominoType
        let nextType3: TetrominoType
        let nextExploding: Bool
        let nextExploding2: Bool
        let nextExploding3: Bool
    }

    private var undoRewindSnapshot: UndoRewindSnapshot?

    private struct UndoPlaybackSave {
        let lockedCells: [UndoLastLockAnimCell]
    }

    private var undoSequencePhase: Int = 0
    private var undoPhaseStartUptime: TimeInterval = 0
    private var undoPlaybackSave: UndoPlaybackSave?
    /// Wall-clock ms when undo VFX started; extends anti-grav effect by paused real time.
    private var undoRealWallStartMs: Int64 = 0

    private let onSound: (GameSoundEvent) -> Void
    private let specialItemsMode: Bool
    private var antiGravLightCooldownUntilWallMs: Int64 = 0
    private var antiGravHeavyCooldownUntilWallMs: Int64 = 0
    private var antiGravEffectUntilWallMs: Int64 = 0
    private var antiGravIntervalMultiplier: Double = 1

    private static func wallNowMs() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000)
    }

    init(
        seed: Int64,
        specialItemsMode: Bool = false,
        onSound: @escaping (GameSoundEvent) -> Void = { _ in },
    ) {
        self.specialItemsMode = specialItemsMode
        gameSeed = seed
        bag = BagRandomizer(seed: seed)
        explodingRng = PortableRandom(seed: seed ^ GameConfig.explodingRngSeedXor)
        board = [Int](repeating: 0, count: GameConfig.cols * GameConfig.rows)
        boardExploding = [Bool](repeating: false, count: GameConfig.cols * GameConfig.rows)
        boardPieceId = [Int](repeating: 0, count: GameConfig.cols * GameConfig.rows)
        self.onSound = onSound
        nextType = bag.next()
        nextType2 = bag.next()
        nextType3 = bag.next()
        nextExploding = rollExploding()
        nextExploding2 = rollExploding()
        nextExploding3 = rollExploding()
        spawn()
    }

    /// Slots 0…7 — see `GameViewState.specialItemSlots`.
    @discardableResult
    func tryUseSpecialItem(stackIndexFromBottom: Int) -> Bool {
        if !specialItemsMode || isGameOver { return false }
        if pendingLineClear != nil { return false }
        if isVersusGarbageAnimating() { return false }
        let now = ProcessInfo.processInfo.systemUptime
        if now < freezeTicksUntilUptime { return false }
        switch rowRemovePickArm {
        case .single:
            if stackIndexFromBottom != 6 { return false }
            rowRemovePickArm = .none
            return true
        case .band:
            if stackIndexFromBottom != 7 { return false }
            rowRemovePickArm = .none
            return true
        case .none:
            break
        }
        if floodFillPicking {
            if stackIndexFromBottom != 3 { return false }
            floodFillPicking = false
            return true
        }
        if isPaused { return false }
        let wallNow = Self.wallNowMs()
        let kind: SpecialItemKind
        switch stackIndexFromBottom {
        case 0: kind = .antiGravityLight
        case 1: kind = .antiGravityHeavy
        case 2: kind = .undoLastLock
        case 3: kind = .floodFill
        case 4: kind = .removeBottom1Row
        case 5: kind = .removeBottom4Rows
        case 6: kind = .rowRemovePickSingle
        case 7: kind = .rowRemovePickBand
        default: return false
        }
        if kind == .undoLastLock {
            return tryUseUndoLastLock(now: now)
        }
        if kind == .floodFill {
            if undoSequencePhase != 0 { return false }
            if !zeroSpecialItemRegen, wallNow < floodFillCooldownUntilWallMs { return false }
            rowRemovePickArm = .none
            floodFillPicking = true
            return true
        }
        if kind == .rowRemovePickSingle {
            if undoSequencePhase != 0 { return false }
            if !zeroSpecialItemRegen, wallNow < rowRemovePickSingleCooldownUntilWallMs { return false }
            floodFillPicking = false
            rowRemovePickArm = .single
            return true
        }
        if kind == .rowRemovePickBand {
            if undoSequencePhase != 0 { return false }
            if !zeroSpecialItemRegen, wallNow < rowRemovePickBandCooldownUntilWallMs { return false }
            floodFillPicking = false
            rowRemovePickArm = .band
            return true
        }
        if kind == .removeBottom1Row {
            return tryBeginBottomStripRemoval(rowCount: 1, now: now)
        }
        if kind == .removeBottom4Rows {
            return tryBeginBottomStripRemoval(rowCount: 4, now: now)
        }
        if wallNow < antiGravEffectUntilWallMs { return false }
        if !zeroSpecialItemRegen {
            let cooldownUntilWall =
                kind == .antiGravityLight
                ? antiGravLightCooldownUntilWallMs : antiGravHeavyCooldownUntilWallMs
            if wallNow < cooldownUntilWall { return false }
        }
        switch kind {
        case .antiGravityLight:
            antiGravIntervalMultiplier = GameConfig.antiGravLightIntervalMultiplier
            if !zeroSpecialItemRegen {
                antiGravLightCooldownUntilWallMs =
                    wallNow + Int64(GameConfig.antiGravLightCooldownSeconds * Self._cdMsPerSecond)
            }
        case .antiGravityHeavy:
            antiGravIntervalMultiplier = GameConfig.antiGravHeavyIntervalMultiplier
            if !zeroSpecialItemRegen {
                antiGravHeavyCooldownUntilWallMs =
                    wallNow + Int64(GameConfig.antiGravHeavyCooldownSeconds * Self._cdMsPerSecond)
            }
        case .undoLastLock, .floodFill, .removeBottom1Row, .removeBottom4Rows, .rowRemovePickSingle,
            .rowRemovePickBand:
            return false
        }
        antiGravEffectUntilWallMs =
            wallNow + Int64(GameConfig.antiGravItemDurationSeconds * Self._cdMsPerSecond)
        return true
    }

    private static let _cdMsPerSecond: Double = 1000

    private func buildExplodingExpandedRowRemovalPlan(baseRows: Set<Int>) -> LineClearPlan {
        var pieceIdsToExpand = Set<Int>()
        for r in baseRows {
            for c in 0 ..< GameConfig.cols {
                let i = idx(r, c)
                if boardExploding[i] {
                    let pid = boardPieceId[i]
                    if pid != 0 { pieceIdsToExpand.insert(pid) }
                }
            }
        }
        var rowsToRemove = baseRows
        if !pieceIdsToExpand.isEmpty {
            for r in 0 ..< GameConfig.rows {
                for c in 0 ..< GameConfig.cols {
                    if pieceIdsToExpand.contains(boardPieceId[idx(r, c)]) {
                        rowsToRemove.insert(r)
                        break
                    }
                }
            }
        }
        return LineClearPlan(
            rowsToRemove: rowsToRemove,
            clearedCount: 0,
            lineScore: 0,
            fullRowCount: 0,
            deferForExplosionAnim: !pieceIdsToExpand.isEmpty,
            countsTowardStats: false
        )
    }

    private func buildBottomStripRemovalPlan(rowCount: Int) -> LineClearPlan {
        var baseRows = Set<Int>()
        for r in (GameConfig.rows - rowCount) ..< GameConfig.rows {
            baseRows.insert(r)
        }
        return buildExplodingExpandedRowRemovalPlan(baseRows: baseRows)
    }

    /// Band pick: selected row and up to three rows below, clamped (downward = increasing row index).
    private func baseRowsForRowRemovePickBand(selectedRow: Int) -> Set<Int> {
        var rows = Set<Int>()
        for dr in 0 ... 3 {
            let r = selectedRow + dr
            if r >= 0 && r < GameConfig.rows { rows.insert(r) }
        }
        return rows
    }

    private func tryBeginBottomStripRemoval(rowCount: Int, now: TimeInterval) -> Bool {
        if undoSequencePhase != 0 { return false }
        if rowCount != 1 && rowCount != 4 { return false }
        let wallNow = Self.wallNowMs()
        let cdUntilWall = rowCount == 1 ? bottomStrip1CooldownUntilWallMs : bottomStrip4CooldownUntilWallMs
        if !zeroSpecialItemRegen, wallNow < cdUntilWall { return false }
        let plan = buildBottomStripRemovalPlan(rowCount: rowCount)
        lastLockedPiece = nil
        undoRewindSnapshot = nil
        pendingLineClearFromFloodFill = false
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        lineClearAnimStartUptime = now
        lineClearAnimEndUptime =
            now
            + (plan.deferForExplosionAnim
                ? GameConfig.explodingLineClearAnimSeconds : GameConfig.normalLineClearAnimSeconds)
        if !zeroSpecialItemRegen {
            if rowCount == 1 {
                bottomStrip1CooldownUntilWallMs =
                    wallNow + Int64(GameConfig.bottomStrip1CooldownSeconds * Self._cdMsPerSecond)
            } else {
                bottomStrip4CooldownUntilWallMs =
                    wallNow + Int64(GameConfig.bottomStrip4CooldownSeconds * Self._cdMsPerSecond)
            }
        }
        return true
    }

    private func undoPhaseDurationSeconds(_ phase: Int) -> TimeInterval {
        switch phase {
        case 1: return GameConfig.undoSeqActiveExitSeconds
        case 2: return GameConfig.undoSeqLockedExitSeconds
        case 3: return GameConfig.undoSeqLockedEnterSeconds
        default: return 0
        }
    }

    private func abortUndoSequence() {
        undoSequencePhase = 0
        undoPhaseStartUptime = 0
        undoPlaybackSave = nil
        undoRealWallStartMs = 0
    }

    private func extendAntiGravForUndoPauseEnded() {
        let start = undoRealWallStartMs
        if start == 0 { return }
        let nowWall = Self.wallNowMs()
        let elapsed = nowWall - start
        if elapsed > 0, antiGravEffectUntilWallMs > start {
            antiGravEffectUntilWallMs += elapsed
        }
    }

    private func tryUseUndoLastLock(now: TimeInterval) -> Bool {
        let wallNow = Self.wallNowMs()
        if gameplayPickingBlocksActions() { return false }
        if undoSequencePhase != 0 { return false }
        if !zeroSpecialItemRegen, wallNow < undoLastLockCooldownUntilWallMs { return false }
        if currentType == nil { return false }
        if undoRewindSnapshot == nil { return false }
        guard let snap = lastLockedPiece else { return false }
        for (r, c) in snap.cells {
            let i = idx(r, c)
            if boardPieceId[i] != snap.pieceId || board[i] == 0 { return false }
        }
        let lockedCells: [UndoLastLockAnimCell] = snap.cells.map { (r, c) in
            let i = idx(r, c)
            return UndoLastLockAnimCell(row: r, col: c, typeId: board[i], exploding: boardExploding[i])
        }
        undoPlaybackSave = UndoPlaybackSave(lockedCells: lockedCells)
        undoSequencePhase = 1
        undoPhaseStartUptime = now
        undoRealWallStartMs = wallNow
        undoLastLockCooldownUntilWallMs =
            zeroSpecialItemRegen
            ? 0 : wallNow + Int64(GameConfig.undoLastLockCooldownSeconds * Self._cdMsPerSecond)
        onSound(.undo)
        return true
    }

    private func advanceUndoSequenceIfDue(now: TimeInterval) {
        let phase = undoSequencePhase
        if phase == 0 { return }
        let dur = undoPhaseDurationSeconds(phase)
        if dur <= 0 || now < undoPhaseStartUptime + dur { return }

        switch phase {
        case 1:
            currentType = nil
            locking = false
            lockAccumMs = 0
            fallAccumMs = 0
            guard let save = undoPlaybackSave else {
                abortUndoSequence()
                return
            }
            for cell in save.lockedCells {
                let i = idx(cell.row, cell.col)
                board[i] = 0
                boardExploding[i] = false
                boardPieceId[i] = 0
            }
            lastLockedPiece = nil
            undoSequencePhase = 2
            undoPhaseStartUptime = now
        case 2:
            if let rw = undoRewindSnapshot {
                nextType = rw.nextType
                nextType2 = rw.nextType2
                nextType3 = rw.nextType3
                nextExploding = rw.nextExploding
                nextExploding2 = rw.nextExploding2
                nextExploding3 = rw.nextExploding3
            }
            undoSequencePhase = 3
            undoPhaseStartUptime = now
        case 3:
            guard let rw = undoRewindSnapshot else {
                abortUndoSequence()
                return
            }
            nextType = rw.nextType
            nextType2 = rw.nextType2
            nextType3 = rw.nextType3
            nextExploding = rw.nextExploding
            nextExploding2 = rw.nextExploding2
            nextExploding3 = rw.nextExploding3
            currentType = rw.pieceType
            currentPieceExploding = rw.pieceExploding
            currentRotation = 0
            currentRow = 0
            currentCol = 3
            if !fits(rw.pieceType, currentRotation, currentRow, currentCol) {
                isGameOver = true
                onSound(.gameOver)
            }
            lastLockedPiece = nil
            undoRewindSnapshot = nil
            fallAccumMs = 0
            locking = false
            lockAccumMs = 0
            extendAntiGravForUndoPauseEnded()
            abortUndoSequence()
        default:
            abortUndoSequence()
        }
    }

    /// True for empty cells 4-connected to row 0 through empty cells (open to “sky”).
    private func computeExteriorEmptyMask(_ b: [Int]) -> [Bool] {
        let rows = GameConfig.rows
        let cols = GameConfig.cols
        var exterior = [Bool](repeating: false, count: rows * cols)
        var q: [(Int, Int)] = []
        var qh = 0
        for c in 0 ..< cols {
            let i = idx(0, c)
            if i < b.count, b[i] == 0, !exterior[i] {
                exterior[i] = true
                q.append((0, c))
            }
        }
        while qh < q.count {
            let (r, c) = q[qh]
            qh += 1
            for (nr, nc) in [(r - 1, c), (r + 1, c), (r, c - 1), (r, c + 1)] {
                if nr < 0 || nr >= rows || nc < 0 || nc >= cols { continue }
                let ni = idx(nr, nc)
                if ni >= b.count || b[ni] != 0 || exterior[ni] { continue }
                exterior[ni] = true
                q.append((nr, nc))
            }
        }
        return exterior
    }

    /// Flood-fill encapsulated empty region at `(row, col)` (hole with no empty path to row 0). Uses same line-clear animation as locks.
    @discardableResult
    func applyFloodFillAtCell(row: Int, col: Int) -> Bool {
        if !floodFillPicking { return false }
        if row < 0 || row >= GameConfig.rows || col < 0 || col >= GameConfig.cols { return false }
        let startI = idx(row, col)
        if board[startI] != 0 { return false }
        let exterior = computeExteriorEmptyMask(board)
        if exterior[startI] { return false }
        var visited = [Bool](repeating: false, count: board.count)
        var queue: [(Int, Int)] = []
        var head = 0
        var toFill: [(Int, Int)] = []
        func enqueue(_ r: Int, _ c: Int) {
            if r < 0 || r >= GameConfig.rows || c < 0 || c >= GameConfig.cols { return }
            let i = idx(r, c)
            if visited[i] || board[i] != 0 || exterior[i] { return }
            visited[i] = true
            queue.append((r, c))
        }
        enqueue(row, col)
        while head < queue.count {
            let (r, c) = queue[head]
            head += 1
            toFill.append((r, c))
            enqueue(r - 1, c)
            enqueue(r + 1, c)
            enqueue(r, c - 1)
            enqueue(r, c + 1)
        }
        nextPieceId += 1
        let pieceId = nextPieceId
        let fillId = GameConfig.floodFillBlockId
        for (r, c) in toFill {
            let i = idx(r, c)
            board[i] = fillId
            boardExploding[i] = false
            boardPieceId[i] = pieceId
        }
        lastLockedPiece = nil
        undoRewindSnapshot = nil
        floodFillPicking = false
        let now = ProcessInfo.processInfo.systemUptime
        let wallNow = Self.wallNowMs()
        if !zeroSpecialItemRegen {
            floodFillCooldownUntilWallMs =
                wallNow + Int64(GameConfig.floodFillCooldownSeconds * Self._cdMsPerSecond)
        }
        onSound(.floodFill)
        guard let plan = computeLineClearPlan() else { return true }
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        pendingLineClearFromFloodFill = true
        lineClearAnimStartUptime = now
        lineClearAnimEndUptime =
            now
            + (plan.deferForExplosionAnim
                ? GameConfig.explodingLineClearAnimSeconds : GameConfig.normalLineClearAnimSeconds)
        return true
    }

    /// Row-remove picking: single row vs row + up to three below (same VFX; no score/lines).
    @discardableResult
    func applyRowRemovePickAtCell(row: Int, col: Int) -> Bool {
        let arm = rowRemovePickArm
        if arm == .none { return false }
        if row < 0 || row >= GameConfig.rows || col < 0 || col >= GameConfig.cols { return false }
        let startI = idx(row, col)
        if board[startI] == 0 { return false }
        let baseRows: Set<Int>
        switch arm {
        case .single:
            baseRows = [row]
        case .band:
            baseRows = baseRowsForRowRemovePickBand(selectedRow: row)
        case .none:
            return false
        }
        let plan = buildExplodingExpandedRowRemovalPlan(baseRows: baseRows)
        rowRemovePickArm = .none
        let now = ProcessInfo.processInfo.systemUptime
        let wallNow = Self.wallNowMs()
        if !zeroSpecialItemRegen {
            switch arm {
            case .single:
                rowRemovePickSingleCooldownUntilWallMs =
                    wallNow + Int64(GameConfig.rowRemovePickSingleCooldownSeconds * Self._cdMsPerSecond)
            case .band:
                rowRemovePickBandCooldownUntilWallMs =
                    wallNow + Int64(GameConfig.rowRemovePickBandCooldownSeconds * Self._cdMsPerSecond)
            case .none:
                break
            }
        }
        lastLockedPiece = nil
        undoRewindSnapshot = nil
        pendingLineClearFromFloodFill = false
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        lineClearAnimStartUptime = now
        lineClearAnimEndUptime =
            now
            + (plan.deferForExplosionAnim
                ? GameConfig.explodingLineClearAnimSeconds : GameConfig.normalLineClearAnimSeconds)
        return true
    }

    private func isUndoLockAnimating(now _: TimeInterval) -> Bool {
        undoSequencePhase != 0
    }

    private func inLevelRampProgress() -> Double {
        if gravityRampUsesGoalProgress && !versusMode {
            let pl = max(0, lines - levelBaselineLines)
            let ps = max(0, score - levelBaselineScore)
            let needL = max(1, GameConfig.levelLineGoal(level: level))
            let needS = max(1, GameConfig.levelScoreGoal(level: level))
            let pL = Double(pl) / Double(needL)
            let pS = Double(ps) / Double(needS)
            return max(0, (pL + pS) / 2)
        }
        let ramp = GameConfig.levelGravityRampDurationMs(level: level, aggression: gravityRampAggression)
        if ramp <= 0 { return 0 }
        return max(0, levelGravityElapsedMs / ramp)
    }

    private func gravityPercentOfInLevelMax() -> Int {
        min(999, max(0, Int(inLevelRampProgress() * 100)))
    }

    private func effectiveGravityMs() -> Double {
        let base = GameConfig.gravityMsWithinLevel(
            level: level,
            rampProgress: inLevelRampProgress(),
            aggression: gravityRampAggression)
        return max(1, base * antiGravIntervalMultiplier)
    }

    private func rollExploding() -> Bool {
        let p = min(100, max(0, explodingPiecePercent))
        if p <= 0 { return false }
        if p >= 100 { return true }
        return explodingRng.nextInt(100) < p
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

    private func settleActivePieceDown() {
        guard let t = currentType else { return }
        while fits(t, currentRotation, currentRow + 1, currentCol) {
            currentRow += 1
        }
    }

    private func computeGhostRow() -> Int {
        guard let type = currentType else { return currentRow }
        if isGameOver { return currentRow }
        var r = currentRow
        while fits(type, currentRotation, r + 1, currentCol) {
            r += 1
        }
        return r
    }

    private func spawn() {
        let t = nextType
        currentPieceExploding = nextExploding
        nextType = nextType2
        nextType2 = nextType3
        nextType3 = bag.next()
        nextExploding = nextExploding2
        nextExploding2 = nextExploding3
        nextExploding3 = rollExploding()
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

    /// 11–20: 4 rows, 3–4 holes/row. 21–30: 8 rows, 5–6 holes. 31–40: 12 rows, 8–9 holes. Dedicated RNG stream.
    private func prefillBottomGarbageForLevelStart() {
        let rowCount: Int
        switch level {
        case 11 ... 20: rowCount = 4
        case 21 ... 30: rowCount = 8
        case 31 ... 40: rowCount = 12
        default: return
        }
        var garbRng = PortableRandom(seed: gameSeed ^ GameConfig.levelStartGarbageRngXor ^ Int64(level))
        for dr in 0 ..< rowCount {
            let r = GameConfig.rows - 1 - dr
            for c in 0 ..< GameConfig.cols {
                let i = idx(r, c)
                board[i] = 1 + garbRng.nextInt(7)
                boardExploding[i] = false
                nextPieceId += 1
                boardPieceId[i] = nextPieceId
            }
            let gapCount: Int
            if level <= 20 {
                gapCount = 3 + garbRng.nextInt(2)
            } else if level <= 30 {
                gapCount = 5 + garbRng.nextInt(2)
            } else {
                gapCount = 8 + garbRng.nextInt(2)
            }
            var cols = Array(0 ..< GameConfig.cols)
            for ci in stride(from: GameConfig.cols - 1, through: 1, by: -1) {
                let j = garbRng.nextInt(ci + 1)
                cols.swapAt(ci, j)
            }
            for k in 0 ..< gapCount {
                let c = cols[k]
                let i = idx(r, c)
                board[i] = 0
                boardPieceId[i] = 0
            }
        }
    }

    func restart(seed: Int64, startLevel: Int = 1) {
        gameSeed = seed
        bag = BagRandomizer(seed: seed)
        explodingRng = PortableRandom(seed: seed ^ GameConfig.explodingRngSeedXor)
        board = [Int](repeating: 0, count: GameConfig.cols * GameConfig.rows)
        boardExploding = [Bool](repeating: false, count: GameConfig.cols * GameConfig.rows)
        boardPieceId = [Int](repeating: 0, count: GameConfig.cols * GameConfig.rows)
        nextPieceId = 0
        antiGravEffectUntilWallMs = 0
        antiGravIntervalMultiplier = 1
        lastLockedPiece = nil
        undoRewindSnapshot = nil
        floodFillPicking = false
        rowRemovePickArm = .none
        abortUndoSequence()
        score = 0
        lines = 0
        level = max(1, startLevel)
        levelBaselineLines = 0
        levelBaselineScore = 0
        levelGravityElapsedMs = 0
        freezeTicksUntilUptime = 0
        isGameOver = false
        isPaused = false
        versusGarbageBatchQueue.removeAll()
        versusGarbagePendingApply = 0
        versusGarbagePendingAck = nil
        versusGarbageAnimStartUptime = 0
        versusGarbageAnimEndUptime = 0
        fallAccumMs = 0
        lockAccumMs = 0
        locking = false
        pendingLineClear = nil
        pendingLineClearIsExplodingVfx = false
        pendingLineClearFromFloodFill = false
        lineClearAnimStartUptime = 0
        lineClearAnimEndUptime = 0
        nextType = bag.next()
        nextType2 = bag.next()
        nextType3 = bag.next()
        nextExploding = rollExploding()
        nextExploding2 = rollExploding()
        nextExploding3 = rollExploding()
        prefillBottomGarbageForLevelStart()
        spawn()
    }

    func togglePause() {
        if !isGameOver { isPaused.toggle() }
    }

    func setPausedDirect(_ paused: Bool) {
        if !isGameOver { isPaused = paused }
    }

    /// Opponent left or match ended remotely — end play without sending eliminated.
    func forceVersusEndByRemote() {
        if !versusMode || isGameOver { return }
        currentType = nil
        pendingLineClear = nil
        pendingLineClearIsExplodingVfx = false
        pendingLineClearFromFloodFill = false
        lineClearAnimStartUptime = 0
        lineClearAnimEndUptime = 0
        locking = false
        fallAccumMs = 0
        lockAccumMs = 0
        isPaused = false
        freezeTicksUntilUptime = 0
        versusGarbageBatchQueue.removeAll()
        versusGarbagePendingApply = 0
        versusGarbagePendingAck = nil
        versusGarbageAnimStartUptime = 0
        versusGarbageAnimEndUptime = 0
        undoRewindSnapshot = nil
        lastLockedPiece = nil
        floodFillPicking = false
        rowRemovePickArm = .none
        abortUndoSequence()
        isGameOver = true
        onSound(.gameOver)
    }

    func applyVersusGarbage(rows rowCount: Int, ackMsgId: Int64? = nil) {
        if rowCount <= 0 || isGameOver || !versusMode { return }
        if !canApplyVersusGarbageNow() {
            versusGarbageBatchQueue.append(VersusGarbageBatch(rows: rowCount, ackMsgId: ackMsgId))
            return
        }
        startVersusGarbageAnimation(rowCount, ackMsgId: ackMsgId)
    }

    private func isVersusGarbageAnimating(now: TimeInterval = ProcessInfo.processInfo.systemUptime) -> Bool {
        versusGarbagePendingApply > 0 && now < versusGarbageAnimEndUptime
    }

    private func startVersusGarbageAnimation(_ rowCount: Int, ackMsgId: Int64?) {
        let now = ProcessInfo.processInfo.systemUptime
        versusGarbagePendingApply = rowCount
        versusGarbagePendingAck = ackMsgId
        versusGarbageAnimStartUptime = now
        versusGarbageAnimEndUptime = now + GameConfig.versusGarbageLineAnimSeconds
    }

    private func canApplyVersusGarbageNow() -> Bool {
        if isGameOver { return false }
        let now = ProcessInfo.processInfo.systemUptime
        if now < freezeTicksUntilUptime { return false }
        if pendingLineClear != nil { return false }
        if versusGarbagePendingApply > 0 { return false }
        if undoSequencePhase != 0 { return false }
        if gameplayPickingBlocksActions() { return false }
        return true
    }

    private func tryFlushVersusGarbageQueue() {
        if versusGarbageBatchQueue.isEmpty || !canApplyVersusGarbageNow() { return }
        let b = versusGarbageBatchQueue.removeFirst()
        startVersusGarbageAnimation(b.rows, ackMsgId: b.ackMsgId)
    }

    private func shiftBoardUpOneRow() {
        for r in 0 ..< GameConfig.rows - 1 {
            for c in 0 ..< GameConfig.cols {
                let from = idx(r + 1, c)
                let to = idx(r, c)
                board[to] = board[from]
                boardExploding[to] = boardExploding[from]
                boardPieceId[to] = boardPieceId[from]
            }
        }
    }

    private func fillVersusGarbageBottomRow(rng: inout PortableRandom) {
        let bottom = GameConfig.rows - 1
        for c in 0 ..< GameConfig.cols {
            let i = idx(bottom, c)
            board[i] = 1 + rng.nextInt(7)
            boardExploding[i] = false
            nextPieceId += 1
            boardPieceId[i] = nextPieceId
        }
        let gapCount = 2 + rng.nextInt(2)
        var cols = Array(0 ..< GameConfig.cols)
        for ci in stride(from: GameConfig.cols - 1, through: 1, by: -1) {
            let j = rng.nextInt(ci + 1)
            cols.swapAt(ci, j)
        }
        for k in 0 ..< gapCount {
            let c = cols[k]
            let i = idx(bottom, c)
            board[i] = 0
            boardPieceId[i] = 0
        }
    }

    private func applyVersusGarbageRowsNow(_ count: Int) {
        if count <= 0 || isGameOver { return }
        var rng = PortableRandom(seed: gameSeed ^ Int64(count) ^ Int64.random(in: .min ... .max))
        for _ in 0 ..< count {
            shiftBoardUpOneRow()
            fillVersusGarbageBottomRow(rng: &rng)
            guard let t = currentType else { continue }
            currentRow -= 1
            if !fits(t, currentRotation, currentRow, currentCol) {
                isGameOver = true
                onSound(.gameOver)
                return
            }
        }
    }

    func tick(deltaMs: Double) {
        if isGameOver { return }
        tryFlushVersusGarbageQueue()
        let now = ProcessInfo.processInfo.systemUptime
        if versusGarbagePendingApply > 0, now >= versusGarbageAnimEndUptime {
            let n = versusGarbagePendingApply
            let ack = versusGarbagePendingAck
            versusGarbagePendingApply = 0
            versusGarbagePendingAck = nil
            versusGarbageAnimStartUptime = 0
            versusGarbageAnimEndUptime = 0
            applyVersusGarbageRowsNow(n)
            onVersusGarbageCommitted?(ack)
            tryFlushVersusGarbageQueue()
        }
        if isPaused { return }
        if undoSequencePhase == 0 {
            if Self.wallNowMs() >= antiGravEffectUntilWallMs {
                antiGravIntervalMultiplier = 1
            }
        }
        if undoSequencePhase != 0 {
            advanceUndoSequenceIfDue(now: now)
            return
        }
        if gameplayPickingBlocksActions() { return }
        if now < freezeTicksUntilUptime { return }
        if pendingLineClear != nil {
            if now >= lineClearAnimEndUptime {
                finalizePendingLineClear()
            }
            return
        }
        if isVersusGarbageAnimating(now: now) { return }
        guard let type = currentType else { return }
        if !gravityRampUsesGoalProgress {
            levelGravityElapsedMs += deltaMs
        }
        if locking {
            lockAccumMs += deltaMs
            if lockAccumMs >= GameConfig.lockDelayMs {
                merge()
            }
            return
        }
        fallAccumMs += deltaMs
        let g = effectiveGravityMs()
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
        if pendingLineClear != nil { return false }
        if isVersusGarbageAnimating() { return false }
        if gameplayPickingBlocksActions() { return false }
        if isUndoLockAnimating(now: ProcessInfo.processInfo.systemUptime) { return false }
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
        if pendingLineClear != nil { return false }
        if isVersusGarbageAnimating() { return false }
        if gameplayPickingBlocksActions() { return false }
        if isUndoLockAnimating(now: ProcessInfo.processInfo.systemUptime) { return false }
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
        if pendingLineClear != nil { return false }
        if isVersusGarbageAnimating() { return false }
        if gameplayPickingBlocksActions() { return false }
        if isUndoLockAnimating(now: ProcessInfo.processInfo.systemUptime) { return false }
        guard let type = currentType else { return false }
        if fits(type, currentRotation, currentRow + 1, currentCol) {
            currentRow += 1
            score += 1
            resetLockOnMove()
            onSound(.drop)
            _ = tryAdvanceLevelIfReady()
            return true
        }
        return false
    }

    @discardableResult
    func rotateCw() -> Bool {
        if isGameOver || isPaused { return false }
        if pendingLineClear != nil { return false }
        if isVersusGarbageAnimating() { return false }
        if gameplayPickingBlocksActions() { return false }
        if isUndoLockAnimating(now: ProcessInfo.processInfo.systemUptime) { return false }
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
        if pendingLineClear != nil { return }
        if isVersusGarbageAnimating() { return }
        if gameplayPickingBlocksActions() { return }
        if isUndoLockAnimating(now: ProcessInfo.processInfo.systemUptime) { return }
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

    /// Returns true if level advanced (board cleared and new piece spawned; caller must not spawn again).
    private func tryAdvanceLevelIfReady() -> Bool {
        if isGameOver { return false }
        if versusMode { return false }
        var advancedAny = false
        while true {
            let needL = GameConfig.levelLineGoal(level: level)
            let needS = GameConfig.levelScoreGoal(level: level)
            let pl = lines - levelBaselineLines
            let ps = score - levelBaselineScore
            if pl >= needL, ps >= needS {
                level += 1
                levelBaselineLines = lines
                levelBaselineScore = score
                advancedAny = true
            } else {
                break
            }
        }
        if !advancedAny { return false }
        levelGravityElapsedMs = 0
        board = [Int](repeating: 0, count: GameConfig.cols * GameConfig.rows)
        boardExploding = [Bool](repeating: false, count: GameConfig.cols * GameConfig.rows)
        boardPieceId = [Int](repeating: 0, count: GameConfig.cols * GameConfig.rows)
        nextPieceId = 0
        lastLockedPiece = nil
        undoRewindSnapshot = nil
        floodFillPicking = false
        rowRemovePickArm = .none
        abortUndoSequence()
        antiGravEffectUntilWallMs = 0
        antiGravIntervalMultiplier = 1
        pendingLineClear = nil
        pendingLineClearIsExplodingVfx = false
        pendingLineClearFromFloodFill = false
        lineClearAnimStartUptime = 0
        lineClearAnimEndUptime = 0
        locking = false
        lockAccumMs = 0
        fallAccumMs = 0
        freezeTicksUntilUptime = ProcessInfo.processInfo.systemUptime + GameConfig.levelCelebrationSeconds
        onSound(.levelUp)
        prefillBottomGarbageForLevelStart()
        spawn()
        return true
    }

    private func merge() {
        guard let type = currentType else { return }
        let markExploding = currentPieceExploding
        nextPieceId += 1
        let pieceId = nextPieceId
        var cellsPlaced: [(Int, Int)] = []
        for (dr, dc) in PieceShapes.cells(type, rotation: currentRotation) {
            let r = currentRow + dr
            let c = currentCol + dc
            if r >= 0 && r < GameConfig.rows && c >= 0 && c < GameConfig.cols {
                let i = idx(r, c)
                board[i] = type.rawValue
                boardExploding[i] = markExploding
                boardPieceId[i] = pieceId
                cellsPlaced.append((r, c))
            }
        }
        onSound(.lock)
        guard let plan = computeLineClearPlan() else {
            undoRewindSnapshot = UndoRewindSnapshot(
                pieceType: type,
                pieceExploding: markExploding,
                nextType: nextType,
                nextType2: nextType2,
                nextType3: nextType3,
                nextExploding: nextExploding,
                nextExploding2: nextExploding2,
                nextExploding3: nextExploding3
            )
            lastLockedPiece = LastLockedPiece(pieceId: pieceId, cells: cellsPlaced)
            if !tryAdvanceLevelIfReady() {
                spawn()
            }
            return
        }
        lastLockedPiece = nil
        undoRewindSnapshot = nil
        pendingLineClearFromFloodFill = false
        pendingLineClear = plan
        pendingLineClearIsExplodingVfx = plan.deferForExplosionAnim
        currentType = nil
        locking = false
        lockAccumMs = 0
        fallAccumMs = 0
        let t = ProcessInfo.processInfo.systemUptime
        lineClearAnimStartUptime = t
        lineClearAnimEndUptime =
            t
            + (plan.deferForExplosionAnim
                ? GameConfig.explodingLineClearAnimSeconds : GameConfig.normalLineClearAnimSeconds)
    }

    private func applyLineClear(_ plan: LineClearPlan) {
        removeRows(plan.rowsToRemove)
        if plan.countsTowardStats {
            score += plan.lineScore
            lines += plan.clearedCount
        }
    }

    private func finalizePendingLineClear() {
        guard let plan = pendingLineClear else { return }
        let fromFlood = pendingLineClearFromFloodFill
        lastLockedPiece = nil
        undoRewindSnapshot = nil
        pendingLineClear = nil
        pendingLineClearIsExplodingVfx = false
        pendingLineClearFromFloodFill = false
        lineClearAnimStartUptime = 0
        lineClearAnimEndUptime = 0
        applyLineClear(plan)
        if versusMode && plan.countsTowardStats && plan.clearedCount >= 2 {
            onVersusAttackLines?(plan.clearedCount)
        }
        settleActivePieceDown()
        if !plan.countsTowardStats {
            onSound(.rowStrip)
        } else if plan.fullRowCount == 4 {
            onSound(.tetris)
        } else {
            onSound(.lineClear)
        }
        if tryAdvanceLevelIfReady() {
            tryFlushVersusGarbageQueue()
            return
        }
        if fromFlood {
            if let next = computeLineClearPlan() {
                pendingLineClear = next
                pendingLineClearIsExplodingVfx = next.deferForExplosionAnim
                pendingLineClearFromFloodFill = true
                let t = ProcessInfo.processInfo.systemUptime
                lineClearAnimStartUptime = t
                lineClearAnimEndUptime =
                    t
                    + (next.deferForExplosionAnim
                        ? GameConfig.explodingLineClearAnimSeconds : GameConfig.normalLineClearAnimSeconds)
            }
            tryFlushVersusGarbageQueue()
            return
        }
        if !plan.countsTowardStats {
            if let t = currentType, !fits(t, currentRotation, currentRow, currentCol) {
                isGameOver = true
                onSound(.gameOver)
            }
            tryFlushVersusGarbageQueue()
            return
        }
        spawn()
        tryFlushVersusGarbageQueue()
    }

    private func countFullRows() -> Int {
        var n = 0
        for r in 0 ..< GameConfig.rows {
            var full = true
            for c in 0 ..< GameConfig.cols {
                if board[idx(r, c)] == 0 {
                    full = false
                    break
                }
            }
            if full { n += 1 }
        }
        return n
    }

    private func computeLineClearPlan() -> LineClearPlan? {
        var fullRows: [Int] = []
        for r in 0 ..< GameConfig.rows {
            var full = true
            for c in 0 ..< GameConfig.cols {
                if board[idx(r, c)] == 0 {
                    full = false
                    break
                }
            }
            if full { fullRows.append(r) }
        }
        if fullRows.isEmpty { return nil }
        var pieceIdsToExpand = Set<Int>()
        for r in fullRows {
            for c in 0 ..< GameConfig.cols {
                let i = idx(r, c)
                if boardExploding[i] {
                    let pid = boardPieceId[i]
                    if pid != 0 { pieceIdsToExpand.insert(pid) }
                }
            }
        }
        var rowsToRemove = Set(fullRows)
        if !pieceIdsToExpand.isEmpty {
            for r in 0 ..< GameConfig.rows {
                for c in 0 ..< GameConfig.cols {
                    if pieceIdsToExpand.contains(boardPieceId[idx(r, c)]) {
                        rowsToRemove.insert(r)
                        break
                    }
                }
            }
        }
        let cleared = rowsToRemove.count
        let lineScore: Int
        switch cleared {
        case 1: lineScore = 100 * level
        case 2: lineScore = 300 * level
        case 3: lineScore = 500 * level
        default: lineScore = 800 * level
        }
        return LineClearPlan(
            rowsToRemove: rowsToRemove,
            clearedCount: cleared,
            lineScore: lineScore,
            fullRowCount: fullRows.count,
            deferForExplosionAnim: !pieceIdsToExpand.isEmpty,
            countsTowardStats: true
        )
    }

    private func removeRows(_ rows: Set<Int>) {
        if rows.isEmpty { return }
        var dest = GameConfig.rows - 1
        for src in stride(from: GameConfig.rows - 1, through: 0, by: -1) {
            if !rows.contains(src) {
                if src != dest {
                    for c in 0 ..< GameConfig.cols {
                        let isrc = idx(src, c)
                        let idst = idx(dest, c)
                        board[idst] = board[isrc]
                        boardExploding[idst] = boardExploding[isrc]
                        boardPieceId[idst] = boardPieceId[isrc]
                    }
                }
                dest -= 1
            }
        }
        while dest >= 0 {
            for c in 0 ..< GameConfig.cols {
                let i = idx(dest, c)
                board[i] = 0
                boardExploding[i] = false
                boardPieceId[i] = 0
            }
            dest -= 1
        }
    }

    func snapshot() -> GameViewState {
        let now = ProcessInfo.processInfo.systemUptime
        let animRows: [Int]
        let animProgress: Float
        let animIsExploding: Bool
        if let pending = pendingLineClear {
            animRows = Array(pending.rowsToRemove).sorted()
            let duration = max(lineClearAnimEndUptime - lineClearAnimStartUptime, 0.001)
            animProgress = Float(min(1, max(0, (now - lineClearAnimStartUptime) / duration)))
            animIsExploding = pendingLineClearIsExplodingVfx
        } else if versusGarbagePendingApply > 0 {
            let rc = versusGarbagePendingApply
            animRows = (0 ..< rc).map { GameConfig.rows - rc + $0 }
            let garbDur = max(versusGarbageAnimEndUptime - versusGarbageAnimStartUptime, 0.001)
            animProgress = Float(min(1, max(0, (now - versusGarbageAnimStartUptime) / garbDur)))
            animIsExploding = false
        } else {
            animRows = []
            animProgress = 0
            animIsExploding = false
        }
        let wallNowMs = Self.wallNowMs()
        let antiRemainingMs = max(0, antiGravEffectUntilWallMs - wallNowMs)
        let antiRemaining = TimeInterval(antiRemainingMs) / 1000
        let antiActive = antiRemaining > 0 && antiGravIntervalMultiplier > 1.01
        let cdRemWall: (Int64) -> TimeInterval = { untilWallMs in
            if zeroSpecialItemRegen { return 0 }
            let ms = max(0, untilWallMs - wallNowMs)
            return TimeInterval(ms) / 1000
        }
        let slots: [SpecialItemSlotState] =
            specialItemsMode
            ? [
                SpecialItemSlotState(
                    kind: .antiGravityLight,
                    cooldownRemaining: cdRemWall(antiGravLightCooldownUntilWallMs)
                ),
                SpecialItemSlotState(
                    kind: .antiGravityHeavy,
                    cooldownRemaining: cdRemWall(antiGravHeavyCooldownUntilWallMs)
                ),
                SpecialItemSlotState(
                    kind: .undoLastLock,
                    cooldownRemaining: cdRemWall(undoLastLockCooldownUntilWallMs)
                ),
                SpecialItemSlotState(
                    kind: .floodFill,
                    cooldownRemaining: cdRemWall(floodFillCooldownUntilWallMs)
                ),
                SpecialItemSlotState(
                    kind: .removeBottom1Row,
                    cooldownRemaining: cdRemWall(bottomStrip1CooldownUntilWallMs)
                ),
                SpecialItemSlotState(
                    kind: .removeBottom4Rows,
                    cooldownRemaining: cdRemWall(bottomStrip4CooldownUntilWallMs)
                ),
                SpecialItemSlotState(
                    kind: .rowRemovePickSingle,
                    cooldownRemaining: cdRemWall(rowRemovePickSingleCooldownUntilWallMs)
                ),
                SpecialItemSlotState(
                    kind: .rowRemovePickBand,
                    cooldownRemaining: cdRemWall(rowRemovePickBandCooldownUntilWallMs)
                ),
            ]
            : []
        let usPhase = undoSequencePhase
        let usDur = max(undoPhaseDurationSeconds(usPhase), 0.001)
        let usProgress: Float =
            usPhase == 0
            ? 0
            : Float(min(1, max(0, (now - undoPhaseStartUptime) / usDur)))
        let usLockedOverlay: [UndoLastLockAnimCell] =
            usPhase == 2 ? (undoPlaybackSave?.lockedCells ?? []) : []
        let usRewindType: TetrominoType? = usPhase == 3 ? undoRewindSnapshot?.pieceType : nil
        let usRewindExpl = usPhase == 3 && undoRewindSnapshot?.pieceExploding == true
        let undoAvail =
            lastLockedPiece != nil && undoRewindSnapshot != nil && usPhase == 0
            && pendingLineClear == nil && versusGarbagePendingApply == 0
        return GameViewState(
            board: board,
            boardExploding: boardExploding,
            currentType: currentType,
            currentPieceExploding: currentPieceExploding,
            currentRotation: currentRotation,
            currentRow: currentRow,
            currentCol: currentCol,
            upcomingThree: [nextType, nextType2, nextType3],
            upcomingThreeExploding: [nextExploding, nextExploding2, nextExploding3],
            score: score,
            lines: lines,
            level: level,
            levelProgressLines: lines - levelBaselineLines,
            levelGoalLines: GameConfig.levelLineGoal(level: level),
            levelProgressScore: score - levelBaselineScore,
            levelGoalScore: GameConfig.levelScoreGoal(level: level),
            gravityPercentOfInLevelMax: gravityPercentOfInLevelMax(),
            celebrationActive: now < freezeTicksUntilUptime,
            isGameOver: isGameOver,
            isPaused: isPaused,
            lineClearAnimationRows: animRows,
            lineClearAnimationProgress: animProgress,
            lineClearAnimationIsExploding: animIsExploding,
            ghostRow: computeGhostRow(),
            specialItemsEnabled: specialItemsMode,
            specialItemSlots: slots,
            antiGravEffectActive: antiActive,
            antiGravEffectRemaining: antiRemaining,
            undoLastLockAvailable: undoAvail,
            undoSequencePhase: usPhase,
            undoSequenceProgress: usProgress,
            undoSequenceLockedOverlay: usLockedOverlay,
            undoSequenceRewindPieceType: usRewindType,
            undoSequenceRewindPieceExploding: usRewindExpl,
            floodFillPickingActive: floodFillPicking,
            rowRemovePickSingleArmed: rowRemovePickArm == .single,
            rowRemovePickBandArmed: rowRemovePickArm == .band
        )
    }

    func applySpecialItemCooldownDeadlines(_ d: SpecialItemCooldownDeadlines) {
        antiGravLightCooldownUntilWallMs = d.antiGravLightCooldownUntilWallMs
        antiGravHeavyCooldownUntilWallMs = d.antiGravHeavyCooldownUntilWallMs
        antiGravEffectUntilWallMs = d.antiGravEffectUntilWallMs
        undoLastLockCooldownUntilWallMs = d.undoLastLockCooldownUntilWallMs
        floodFillCooldownUntilWallMs = d.floodFillCooldownUntilWallMs
        rowRemovePickSingleCooldownUntilWallMs = d.rowRemovePickSingleCooldownUntilWallMs
        rowRemovePickBandCooldownUntilWallMs = d.rowRemovePickBandCooldownUntilWallMs
        bottomStrip1CooldownUntilWallMs = d.bottomStrip1CooldownUntilWallMs
        bottomStrip4CooldownUntilWallMs = d.bottomStrip4CooldownUntilWallMs
        boardClearCooldownUntilWallMs = d.boardClearCooldownUntilWallMs
    }

    func exportSpecialItemCooldownDeadlines() -> SpecialItemCooldownDeadlines {
        SpecialItemCooldownDeadlines(
            antiGravLightCooldownUntilWallMs: antiGravLightCooldownUntilWallMs,
            antiGravHeavyCooldownUntilWallMs: antiGravHeavyCooldownUntilWallMs,
            antiGravEffectUntilWallMs: antiGravEffectUntilWallMs,
            undoLastLockCooldownUntilWallMs: undoLastLockCooldownUntilWallMs,
            floodFillCooldownUntilWallMs: floodFillCooldownUntilWallMs,
            rowRemovePickSingleCooldownUntilWallMs: rowRemovePickSingleCooldownUntilWallMs,
            rowRemovePickBandCooldownUntilWallMs: rowRemovePickBandCooldownUntilWallMs,
            bottomStrip1CooldownUntilWallMs: bottomStrip1CooldownUntilWallMs,
            bottomStrip4CooldownUntilWallMs: bottomStrip4CooldownUntilWallMs,
            boardClearCooldownUntilWallMs: boardClearCooldownUntilWallMs,
        )
    }
}
