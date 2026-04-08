import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var userSettings: UserSettings

    var body: some View {
        Form {
            Section {
                Toggle("Ghost / shadow piece", isOn: $userSettings.showGhostPiece)
                Toggle("Sound (music & effects)", isOn: $userSettings.soundEnabled)
                VStack(alignment: .leading, spacing: 4) {
                    Toggle("No special-item cooldown", isOn: $userSettings.zeroSpecialItemRegen)
                    Text(
                        "Anti-gravity and undo can be tapped again as soon as their effect finishes (buff duration or undo animation)."
                    )
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }
                VStack(alignment: .leading, spacing: 4) {
                    Toggle("Gravity ramp from goals", isOn: $userSettings.gravityRampUsesGoalProgress)
                    Text(
                        "On: ramp progress from line + score vs this level’s goals. Off: from active time (each 10-level block uses a shorter time unit per progress unit)."
                    )
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("Gravity ramp aggression")
                        Spacer()
                        Text("\(userSettings.gravityRampAggression)")
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                    }
                    Slider(
                        value: Binding(
                            get: { Double(userSettings.gravityRampAggression) },
                            set: { userSettings.gravityRampAggression = Int($0.rounded()) }
                        ),
                        in: 0...100,
                        step: 1
                    )
                    Text(
                        "Higher = stronger speed-up from the same ramp progress (strength + curve). Ramp also stiffens every 10 levels. 0 = gentlest, 100 = strongest."
                    )
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("Exploding piece chance")
                        Spacer()
                        Text("\(userSettings.explodingPiecePercent)%")
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                    }
                    Slider(
                        value: Binding(
                            get: { Double(userSettings.explodingPiecePercent) },
                            set: { userSettings.explodingPiecePercent = Int($0.rounded()) }
                        ),
                        in: 0...100,
                        step: 1
                    )
                    Text("Chance each new piece is exploding (expanded line clears).")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("New game starting level")
                        Spacer()
                        Text("\(userSettings.preferredStartLevel)")
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                    }
                    Slider(
                        value: Binding(
                            get: { Double(userSettings.preferredStartLevel) },
                            set: { userSettings.preferredStartLevel = Int($0.rounded()) }
                        ),
                        in: 1 ... Double(GameConfig.settingsStartLevelMax),
                        step: 1
                    )
                    Text("Runs you start from the title screen (not “Continue”) begin at this level.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            } header: {
                Text("Game")
            }
        }
        .navigationTitle("Debug Settings")
        .navigationBarTitleDisplayMode(.inline)
    }
}
