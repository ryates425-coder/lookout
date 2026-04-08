import SwiftUI

private func blockColor(_ id: Int) -> Color {
    switch id {
    case TetrominoType.I.rawValue: return Color(red: 0, green: 1, blue: 1)
    case TetrominoType.O.rawValue: return Color(red: 1, green: 1, blue: 0)
    case TetrominoType.T.rawValue: return Color(red: 0.63, green: 0.13, blue: 0.94)
    case TetrominoType.S.rawValue: return Color(red: 0, green: 1, blue: 0)
    case TetrominoType.Z.rawValue: return Color(red: 1, green: 0, blue: 0)
    case TetrominoType.J.rawValue: return Color(red: 0, green: 0, blue: 1)
    case TetrominoType.L.rawValue: return Color(red: 1, green: 0.65, blue: 0)
    default: return Color(red: 0.33, green: 0.43, blue: 0.47)
    }
}

private let explodingEdgeColor = Color(red: 1, green: 0.96, blue: 0.62)

private func exteriorEmptyMask(_ board: [Int]) -> [Bool] {
    let rows = GameConfig.rows
    let cols = GameConfig.cols
    func idx(_ r: Int, _ c: Int) -> Int { r * cols + c }
    var exterior = [Bool](repeating: false, count: rows * cols)
    var queue: [(Int, Int)] = []
    var head = 0
    for c in 0 ..< cols {
        let i = idx(0, c)
        guard i < board.count, board[i] == 0, !exterior[i] else { continue }
        exterior[i] = true
        queue.append((0, c))
    }
    while head < queue.count {
        let (r, c) = queue[head]
        head += 1
        for (nr, nc) in [(r - 1, c), (r + 1, c), (r, c - 1), (r, c + 1)] {
            if nr < 0 || nr >= rows || nc < 0 || nc >= cols { continue }
            let ni = idx(nr, nc)
            guard ni < board.count, board[ni] == 0, !exterior[ni] else { continue }
            exterior[ni] = true
            queue.append((nr, nc))
        }
    }
    return exterior
}

/// Encapsulated empty cells only; -1 = occupied or open to row 0.
private func encapsulatedEmptyRegionLabels(_ board: [Int]) -> [Int] {
    let exterior = exteriorEmptyMask(board)
    let rows = GameConfig.rows
    let cols = GameConfig.cols
    func idx(_ r: Int, _ c: Int) -> Int { r * cols + c }
    var labels = [Int](repeating: -1, count: rows * cols)
    var nextRegion = 0
    var queue: [(Int, Int)] = []
    var qh = 0
    for r in 0 ..< rows {
        for c in 0 ..< cols {
            let i = idx(r, c)
            guard i < board.count, board[i] == 0, !exterior[i], labels[i] == -1 else { continue }
            let rid = nextRegion
            nextRegion += 1
            queue.removeAll(keepingCapacity: true)
            qh = 0
            queue.append((r, c))
            labels[i] = rid
            while qh < queue.count {
                let (cr, cc) = queue[qh]
                qh += 1
                for (nr, nc) in [(cr - 1, cc), (cr + 1, cc), (cr, cc - 1), (cr, cc + 1)] {
                    if nr < 0 || nr >= rows || nc < 0 || nc >= cols { continue }
                    let ni = idx(nr, nc)
                    guard ni < board.count, board[ni] == 0, !exterior[ni], labels[ni] == -1 else { continue }
                    labels[ni] = rid
                    queue.append((nr, nc))
                }
            }
        }
    }
    return labels
}

private func floodRegionColor(_ regionId: Int) -> Color {
    let palette: [Color] = [
        Color(red: 0.15, green: 0.78, blue: 0.85),
        Color(red: 0.49, green: 0.34, blue: 0.76),
        Color(red: 1, green: 0.72, blue: 0.31),
        Color(red: 0.4, green: 0.73, blue: 0.42),
        Color(red: 0.26, green: 0.65, blue: 0.96),
        Color(red: 0.93, green: 0.25, blue: 0.48),
    ]
    return palette[regionId % palette.count]
}

struct TetrisBoardView: View {
    let state: GameViewState
    var showGhostPiece: Bool = false

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { timeline in
            let t = timeline.date.timeIntervalSinceReferenceDate
            let pulse = CGFloat(0.5 + 0.5 * sin(t * 2 * .pi / 0.52))
            GeometryReader { geo in
                let cols = CGFloat(GameConfig.cols)
                let vr = CGFloat(GameConfig.visibleRows)
                let cell = min(geo.size.width / cols, geo.size.height / vr)
                let bw = cell * cols
                let bh = cell * vr
                Canvas { cctx, size in
                    let cell = min(size.width / cols, size.height / vr)
                    let bw = cell * cols
                    let bh = cell * vr
                    let ox = (size.width - bw) / 2
                    let oy = (size.height - bh) / 2
                    cctx.fill(
                        Path(roundedRect: CGRect(x: ox, y: oy, width: bw, height: bh), cornerRadius: 6),
                        with: .color(Color(red: 0.05, green: 0.07, blue: 0.09)))
                    if state.floodFillPickingActive {
                        let regionOf = encapsulatedEmptyRegionLabels(state.board)
                        let glow = 0.2 + 0.1 * Double(pulse)
                        for br in GameConfig.hiddenRows ..< GameConfig.rows {
                            for col in 0 ..< GameConfig.cols {
                                let i = br * GameConfig.cols + col
                                if i >= state.board.count || state.board[i] != 0 { continue }
                                let rid = regionOf[i]
                                if rid < 0 { continue }
                                let vbr = br - GameConfig.hiddenRows
                                let x = ox + CGFloat(col) * cell
                                let y = oy + CGFloat(vbr) * cell
                                let pad = cell * 0.08
                                let rect = CGRect(x: x + pad, y: y + pad, width: cell - 2 * pad, height: cell - 2 * pad)
                                let path = Path(roundedRect: rect, cornerRadius: 3)
                                let base = floodRegionColor(rid)
                                cctx.fill(path, with: .color(base.opacity(glow)))
                                cctx.stroke(
                                    path,
                                    with: .color(base.opacity(0.5 + 0.15 * Double(pulse))),
                                    lineWidth: max(1.5, cell * 0.06))
                            }
                        }
                    }
                    if state.rowRemovePickSingleArmed || state.rowRemovePickBandArmed {
                        let glow = 0.12 + 0.12 * Double(pulse)
                        let strokeA = 0.38 + 0.2 * Double(pulse)
                        for br in GameConfig.hiddenRows ..< GameConfig.rows {
                            for col in 0 ..< GameConfig.cols {
                                let i = br * GameConfig.cols + col
                                if i >= state.board.count || state.board[i] == 0 { continue }
                                let vbr = br - GameConfig.hiddenRows
                                let x = ox + CGFloat(col) * cell
                                let y = oy + CGFloat(vbr) * cell
                                let pad = cell * 0.08
                                let rect = CGRect(x: x + pad, y: y + pad, width: cell - 2 * pad, height: cell - 2 * pad)
                                let path = Path(roundedRect: rect, cornerRadius: 3)
                                cctx.fill(path, with: .color(Color(red: 1, green: 0.72, blue: 0.31).opacity(glow)))
                                cctx.stroke(
                                    path,
                                    with: .color(Color.white.opacity(strokeA)),
                                    lineWidth: max(1.5, cell * 0.06))
                            }
                        }
                    }
                    let clearAnimRows = Set(state.lineClearAnimationRows)
                    let clearProgress = CGFloat(state.lineClearAnimationProgress)
                    let clearIsExploding = state.lineClearAnimationIsExploding
                    func drawCell(_ br: Int, _ bc: Int, _ col: Color, exploding: Bool, yShift: CGFloat = 0) {
                        if br < GameConfig.hiddenRows { return }
                        let vbr = br - GameConfig.hiddenRows
                        let inClearAnim = clearAnimRows.contains(br) && clearProgress > 0
                        let inExplodingClearAnim = inClearAnim && clearIsExploding
                        let inNormalClearAnim = inClearAnim && !clearIsExploding
                        let shakeX: CGFloat =
                            inExplodingClearAnim
                            ? CGFloat(sin(Double(clearProgress * 30 + CGFloat(br + bc)) * .pi)) * cell * 0.085
                                * clearProgress
                            : 0
                        let x = ox + CGFloat(bc) * cell + shakeX
                        let y = oy + CGFloat(vbr) * cell + yShift
                        let pad = cell * 0.08
                        let rect = CGRect(x: x + pad, y: y + pad, width: cell - 2 * pad, height: cell - 2 * pad)
                        let path = Path(roundedRect: rect, cornerRadius: 3)
                        let fillCol =
                            inExplodingClearAnim
                            ? col.opacity(Double(max(0.28, 1 - clearProgress * 0.55)))
                            : col
                        cctx.fill(path, with: .color(fillCol))
                        if inNormalClearAnim {
                            let flash = 0.45 + 0.55 * sin(Double(clearProgress * 9 * .pi))
                            let brighten = min(0.55, Double(clearProgress) * flash * 0.52)
                            cctx.fill(path, with: .color(Color.white.opacity(brighten)))
                            let gloss =
                                min(
                                    0.78,
                                    max(
                                        0.15,
                                        (0.38 + 0.5 * sin(Double(clearProgress * 14 * .pi)))
                                            * Double(clearProgress) * 0.72))
                            cctx.fill(path, with: .color(Color.white.opacity(gloss)))
                            let rim = (0.42 + 0.48 * sin(Double(clearProgress * 11 * .pi))) * Double(clearProgress)
                            cctx.stroke(
                                path,
                                with: .color(Color(red: 0.75, green: 0.95, blue: 1).opacity(rim * 0.62)),
                                lineWidth: max(2, cell * 0.075))
                        }
                        if exploding {
                            let a = 0.42 + 0.58 * Double(pulse)
                            let lw = max(2, cell * 0.11)
                            cctx.stroke(path, with: .color(explodingEdgeColor.opacity(a)), lineWidth: lw)
                        }
                    }
                    func drawGhostCell(_ br: Int, _ bc: Int, _ base: Color, exploding: Bool, yShift: CGFloat = 0) {
                        if br < GameConfig.hiddenRows { return }
                        let vbr = br - GameConfig.hiddenRows
                        let x = ox + CGFloat(bc) * cell
                        let y = oy + CGFloat(vbr) * cell + yShift
                        let pad = cell * 0.08
                        let rect = CGRect(x: x + pad, y: y + pad, width: cell - 2 * pad, height: cell - 2 * pad)
                        let path = Path(roundedRect: rect, cornerRadius: 3)
                        let lw = max(1.5, cell * 0.07)
                        cctx.fill(path, with: .color(base.opacity(0.22)))
                        let strokeA = exploding ? 0.35 + 0.45 * Double(pulse) : 0.72
                        cctx.stroke(path, with: .color(base.opacity(strokeA)), lineWidth: lw)
                    }
                    for r in 0 ..< GameConfig.rows {
                        for col in 0 ..< GameConfig.cols {
                            let id = state.board[r * GameConfig.cols + col]
                            if id != 0 {
                                let idx = r * GameConfig.cols + col
                                let ex =
                                    idx < state.boardExploding.count && state.boardExploding[idx]
                                drawCell(r, col, blockColor(id), exploding: ex)
                            }
                        }
                    }
                    let usp = state.undoSequencePhase
                    let prog = CGFloat(state.undoSequenceProgress)
                    let exitLiftPx = prog * CGFloat(GameConfig.undoSeqExitRowUnits) * cell
                    let lockedOverlay = state.undoSequenceLockedOverlay
                    if usp == 2 {
                        for ac in lockedOverlay {
                            drawCell(
                                ac.row, ac.col, blockColor(ac.typeId),
                                exploding: ac.exploding, yShift: -exitLiftPx)
                        }
                    }
                    if usp == 3, let rt = state.undoSequenceRewindPieceType {
                        let enterLiftPx = (1 - prog) * CGFloat(GameConfig.undoSeqEnterLiftRows) * cell
                        let base = blockColor(rt.rawValue)
                        let cx = state.undoSequenceRewindPieceExploding
                        for (dr, dc) in PieceShapes.cells(rt, rotation: 0) {
                            let r = dr
                            let c = 3 + dc
                            drawCell(
                                r, c, base.opacity(0.9),
                                exploding: cx, yShift: -enterLiftPx)
                        }
                    }
                    if clearProgress > 0, !clearAnimRows.isEmpty {
                        if clearIsExploding {
                            let flashAlpha =
                                (0.38 + 0.42 * sin(Double(clearProgress * 11 * .pi)))
                                * Double(0.35 + 0.65 * clearProgress)
                            let fa = max(0.12, min(0.8, flashAlpha))
                            for br in clearAnimRows {
                                if br < GameConfig.hiddenRows { continue }
                                let vbr = br - GameConfig.hiddenRows
                                let ry = oy + CGFloat(vbr) * cell
                                cctx.fill(
                                    Path(
                                        roundedRect: CGRect(x: ox, y: ry, width: bw, height: cell),
                                        cornerRadius: 5),
                                    with: .color(Color(red: 1, green: 0.38, blue: 0.1).opacity(fa * 0.45)))
                                cctx.stroke(
                                    Path(
                                        roundedRect: CGRect(x: ox, y: ry, width: bw, height: cell),
                                        cornerRadius: 5),
                                    with: .color(Color(red: 1, green: 0.92, blue: 0.75).opacity(fa * 0.55)),
                                    lineWidth: max(2, cell * 0.05))
                            }
                        } else {
                            let band =
                                (0.42 + 0.58 * sin(Double(clearProgress * 11 * .pi)))
                                * Double(0.55 + 0.55 * clearProgress)
                            let ba = max(0.25, min(0.92, band))
                            for br in clearAnimRows {
                                if br < GameConfig.hiddenRows { continue }
                                let vbr = br - GameConfig.hiddenRows
                                let ry = oy + CGFloat(vbr) * cell
                                let row = CGRect(x: ox, y: ry, width: bw, height: cell)
                                cctx.fill(
                                    Path(roundedRect: row, cornerRadius: 5),
                                    with: .color(Color(red: 0.72, green: 0.88, blue: 1).opacity(ba * 0.62)))
                                cctx.fill(
                                    Path(roundedRect: row, cornerRadius: 5),
                                    with: .color(Color(red: 0.4, green: 0.75, blue: 1).opacity(ba * 0.35)))
                                cctx.stroke(
                                    Path(roundedRect: row, cornerRadius: 5),
                                    with: .color(Color.white.opacity(ba * 0.58)),
                                    lineWidth: max(2.2, cell * 0.065))
                            }
                        }
                    }
                    if let ct = state.currentType, !state.isGameOver {
                        let base = blockColor(ct.rawValue)
                        let cx = state.currentPieceExploding
                        let undoSeqY: CGFloat = usp == 1 ? -exitLiftPx : 0
                        let showGhost = showGhostPiece && usp == 0
                        if showGhost, state.ghostRow != state.currentRow {
                            for (dr, dc) in PieceShapes.cells(ct, rotation: state.currentRotation) {
                                let r = state.ghostRow + dr
                                let c = state.currentCol + dc
                                drawGhostCell(r, c, base, exploding: cx, yShift: undoSeqY)
                            }
                        }
                        for (dr, dc) in PieceShapes.cells(ct, rotation: state.currentRotation) {
                            let r = state.currentRow + dr
                            let c = state.currentCol + dc
                            drawCell(
                                r, c, base.opacity(0.9), exploding: cx, yShift: undoSeqY)
                        }
                    }
                }
                .frame(width: bw, height: bh)
                .frame(width: geo.size.width, height: geo.size.height, alignment: .bottom)
            }
        }
    }
}
