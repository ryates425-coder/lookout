import Foundation

enum LookoutNakamaDeviceId {
    private static let key = "lookoutbelow_nakama_device_id"

    static func resolve() -> String {
        if let existing = UserDefaults.standard.string(forKey: key) { return existing }
        let id = UUID().uuidString
        UserDefaults.standard.set(id, forKey: key)
        return id
    }
}
