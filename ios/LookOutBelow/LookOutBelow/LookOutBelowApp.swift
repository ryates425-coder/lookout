import SwiftUI

@main
struct LookOutBelowApp: App {
    @StateObject private var appModel = AppModel()
    @StateObject private var userSettings = UserSettings()

    var body: some Scene {
        WindowGroup {
            NavigationStack {
                LandingView()
            }
            .environmentObject(appModel)
            .environmentObject(userSettings)
        }
    }
}
