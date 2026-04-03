import SwiftUI

struct LandingView: View {
    @State private var high: Int = UserDefaults.standard.integer(forKey: "tetris_high_score_single")

    var body: some View {
        VStack(spacing: 20) {
            Text("LookOut Tetris").font(.largeTitle.bold())
            Text(
                "Single player saves your best score. Head‑to‑head uses the same piece order on Wi‑Fi when both devices are on the same LAN."
            )
            .multilineTextAlignment(.center)
            .font(.subheadline)
            .foregroundStyle(.secondary)
            Text("High score: \(high)")
                .font(.title3)
            NavigationLink("Single player") {
                GamePlayWrapper(
                    seed: Int64(Date().timeIntervalSince1970 * 1000) ^ Int64.random(in: .min ... .max),
                    single: true,
                    onExit: { high = UserDefaults.standard.integer(forKey: "tetris_high_score_single") })
            }
            NavigationLink("Host head‑to‑head") {
                HostLanView()
            }
            NavigationLink("Join head‑to‑head") {
                JoinLanView()
            }
        }
        .padding(24)
    }
}

/// Creates the [IOSGameViewModel] inside the view so it gets a live [AppModel].
private struct GamePlayWrapper: View {
    @EnvironmentObject private var appModel: AppModel
    let seed: Int64
    let single: Bool
    var onExit: () -> Void = {}

    @State private var vm: IOSGameViewModel?

    var body: some View {
        Group {
            if let vm {
                GamePlayView(vm: vm)
            } else {
                ProgressView().onAppear {
                    vm = IOSGameViewModel(seed: seed, single: single, appModel: appModel)
                }
            }
        }
        .onDisappear {
            vm?.stop()
            vm = nil
            onExit()
        }
    }
}
