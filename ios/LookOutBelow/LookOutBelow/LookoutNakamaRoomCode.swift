import CryptoKit
import Foundation

enum LookoutNakamaRoomCode {
    static let keyPrefix = "lookoutbelow:"
    static let codeLen = 6

    private static let alphabet: [Character] = Array("23456789ABCDEFGHJKLMNPQRSTUVWXYZ")
    private static let dnsNamespace = UUID(uuidString: "6ba7b810-9dad-11d1-80b4-00c04fd430c8")!

    static func generate() -> String {
        var rng = SystemRandomNumberGenerator()
        return String((0 ..< codeLen).map { _ in alphabet.randomElement(using: &rng)! })
    }

    static func roomKey(normalizedCode: String) -> String { keyPrefix + normalizedCode }

    static func normalizeInput(_ raw: String) -> String {
        raw.uppercased().filter { $0.isLetter || $0.isNumber }
    }

    static func relayMatchId(roomKey: String) -> String {
        let u = uuidV5(namespace: dnsNamespace, name: roomKey)
        return u.uuidString.lowercased() + "."
    }

    static func resolveJoinMatchId(input raw: String) -> String? {
        let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.isEmpty { return nil }
        let hasDot = t.hasSuffix(".")
        let core = hasDot
            ? String(t.dropLast()).trimmingCharacters(in: .whitespacesAndNewlines)
            : t
        let looks = core.count == 36
            && core[core.index(core.startIndex, offsetBy: 8)] == "-"
            && core[core.index(core.startIndex, offsetBy: 13)] == "-"
        if looks, let u = UUID(uuidString: core) {
            return u.uuidString.lowercased() + "."
        }
        let code = normalizeInput(t)
        guard code.count == codeLen else { return nil }
        return relayMatchId(roomKey: roomKey(normalizedCode: code))
    }

    private static func uuidData(_ uuid: UUID) -> Data {
        var bytes = [UInt8](repeating: 0, count: 16)
        (uuid as NSUUID).getBytes(&bytes)
        return Data(bytes)
    }

    private static func uuidV5(namespace: UUID, name: String) -> UUID {
        var payload = Data()
        payload.append(uuidData(namespace))
        payload.append(Data(name.utf8))
        var hash = Array(Insecure.SHA1.hash(data: payload))
        guard hash.count >= 16 else { return UUID() }
        hash[6] = (hash[6] & 0x0F) | 0x50
        hash[8] = (hash[8] & 0x3F) | 0x80
        let tuple: uuid_t = (
            hash[0], hash[1], hash[2], hash[3],
            hash[4], hash[5], hash[6], hash[7],
            hash[8], hash[9], hash[10], hash[11],
            hash[12], hash[13], hash[14], hash[15],
        )
        return UUID(uuid: tuple)
    }
}
