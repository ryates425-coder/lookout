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

struct TetrisBoardView: View {
    let state: GameViewState

    var body: some View {
        GeometryReader { geo in
            let cols = CGFloat(GameConfig.cols)
            let vr = CGFloat(GameConfig.visibleRows)
            let cell = min(geo.size.width / cols, geo.size.height / vr)
            let bw = cell * cols
            let bh = cell * vr
            let ox = (geo.size.width - bw) / 2
            let oy = (geo.size.height - bh) / 2
            Canvas { cctx, _ in
                cctx.fill(
                    Path(roundedRect: CGRect(x: ox, y: oy, width: bw, height: bh), cornerRadius: 6),
                    with: .color(Color(red: 0.05, green: 0.07, blue: 0.09)))
                func drawCell(_ br: Int, _ bc: Int, _ col: Color) {
                    if br < GameConfig.hiddenRows { return }
                    let vbr = br - GameConfig.hiddenRows
                    let x = ox + CGFloat(bc) * cell
                    let y = oy + CGFloat(vbr) * cell
                    let pad = cell * 0.08
                    cctx.fill(
                        Path(roundedRect: CGRect(x: x + pad, y: y + pad, width: cell - 2 * pad, height: cell - 2 * pad), cornerRadius: 3),
                        with: .color(col))
                }
                for r in 0 ..< GameConfig.rows {
                    for col in 0 ..< GameConfig.cols {
                        let id = state.board[r * GameConfig.cols + col]
                        if id != 0 { drawCell(r, col, blockColor(id)) }
                    }
                }
                if let ct = state.currentType, !state.isGameOver {
                    for (dr, dc) in PieceShapes.cells(ct, rotation: state.currentRotation) {
                        let r = state.currentRow + dr
                        let c = state.currentCol + dc
                        drawCell(r, c, blockColor(ct.rawValue).opacity(0.9))
                    }
                }
            }
        }
        .aspectRatio(CGFloat(GameConfig.cols) / CGFloat(GameConfig.visibleRows), contentMode: .fit)
    }
}
