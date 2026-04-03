import SwiftUI

struct GamePlayView: View {
    @ObservedObject var vm: IOSGameViewModel
    @ObservedObject private var bus = VersusBus.shared
    @Environment(\.dismiss) private var dismiss

    private var outcome: VersusUiResult {
        bus.result != .none ? bus.result : vm.localVersusResult
    }

    var body: some View {
        ZStack {
            VStack(spacing: 8) {
                HStack {
                    Text("Score \(vm.state.score)")
                    Spacer()
                    Text("Lines \(vm.state.lines)")
                    Spacer()
                    Text("Lv \(vm.state.level)")
                }
                .font(.headline)
                Text("Next: \(String(describing: vm.state.nextType))")
                    .font(.caption)
                if !vm.isSinglePlayer {
                    Text("Head‑to‑head — same piece order").font(.caption2)
                }
                TetrisBoardView(state: vm.state)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                HStack {
                    Button("◀") { vm.moveLeft() }.frame(maxWidth: .infinity)
                    Button("▶") { vm.moveRight() }.frame(maxWidth: .infinity)
                    Button("⟳") { vm.rotate() }.frame(maxWidth: .infinity)
                }
                HStack {
                    Button("Soft") { vm.softDrop() }.frame(maxWidth: .infinity)
                    Button("Hard") { vm.hardDrop() }.frame(maxWidth: .infinity)
                    Button(vm.state.isPaused ? "Resume" : "Pause") { vm.togglePause() }.frame(maxWidth: .infinity)
                }
                Button("Exit") {
                    vm.stop()
                    dismiss()
                }
            }
            .padding(8)

            if vm.state.isPaused && !vm.state.isGameOver {
                Color.black.opacity(0.45).ignoresSafeArea()
                VStack(spacing: 12) {
                    Text("Paused").font(.title2.bold())
                    Button("Resume") { vm.togglePause() }
                        .buttonStyle(.borderedProminent)
                }
                .padding(24)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))
            }
        }
        .navigationBarBackButtonHidden(true)
        .alert(outcomeTitle(outcome), isPresented: Binding(
            get: { outcome != .none },
            set: { _ in }))
        {
            Button("OK") {
                vm.stop()
                dismiss()
            }
        } message: {
            Text(outcomeMessage(outcome))
        }
        .alert("Game over", isPresented: Binding(
            get: { vm.isSinglePlayer && vm.state.isGameOver && outcome == .none },
            set: { _ in }))
        {
            Button("OK") {
                vm.stop()
                dismiss()
            }
        } message: {
            Text("Score \(vm.state.score)")
        }
    }

    private func outcomeTitle(_ o: VersusUiResult) -> String {
        switch o {
        case .none: return ""
        case .youWinPeerOut, .youWinDisconnect: return "You win"
        case .youLose: return "You lost"
        }
    }

    private func outcomeMessage(_ o: VersusUiResult) -> String {
        switch o {
        case .youWinPeerOut: return "Your opponent topped out first."
        case .youWinDisconnect: return "The connection to your opponent was lost."
        case .youLose: return "You topped out first."
        default: return ""
        }
    }
}
