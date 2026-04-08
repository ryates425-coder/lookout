import SwiftUI

struct GamePlayView: View {
    @ObservedObject var vm: IOSGameViewModel
    @ObservedObject private var bus = VersusBus.shared
    @Environment(\.dismiss) private var dismiss

    @State private var showVersusExitConfirm = false

    /// Prefer a definitive local loss: after we top out we send `eliminated`; if the opponent tops out
    /// later, their `eliminated` must not flip us to "You win".
    private var outcome: VersusUiResult {
        if vm.localVersusResult == .youLose { return .youLose }
        if bus.result != .none { return bus.result }
        return vm.localVersusResult
    }

    var body: some View {
        ZStack {
            VStack(spacing: 8) {
                HStack {
                    Text("Score \(vm.state.score)")
                    Spacer()
                    Text("Lines \(vm.state.lines)")
                    if vm.isSinglePlayer {
                        Spacer()
                        Text("Lv \(vm.state.level)")
                    }
                }
                .font(.headline)
                if vm.isSinglePlayer {
                    Text(
                        "Level goals: \(vm.state.levelProgressLines)/\(vm.state.levelGoalLines) lines · " +
                            "\(vm.state.levelProgressScore)/\(vm.state.levelGoalScore) score"
                    )
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    Text("Ramp progress: \(vm.state.gravityPercentOfInLevelMax)% (time or goal units; >100 possible)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                NextPiecesPreview(
                    upcoming: vm.state.upcomingThree,
                    upcomingExploding: vm.state.upcomingThreeExploding
                )
                if !vm.isSinglePlayer {
                    Text("Head‑to‑head — same piece order").font(.caption2)
                }
                Text("Tap board: rotate · Drag left/right: move · Drag down slowly: soft drop · Swipe up: hard drop")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                VStack(spacing: 0) {
                    HStack(alignment: .bottom, spacing: 0) {
                        TetrisPlayfieldView(vm: vm)
                            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                        if vm.state.specialItemsEnabled {
                            SpecialItemsSidebarView(
                                state: vm.state,
                                enabled: !vm.state.isGameOver && !vm.state.celebrationActive
                                    && (!vm.state.isPaused || vm.state.floodFillPickingActive
                                        || vm.state.rowRemovePickSingleArmed
                                        || vm.state.rowRemovePickBandArmed),
                                onUse: { vm.useSpecialItem(stackIndexFromBottom: $0) }
                            )
                        }
                    }
                    HStack(spacing: 12) {
                        Button(
                            vm.state.isPaused
                                ? (vm.isSinglePlayer || vm.versusPauseWeInitiated ? "Resume" : "Opponent paused")
                                : "Pause"
                        ) {
                            vm.togglePause()
                        }
                        .disabled(
                            vm.state.celebrationActive
                                || (vm.state.isPaused && !vm.isSinglePlayer && !vm.versusPauseWeInitiated)
                        )
                        .frame(maxWidth: .infinity)
                        Button("Exit") {
                            if vm.isSinglePlayer {
                                vm.stop()
                                dismiss()
                            } else {
                                showVersusExitConfirm = true
                            }
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(.top, 12)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .padding(8)

            if vm.state.celebrationActive && vm.isSinglePlayer {
                Color(red: 0.1, green: 0.14, blue: 0.49).opacity(0.92)
                    .ignoresSafeArea()
                VStack(spacing: 12) {
                    Text("Level \(vm.state.level)!")
                        .font(.largeTitle.bold())
                        .foregroundStyle(.white)
                    Text("Board cleared · faster drop speed")
                        .font(.title3)
                        .foregroundStyle(.white.opacity(0.9))
                        .multilineTextAlignment(.center)
                }
                .padding(32)
            }

            if vm.state.isPaused && !vm.state.isGameOver && !vm.state.celebrationActive
                && vm.versusCountdown == nil
            {
                Color.black.opacity(0.45).ignoresSafeArea()
                VStack(spacing: 12) {
                    Text("Paused").font(.title2.bold())
                    if vm.isSinglePlayer || vm.versusPauseWeInitiated {
                        Button("Resume") { vm.togglePause() }
                            .buttonStyle(.borderedProminent)
                    } else {
                        Text("Your opponent paused. They can resume when you're both ready.")
                            .font(.subheadline)
                            .multilineTextAlignment(.center)
                            .foregroundStyle(.secondary)
                        Button("Leave Game", role: .destructive) {
                            vm.stop()
                            VersusBus.shared.reset()
                            dismiss()
                        }
                        .buttonStyle(.borderedProminent)
                        .padding(.top, 8)
                    }
                }
                .padding(24)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))
            }

            if let n = vm.versusCountdown {
                Color.black.opacity(0.55).ignoresSafeArea()
                Text("\(n)")
                    .font(.system(size: 100, weight: .bold, design: .rounded))
                    .foregroundStyle(.white)
            }
        }
        .navigationBarBackButtonHidden(true)
        .interactiveDismissDisabled(!vm.isSinglePlayer)
        .alert("Leave match?", isPresented: $showVersusExitConfirm) {
            Button("Cancel", role: .cancel) {}
            Button("Leave", role: .destructive) {
                vm.stop()
                VersusBus.shared.reset()
                dismiss()
            }
        } message: {
            Text("You will leave this head-to-head game and return to the home screen.")
        }
        .alert(outcomeTitle(outcome), isPresented: Binding(
            get: { outcome != .none },
            set: { newValue in
                guard !newValue, outcome != .none else { return }
                vm.stop()
                VersusBus.shared.reset()
                dismiss()
            }))
        {
            Button("OK") {
                vm.stop()
                VersusBus.shared.reset()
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
                VersusBus.shared.reset()
                dismiss()
            }
        } message: {
            Text("Score \(vm.state.score)")
        }
    }

    private func outcomeTitle(_ o: VersusUiResult) -> String {
        switch o {
        case .none: return ""
        case .youWinPeerLeft: return "Match ended"
        case .youWinPeerOut, .youWinDisconnect: return "You win"
        case .youLose: return "You lost"
        }
    }

    private func outcomeMessage(_ o: VersusUiResult) -> String {
        switch o {
        case .youWinPeerOut: return "Your opponent topped out first."
        case .youWinDisconnect: return "The connection to your opponent was lost."
        case .youWinPeerLeft: return "Your opponent left the game."
        case .youLose: return "You topped out first."
        default: return ""
        }
    }
}
