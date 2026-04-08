import SwiftUI

struct HeadToHeadLobbyView: View {
    @EnvironmentObject private var appModel: AppModel
    @EnvironmentObject private var userSettings: UserSettings
    @Environment(\.dismiss) private var dismiss

    @StateObject private var lobby = HeadToHeadLobbyModel()

    @State private var vm: IOSGameViewModel?
    @State private var showGame = false
    @State private var joinRoomCode = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Play head-to-head").font(.title2.bold())
            Text(
                "Host or join with a room code (Nakama). Set NAKAMA_HOST, NAKAMA_PORT, NAKAMA_USE_SSL, and NAKAMA_SERVER_KEY in the app Info.plist — see BUILD.txt."
            )
            .font(.subheadline)
            .foregroundStyle(.secondary)

            TextField("Screen name", text: $userSettings.headToHeadScreenName)
                .textFieldStyle(.roundedBorder)
                .textInputAutocapitalization(.words)
                .onChange(of: userSettings.headToHeadScreenName) { _, _ in
                    lobby.refreshAdvertising(userSettings: userSettings)
                }

            Button(lobby.onlineHostBusy ? "Starting…" : "Host online game") {
                lobby.beginOnlineNakamaHost()
            }
            .disabled(lobby.onlineHostBusy || lobby.outgoingBusy)
            if let code = lobby.nakamaRoomCode {
                Text("Share room code: \(code)").font(.title3)
                Text("Waiting for opponent…")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            TextField("Room code", text: $joinRoomCode)
                .textFieldStyle(.roundedBorder)
                .textInputAutocapitalization(.characters)
            Button(lobby.outgoingBusy ? "Connecting…" : "Join online game") {
                lobby.joinOnlineNakama(roomCode: joinRoomCode)
            }
            .disabled(lobby.outgoingBusy || lobby.onlineHostBusy)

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
            lobby.prepareOnlineLobby(appModel: appModel, userSettings: userSettings)
        }
        .onDisappear {
            lobby.stop()
        }
        .fullScreenCover(isPresented: $showGame, onDismiss: {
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
