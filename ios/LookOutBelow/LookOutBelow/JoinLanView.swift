import SwiftUI

struct JoinLanView: View {
    @EnvironmentObject private var appModel: AppModel
    @EnvironmentObject private var userSettings: UserSettings
    @Environment(\.dismiss) private var dismiss

    @State private var ip = ""
    @State private var busy = false
    @State private var err: String?
    @State private var vm: IOSGameViewModel?
    @State private var showGame = false

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Join host").font(.title2.bold())
            Text("Enter the host device IPv4. Same Wi‑Fi network.")
                .font(.subheadline)
            TextField("Host IP", text: $ip)
                .textFieldStyle(.roundedBorder)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if let err { Text(err).foregroundStyle(.red) }
            Button(busy ? "Connecting…" : "Connect") {
                connect()
            }.disabled(busy || ip.trimmingCharacters(in: .whitespaces).isEmpty)
            Button("Back") { dismiss() }
        }
        .padding(24)
        .fullScreenCover(isPresented: $showGame, onDismiss: {
            vm?.stop()
            VersusBus.shared.reset()
            vm = nil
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

    private func connect() {
        let host = ip.trimmingCharacters(in: .whitespaces)
        guard !host.isEmpty else {
            err = "Enter an IP address."
            return
        }
        busy = true
        err = nil
        VersusBus.shared.reset()
        appModel.lanSession?.close()
        let s = LanMatchSession()
        let am = appModel
        s.onInboundVersusPause = { am.enqueueVersusPeerPause(ackMsgId: $0) }
        s.onInboundVersusResume = { am.enqueueVersusPeerResume(ackMsgId: $0) }
        s.onInboundVersusGarbage = { am.enqueueVersusPeerGarbage(rows: $0, ackMsgId: $1) }
        s.onMatchSeed = { seed in
            vm = IOSGameViewModel(seed: seed, single: false, appModel: appModel, userSettings: userSettings)
            showGame = true
            busy = false
        }
        s.onPeerEliminated = { VersusBus.shared.peerEliminated() }
        s.onPeerLeftGame = { msgId in am.enqueueVersusPeerLeft(ackMsgId: msgId) }
        s.onDisconnected = { VersusBus.shared.peerConnectionLost() }
        s.onError = { msg in
            err = msg
            busy = false
            s.close()
            if appModel.lanSession === s { appModel.lanSession = nil }
        }
        appModel.lanSession = s
        s.join(host: host)
    }
}
