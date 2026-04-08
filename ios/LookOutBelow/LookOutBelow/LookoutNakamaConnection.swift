import Foundation

struct LookoutNakamaConnection {
    var host: String
    var port: Int
    var ssl: Bool
    var serverKey: String

    /// Bare host, public HTTP/WSS port, SSL — aligned with Azure single-ingress (often 443 + TLS).
    static func fromBundle() -> LookoutNakamaConnection {
        let b = Bundle.main
        let hostRaw = (b.object(forInfoDictionaryKey: "NAKAMA_HOST") as? String) ?? "127.0.0.1"
        let port: Int = {
            if let i = b.object(forInfoDictionaryKey: "NAKAMA_PORT") as? Int { return i }
            if let n = b.object(forInfoDictionaryKey: "NAKAMA_PORT") as? NSNumber { return n.intValue }
            return 7350
        }()
        let ssl: Bool = {
            if let bo = b.object(forInfoDictionaryKey: "NAKAMA_USE_SSL") as? Bool { return bo }
            if let s = b.object(forInfoDictionaryKey: "NAKAMA_USE_SSL") as? String {
                return s.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == "true"
            }
            return false
        }()
        let key = (b.object(forInfoDictionaryKey: "NAKAMA_SERVER_KEY") as? String) ?? "defaultkey"
        let n = normalize(hostRaw: hostRaw, port: port, ssl: ssl)
        return LookoutNakamaConnection(host: n.host, port: n.port, ssl: n.ssl, serverKey: key)
    }

    static func normalize(hostRaw: String, port: Int, ssl: Bool) -> (host: String, port: Int, ssl: Bool) {
        var h = hostRaw.trimmingCharacters(in: .whitespacesAndNewlines)
        var useSsl = ssl
        let lower = h.lowercased()
        if lower.hasPrefix("https://") {
            useSsl = true
            h = String(h.dropFirst(8))
        } else if lower.hasPrefix("http://") {
            useSsl = false
            h = String(h.dropFirst(7))
        }
        if let slash = h.firstIndex(of: "/") {
            h = String(h[..<slash])
        }
        h = h.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "."))
        var p = port
        if h.hasPrefix("[") {
            if let close = h.firstIndex(of: "]") {
                let afterBracket = h.index(after: close)
                if afterBracket < h.endIndex, h[afterBracket] == ":" {
                    let tailStart = h.index(after: afterBracket)
                    let tail = String(h[tailStart...])
                    if let po = Int(tail), !tail.isEmpty, tail.allSatisfy({ $0.isNumber }) {
                        p = po
                        h = String(h[...close])
                    }
                }
            }
        } else if let colon = h.lastIndex(of: ":"), colon > h.startIndex {
            let tail = String(h[h.index(after: colon)...])
            if !tail.isEmpty, tail.allSatisfy({ $0.isNumber }), let po = Int(tail) {
                p = po
                h = String(h[..<colon])
            }
        }
        return (h, p, useSsl)
    }
}
