import Foundation
import OpenCodeGoDomain

struct DeviceAuthorization: Equatable {
    let deviceCode: String
    let userCode: String
    let verificationUrl: String
    let expiresAt: Date
    let intervalSeconds: TimeInterval
}

struct AuthFailure: LocalizedError {
    let message: String
    let signedOut: Bool

    init(_ message: String, signedOut: Bool = false) {
        self.message = message
        self.signedOut = signedOut
    }

    var errorDescription: String? { message }
}

/// OpenCode Console OAuth 2.0 device authorization grant (RFC 8628),
/// shared by OpenCode Console and OpenCode Go.
enum OAuthClient {
    static let clientId = "opencode-cli"
    static let deviceCodeURL = URL(string: "https://opencode.ai/console/auth/device/code")!
    static let deviceTokenURL = URL(string: "https://opencode.ai/console/auth/device/token")!
    static let userURL = URL(string: "https://opencode.ai/console/api/user")!
    static let revokeURL = URL(string: "https://opencode.ai/console/auth/oauth/revoke")!
    static let grantType = "urn:ietf:params:oauth:grant-type:device_code"
    private static let userAgent = "OpenCodeGoStatus-macOS/0.1"

    static func requestDeviceCode() async throws -> DeviceAuthorization {
        let (code, body) = try await postJSON(
            url: deviceCodeURL,
            payload: ["client_id": clientId, "supports_org_scope": true]
        )
        let parsed = AuthParser().parseDeviceCode(json: body)
        guard code == 200,
              let deviceCode = parsed.deviceCode,
              let userCode = parsed.userCode,
              let verificationUrl = parsed.verificationUrl else {
            throw AuthFailure(parsed.errorMessage ?? "HTTP \(code)")
        }
        return DeviceAuthorization(
            deviceCode: deviceCode,
            userCode: userCode,
            verificationUrl: verificationUrl,
            expiresAt: Date().addingTimeInterval(TimeInterval(parsed.expiresInSeconds)),
            intervalSeconds: TimeInterval(parsed.intervalSeconds)
        )
    }

    static func pollToken(deviceCode: String) async throws -> OAuthTokenResult {
        let (_, body) = try await postJSON(
            url: deviceTokenURL,
            payload: [
                "grant_type": grantType,
                "device_code": deviceCode,
                "client_id": clientId,
            ]
        )
        return AuthParser().parseToken(json: body)
    }

    static func refresh(refreshToken: String) async throws -> (status: Int, token: OAuthTokenResult) {
        let (code, body) = try await postJSON(
            url: deviceTokenURL,
            payload: [
                "grant_type": "refresh_token",
                "refresh_token": refreshToken,
                "client_id": clientId,
            ]
        )
        return (code, AuthParser().parseToken(json: body))
    }

    /// Best-effort server-side revocation of the refresh token before local cleanup.
    static func revoke(refreshToken: String) async {
        guard !refreshToken.isEmpty else { return }
        var req = URLRequest(url: revokeURL)
        req.httpMethod = "POST"
        req.timeoutInterval = 5
        req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        let encode: (String) -> String = {
            $0.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? $0
        }
        req.httpBody = Data(
            "token=\(encode(refreshToken))&token_type_hint=refresh_token&client_id=\(encode(clientId))".utf8
        )
        _ = try? await URLSession.shared.data(for: req)
    }

    static func fetchEmail(accessToken: String) async -> String? {
        var req = URLRequest(url: userURL)
        req.timeoutInterval = 20
        req.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        guard let (data, response) = try? await URLSession.shared.data(for: req),
              (response as? HTTPURLResponse)?.statusCode == 200,
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let email = root["email"] as? String,
              !email.isEmpty else { return nil }
        return email
    }

    private static func postJSON(url: URL, payload: [String: Any]) async throws -> (Int, String) {
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 20
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        req.httpBody = try JSONSerialization.data(withJSONObject: payload)
        let (data, response) = try await URLSession.shared.data(for: req)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        return (code, String(data: data, encoding: .utf8) ?? "")
    }
}
