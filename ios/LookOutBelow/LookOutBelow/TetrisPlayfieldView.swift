import SwiftUI

/// Tap: rotate · Horizontal drag (dominant): move by steps · Slow drag down: soft drop · Swipe up: hard drop.
/// Flood-fill picking: small drag/tap places fill (normal gestures disabled).
struct TetrisPlayfieldView: View {
    @ObservedObject var vm: IOSGameViewModel
    @EnvironmentObject private var userSettings: UserSettings

    private let step: CGFloat = 28

    @State private var lastTx: CGFloat = 0
    @State private var lastTy: CGFloat = 0
    @State private var accX: CGFloat = 0
    @State private var accY: CGFloat = 0
    @State private var didHorizontalMove = false
    @State private var didSoftDrop = false

    var body: some View {
        GeometryReader { geo in
            TetrisBoardView(state: vm.state, showGhostPiece: userSettings.showGhostPiece)
                .frame(width: geo.size.width, height: geo.size.height, alignment: .bottom)
                .contentShape(Rectangle())
                .gesture(playfieldGesture(in: geo.size))
        }
    }

    private func boardCell(from location: CGPoint, in size: CGSize) -> (Int, Int)? {
        let cols = CGFloat(GameConfig.cols)
        let vr = CGFloat(GameConfig.visibleRows)
        let cell = min(size.width / cols, size.height / vr)
        let bw = cell * cols
        let bh = cell * vr
        let ox = (size.width - bw) / 2
        let oy = (size.height - bh) / 2
        let col = Int((location.x - ox) / cell)
        let row = Int((location.y - oy) / cell) + GameConfig.hiddenRows
        if col >= 0, col < GameConfig.cols, row >= 0, row < GameConfig.rows {
            return (row, col)
        }
        return nil
    }

    private func playfieldGesture(in size: CGSize) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { v in
                if vm.state.floodFillPickingActive || vm.state.rowRemovePickSingleArmed
                    || vm.state.rowRemovePickBandArmed
                { return }
                guard !vm.state.isPaused && !vm.state.isGameOver && !vm.state.celebrationActive else { return }
                let dx = v.translation.width - lastTx
                let dy = v.translation.height - lastTy
                lastTx = v.translation.width
                lastTy = v.translation.height
                accX += dx
                accY += dy
                if abs(accX) > max(abs(accY), 8) && abs(accX) > 8 {
                    while accX > step {
                        vm.moveRight()
                        accX -= step
                        didHorizontalMove = true
                    }
                    while accX < -step {
                        vm.moveLeft()
                        accX += step
                        didHorizontalMove = true
                    }
                } else if accY > abs(accX) && accY > 8 {
                    while accY > step {
                        vm.softDrop()
                        accY -= step
                        didSoftDrop = true
                    }
                }
            }
            .onEnded { v in
                if vm.state.floodFillPickingActive {
                    let tap = abs(v.translation.width) < 18 && abs(v.translation.height) < 18
                    if tap, let rc = boardCell(from: v.startLocation, in: size) {
                        vm.applyFloodFillBoard(row: rc.0, col: rc.1)
                    }
                    lastTx = 0
                    lastTy = 0
                    accX = 0
                    accY = 0
                    didHorizontalMove = false
                    didSoftDrop = false
                    return
                }
                if vm.state.rowRemovePickSingleArmed || vm.state.rowRemovePickBandArmed {
                    let tap = abs(v.translation.width) < 18 && abs(v.translation.height) < 18
                    if tap, let rc = boardCell(from: v.startLocation, in: size) {
                        let i = rc.0 * GameConfig.cols + rc.1
                        if i < vm.state.board.count, vm.state.board[i] != 0 {
                            vm.applyRowRemovePickBoard(row: rc.0, col: rc.1)
                        }
                    }
                    lastTx = 0
                    lastTy = 0
                    accX = 0
                    accY = 0
                    didHorizontalMove = false
                    didSoftDrop = false
                    return
                }
                let hard = accY < -70 && abs(accY) > abs(accX) * 1.15
                let tap = abs(accX) < 18 && abs(accY) < 18 && !didHorizontalMove && !didSoftDrop
                if hard, !didHorizontalMove {
                    vm.hardDrop()
                } else if tap {
                    vm.rotate()
                }
                lastTx = 0
                lastTy = 0
                accX = 0
                accY = 0
                didHorizontalMove = false
                didSoftDrop = false
            }
    }
}
