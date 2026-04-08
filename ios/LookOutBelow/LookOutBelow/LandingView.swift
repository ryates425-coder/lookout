import SwiftUI

private enum SinglePlayerDefaults {
    static let highScoreKey = "tetris_high_score_single"
    static let savedStartLevelKey = "tetris_saved_single_start_level"
}

struct LandingView: View {
    @EnvironmentObject private var userSettings: UserSettings
    @State private var high: Int = UserDefaults.standard.integer(forKey: SinglePlayerDefaults.highScoreKey)
    @State private var savedLevel: Int = UserDefaults.standard.integer(forKey: SinglePlayerDefaults.savedStartLevelKey)

    private var newGameLevel: Int {
        min(GameConfig.settingsStartLevelMax, max(1, userSettings.preferredStartLevel))
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            VStack(spacing: 20) {
                Text("Look Out Below!").font(.largeTitle.bold())
                Text(
                    "Single player saves your best score. Play head-to-head on the same Wi‑Fi: open the lobby, pick a player, send an invite, then play when they accept."
                )
                .multilineTextAlignment(.center)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                Text("High score: \(high)")
                    .font(.title3)
                if savedLevel > 1 {
                    NavigationLink("Continue (level \(savedLevel))") {
                        GamePlayWrapper(
                            seed: newSingleSeed(),
                            single: true,
                            singleStartLevel: savedLevel,
                            resetSavedProgress: false,
                            onExit: refreshStats)
                    }
                    NavigationLink("New game (level \(newGameLevel))") {
                        GamePlayWrapper(
                            seed: newSingleSeed(),
                            single: true,
                            singleStartLevel: newGameLevel,
                            resetSavedProgress: true,
                            onExit: refreshStats)
                    }
                } else {
                    NavigationLink(newGameLevel > 1 ? "Single player (level \(newGameLevel))" : "Single player") {
                        GamePlayWrapper(
                            seed: newSingleSeed(),
                            single: true,
                            singleStartLevel: newGameLevel,
                            resetSavedProgress: false,
                            onExit: refreshStats)
                    }
                }
                NavigationLink("Play head-to-head") {
                    HeadToHeadLobbyView()
                }
            }
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            Menu {
                NavigationLink {
                    SettingsView()
                } label: {
                    Label("Debug Settings", systemImage: "gearshape")
                }
            } label: {
                Image(systemName: "line.3.horizontal")
                    .font(.title2)
                    .padding(12)
                    .accessibilityLabel("Menu")
            }
        }
    }

    private func newSingleSeed() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000) ^ Int64.random(in: .min ... .max)
    }

    private func refreshStats() {
        high = UserDefaults.standard.integer(forKey: SinglePlayerDefaults.highScoreKey)
        savedLevel = UserDefaults.standard.integer(forKey: SinglePlayerDefaults.savedStartLevelKey)
    }
}

/// Creates the [IOSGameViewModel] inside the view so it gets a live [AppModel].
private struct GamePlayWrapper: View {
    @EnvironmentObject private var appModel: AppModel
    @EnvironmentObject private var userSettings: UserSettings
    let seed: Int64
    let single: Bool
    var singleStartLevel: Int = 1
    var resetSavedProgress: Bool = false
    var onExit: () -> Void = {}

    @State private var vm: IOSGameViewModel?

    var body: some View {
        Group {
            if let vm {
                GamePlayView(vm: vm)
            } else {
                ProgressView().onAppear {
                    if single, resetSavedProgress {
                        UserDefaults.standard.removeObject(forKey: SinglePlayerDefaults.savedStartLevelKey)
                    }
                    vm = IOSGameViewModel(
                        seed: seed,
                        single: single,
                        appModel: appModel,
                        userSettings: userSettings,
                        singleStartLevel: singleStartLevel)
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
