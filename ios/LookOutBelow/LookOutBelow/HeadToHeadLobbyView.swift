import SwiftUI

struct HeadToHeadLobbyView: View {
    @EnvironmentObject private var appModel: AppModel
    @EnvironmentObject private var userSettings: UserSettings
    @Environment(\.dismiss) private var dismiss

    @StateObject private var lobby = HeadToHeadLobbyModel()

    @State private var vm: IOSGameViewModel?
    @State private var showGame = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Play head-to-head").font(.title2.bold())
            Text(
                "Same Wi‑Fi as your opponent. This device runs a small HTTP match service (LocXX-style). Pick a player and tap Play to connect — no invite/accept step."
            )
            .font(.subheadline)
            .foregroundStyle(.secondary)
            TextField("Screen name", text: $userSettings.headToHeadScreenName)
                .textFieldStyle(.roundedBorder)
                .textInputAutocapitalization(.words)
                .onChange(of: userSettings.headToHeadScreenName) { _, _ in
                    lobby.refreshAdvertising(userSettings: userSettings)
                }
            Text("Players nearby").font(.title3)
            if lobby.peers.isEmpty {
                Text(lobby.status.isEmpty ? "No one else in the lobby yet." : lobby.status)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            } else {
                List {
                    ForEach(lobby.peers) { peer in
                        VStack(alignment: .leading, spacing: 8) {
                            Text(peer.displayLabel).font(.body)
                            Button(lobby.outgoingBusy ? "Please wait…" : "Play") {
                                lobby.challenge(peer: peer)
                            }
                            .disabled(lobby.outgoingBusy)
                        }
                        .listRowSeparator(.visible)
                    }
                }
                .listStyle(.plain)
                .frame(maxHeight: 280)
            }
            if let err = lobby.error {
                Text(err).font(.footnote).foregroundStyle(.red)
            }
            Button("Back") {
                lobby.stop()
                dismiss()
            }
            .padding(.top, 8)
        }
        .padding(24)
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            lobby.onMatchSeed = { seed in
                vm = IOSGameViewModel(seed: seed, single: false, appModel: appModel, userSettings: userSettings)
                showGame = true
            }
            lobby.start(appModel: appModel, userSettings: userSettings)
        }
        .onDisappear {
            lobby.stop()
        }
        .fullScreenCover(isPresented: $showGame, onDismiss: {
            // Must run stop() while lanSession is still set: stop() sends leftGame then closes.
            // Previously we nilled the session here before vm deinit, so sendLeftGame was a no-op.
            vm?.stop()
            VersusBus.shared.reset()
            vm = nil
            lobby.stop()
            dismiss()
        }) {
            if let vm {
                NavigationStack {
                    GamePlayView(vm: vm)
                        .environmentObject(appModel)
                        .environmentObject(userSettings)
                }
            }
        }
    }
}
