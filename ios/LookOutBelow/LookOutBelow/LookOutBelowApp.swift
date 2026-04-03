import SwiftUI

@main
struct LookOutBelowApp: App {
    @StateObject private var appModel = AppModel()

    var body: some Scene {
        WindowGroup {
            NavigationStack {
                LandingView()
            }
            .environmentObject(appModel)
        }
    }
}
