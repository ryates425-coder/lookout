import SwiftUI

struct HostLanView: View {
    @EnvironmentObject private var appModel: AppModel
    @EnvironmentObject private var userSettings: UserSettings
    @Environment(\.dismiss) private var dismiss

    @State private var hint = "Waiting for opponent…"
    @State private var err: String?
    @State private var vm: IOSGameViewModel?
    @State private var showGame = false
    @State private var started = false

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Host on LAN").font(.title2.bold())
            Text("Your IPv4 (share with joiner):\n\(NetInfo.primaryIPv4())\n\nPort 17339")
                .font(.body)
            Text(hint).font(.subheadline).foregroundStyle(.secondary)
            if let err {
                Text(err).foregroundStyle(.red)
            }
            Button("Cancel") {
                appModel.lanSession?.close()
                appModel.lanSession = nil
                dismiss()
            }
        }
        .padding(24)
        .navigationBarBackButtonHidden(false)
        .onAppear {
            guard !started else { return }
            started = true
            start()
        }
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
                }
            }
        }
    }

    private func start() {
        VersusBus.shared.reset()
        appModel.lanSession?.close()
        err = nil
        hint = "Waiting for opponent…"
        let s = LanMatchSession()
        let am = appModel
        s.onInboundVersusPause = { am.enqueueVersusPeerPause(ackMsgId: $0) }
        s.onInboundVersusResume = { am.enqueueVersusPeerResume(ackMsgId: $0) }
        s.onInboundVersusGarbage = { am.enqueueVersusPeerGarbage(rows: $0, ackMsgId: $1) }
        s.onMatchSeed = { seed in
            vm = IOSGameViewModel(seed: seed, single: false, appModel: appModel, userSettings: userSettings)
            showGame = true
        }
        s.onPeerEliminated = { VersusBus.shared.peerEliminated() }
        s.onPeerLeftGame = { msgId in am.enqueueVersusPeerLeft(ackMsgId: msgId) }
        s.onDisconnected = { VersusBus.shared.peerConnectionLost() }
        s.onError = { msg in
            err = msg
            hint = "Could not start match."
        }
        appModel.lanSession = s
        s.host()
    }
}
