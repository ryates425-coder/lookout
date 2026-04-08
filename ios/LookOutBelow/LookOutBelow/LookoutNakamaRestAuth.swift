import Foundation
import Nakama

/// Device auth over Nakama HTTP API on the same host:port as the WebSocket (not gRPC 7349).
enum LookoutNakamaRestAuth {
    /// Nakama usernames are unique cluster-wide; screen names can collide across devices.
    static func uniqueAuthUsername(displayName: String, deviceId: String) -> String {
        let trimmed = displayName.trimmingCharacters(in: .whitespacesAndNewlines)
        let raw = trimmed.isEmpty ? "Player" : trimmed
        let slug =
            raw.filter { $0.isLetter || $0.isNumber }
                .prefix(16)
        let base = slug.isEmpty ? "p" : String(slug)
        let idPart =
            String(
                deviceId.replacingOccurrences(of: "-", with: "")
                    .suffix(12)
            )
            .lowercased()
        return "\(base)_\(idPart)"
    }

    static func authenticateDevice(
        host: String,
        port: Int,
        ssl: Bool,
        serverKey: String,
        deviceId: String,
        username: String,
    ) async throws -> Session {
        let scheme = ssl ? "https" : "http"
        var comp = URLComponents()
        comp.scheme = scheme
        comp.host = host
        comp.port = port
        comp.path = "/v2/account/authenticate/device"
        let uname = uniqueAuthUsername(displayName: username, deviceId: deviceId)
        comp.queryItems = [
            URLQueryItem(name: "create", value: "true"),
            URLQueryItem(name: "username", value: uname),
        ]
        guard let url = comp.url else { throw URLError(.badURL) }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        let tokenB64 = "\(serverKey):".data(using: .utf8)!.base64EncodedString()
        req.setValue("Basic \(tokenB64)", forHTTPHeaderField: "Authorization")
        let body = try JSONSerialization.data(withJSONObject: ["id": deviceId])
        req.httpBody = body
        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        let text = String(data: data, encoding: .utf8) ?? ""
        guard (200 ... 299).contains(http.statusCode) else {
            throw NSError(domain: "NakamaAuth", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: text])
        }
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let token = root["token"] as? String
        else {
            throw NSError(domain: "NakamaAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "bad auth json"])
        }
        let refresh = root["refresh_token"] as? String ?? ""
        return DefaultSession.restore(token: token, refreshToken: refresh)
    }
}
