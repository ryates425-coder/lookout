import SwiftUI

private func previewColor(_ id: Int) -> Color {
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

private let miniExplodingEdge = Color(red: 1, green: 0.96, blue: 0.62)

struct NextPiecesPreview: View {
    let upcoming: [TetrominoType]
    var upcomingExploding: [Bool] = []

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { timeline in
            let t = timeline.date.timeIntervalSinceReferenceDate
            let pulse = CGFloat(0.5 + 0.5 * sin(t * 2 * .pi / 0.52))
            HStack(spacing: 10) {
                Text("Next")
                    .font(.subheadline.weight(.semibold))
                ForEach(Array(upcoming.prefix(3).enumerated()), id: \.offset) { i, type in
                    let ex = i < upcomingExploding.count && upcomingExploding[i]
                    MiniPiecePreview(type: type, exploding: ex, pulse: pulse)
                }
            }
            .padding(.vertical, 4)
        }
    }
}

private struct MiniPiecePreview: View {
    let type: TetrominoType
    let exploding: Bool
    let pulse: CGFloat

    var body: some View {
        let cells = PieceShapes.cells(type, rotation: 0)
        Canvas { ctx, size in
            guard !cells.isEmpty else { return }
            let minR = cells.map { $0.0 }.min()!
            let maxR = cells.map { $0.0 }.max()!
            let minC = cells.map { $0.1 }.min()!
            let maxC = cells.map { $0.1 }.max()!
            let gh = maxR - minR + 1
            let gw = maxC - minC + 1
            let grid = Swift.max(gh, gw)
            let cell = min(size.width, size.height) / CGFloat(grid)
            let pw = CGFloat(gw) * cell
            let ph = CGFloat(gh) * cell
            let ox = (size.width - pw) / 2
            let oy = (size.height - ph) / 2
            let col = previewColor(type.rawValue)
            let pad = cell * 0.1
            for (dr, dc) in cells {
                let rr = dr - minR
                let cc = dc - minC
                let x = ox + CGFloat(cc) * cell
                let y = oy + CGFloat(rr) * cell
                let r = CGRect(x: x + pad, y: y + pad, width: cell - 2 * pad, height: cell - 2 * pad)
                let path = Path(roundedRect: r, cornerRadius: cell * 0.15)
                ctx.fill(path, with: .color(col.opacity(0.92)))
                if exploding {
                    let a = 0.42 + 0.58 * Double(pulse)
                    let lw = max(1.8, cell * 0.14)
                    ctx.stroke(path, with: .color(miniExplodingEdge.opacity(a)), lineWidth: lw)
                }
            }
        }
        .frame(width: 52, height: 40)
    }
}
