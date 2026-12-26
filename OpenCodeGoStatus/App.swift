import OpenCodeGoDomain
import SwiftUI
import UserNotifications

// MARK: - Errors

enum StatusError: Error {
    case notConfigured
    case invalidKey
    case sessionExpired
    case noGoSubscription
    case invalidResponse
    case server(Int)
    case other(String)
}

enum MenuBarFormat: String, CaseIterable, Identifiable {
    case rings
    case allWindows
    case monthOnly

    var id: String { rawValue }

    var titleKey: String {
        switch self {
        case .rings: return "menubar.format.rings"
        case .allWindows: return "menubar.format.all"
        case .monthOnly: return "menubar.format.month"
        }
    }
}

// MARK: - ViewModel

@MainActor
final class StatusModel: ObservableObject {
    static let apiKeyKey = "apiKey"
    static let refreshIntervalKey = "refreshInterval"
    static let menuBarFormatKey = "menuBarFormat"
    static let thresholdAlertsKey = "thresholdAlerts"
    static let oauthAccessKey = "oauthAccessToken"
    static let oauthRefreshKey = "oauthRefreshToken"
    static let oauthExpiresAtKey = "oauthExpiresAt"
    static let oauthOrgIdKey = "oauthOrgId"
    static let oauthEmailKey = "oauthEmail"

    struct RefreshOption: Identifiable {
        let key: String
        let seconds: TimeInterval
        var id: TimeInterval { seconds }
    }

    static let refreshOptions: [RefreshOption] = [
        RefreshOption(key: "interval.5m", seconds: 300),
        RefreshOption(key: "interval.15m", seconds: 900),
        RefreshOption(key: "interval.30m", seconds: 1800),
        RefreshOption(key: "interval.1h", seconds: 3600),
        RefreshOption(key: "interval.1d", seconds: 86400),
    ]

    @Published var windows: [UsageWindow] = []
    @Published var endsAt: Date?
    @Published var canceled = false
    @Published var extraUsage = false
    @Published var error: StatusError?
    @Published var lastUpdated: Date?
    @Published var now = Date()

    @Published var signedIn: Bool
    @Published var oauthEmail: String?
    @Published var deviceLogin: DeviceAuthorization?
    @Published var signInPending = false
    @Published var signInError: String?

    @Published var apiKey: String {
        didSet { KeychainStore.write(apiKey, for: Self.apiKeyKey) }
    }

    @Published var refreshInterval: TimeInterval {
        didSet {
            UserDefaults.standard.set(refreshInterval, forKey: Self.refreshIntervalKey)
            scheduleTimer()
        }
    }

    @Published var menuBarFormat: MenuBarFormat {
        didSet { UserDefaults.standard.set(menuBarFormat.rawValue, forKey: Self.menuBarFormatKey) }
    }

    @Published var thresholdAlerts: Bool
    private var lastLevels: [String: UsageLevel] = [:]

    var menuLabel: String {
        switch menuBarFormat {
        case .rings, .allWindows:
            guard !windows.isEmpty else { return "OC" }
            return windows.map { "\($0.percent)" }.joined(separator: "/") + "%"
        case .monthOnly:
            if let m = windows.first(where: { $0.id == "month" }) {
                return "OC \(m.percent)%"
            }
            return "OC"
        }
    }

    private var timer: Timer?
    private var clockTimer: Timer?
    private var signInTask: Task<Void, Never>?
    private var signInAttempt = 0
    private var refreshTask: Task<String, Error>?

    private var hasOAuth: Bool {
        !storedAccessToken.isEmpty || !storedRefreshToken.isEmpty
    }

    private var hasCredentials: Bool {
        hasOAuth || !apiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    init() {
        let defaults = UserDefaults.standard
        KeychainStore.migrateLegacyKeys(
            from: defaults,
            keys: [Self.apiKeyKey, Self.oauthAccessKey, Self.oauthRefreshKey]
        )
        let stored = defaults.double(forKey: Self.refreshIntervalKey)
        refreshInterval = stored > 0 ? stored : 86400
        menuBarFormat = defaults.string(forKey: Self.menuBarFormatKey)
            .flatMap(MenuBarFormat.init(rawValue:)) ?? .rings
        thresholdAlerts = defaults.bool(forKey: Self.thresholdAlertsKey)
        apiKey = KeychainStore.read(Self.apiKeyKey) ?? ""
        signedIn = !(KeychainStore.read(Self.oauthAccessKey) ?? "").isEmpty
            || !(KeychainStore.read(Self.oauthRefreshKey) ?? "").isEmpty
        oauthEmail = defaults.string(forKey: Self.oauthEmailKey)
        refresh()
        scheduleTimer()
        clockTimer = Timer.scheduledTimer(withTimeInterval: 60, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.now = Date() }
        }
    }

    private func scheduleTimer() {
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: refreshInterval, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.refresh() }
        }
    }

    // MARK: OAuth session

    private var storedAccessToken: String {
        KeychainStore.read(Self.oauthAccessKey) ?? ""
    }

    private var storedRefreshToken: String {
        KeychainStore.read(Self.oauthRefreshKey) ?? ""
    }

    private var storedExpiresAt: TimeInterval {
        UserDefaults.standard.double(forKey: Self.oauthExpiresAtKey)
    }

    private var storedOrgId: String? {
        UserDefaults.standard.string(forKey: Self.oauthOrgIdKey)
    }

    private func saveOAuth(
        accessToken: String,
        refreshToken: String,
        expiresAt: TimeInterval,
        orgId: String?,
        email: String?
    ) {
        let defaults = UserDefaults.standard
        KeychainStore.write(accessToken, for: Self.oauthAccessKey)
        KeychainStore.write(refreshToken, for: Self.oauthRefreshKey)
        defaults.set(expiresAt, forKey: Self.oauthExpiresAtKey)
        defaults.set(orgId, forKey: Self.oauthOrgIdKey)
        defaults.set(email, forKey: Self.oauthEmailKey)
        oauthEmail = email
    }

    private func clearOAuthSession() {
        let defaults = UserDefaults.standard
        KeychainStore.delete(Self.oauthAccessKey)
        KeychainStore.delete(Self.oauthRefreshKey)
        defaults.removeObject(forKey: Self.oauthExpiresAtKey)
        defaults.removeObject(forKey: Self.oauthOrgIdKey)
        defaults.removeObject(forKey: Self.oauthEmailKey)
        signedIn = false
        oauthEmail = nil
    }

    func startSignIn() {
        guard !signInPending else { return }
        signInError = nil
        deviceLogin = nil
        signInPending = true
        signInAttempt += 1
        let attempt = signInAttempt
        signInTask = Task { [weak self] in
            guard let self else { return }
            do {
                let device = try await OAuthClient.requestDeviceCode()
                guard attempt == self.signInAttempt else { return }
                self.deviceLogin = device
                if let url = URL(string: device.verificationUrl) {
                    NSWorkspace.shared.open(url)
                }
                let policy = DevicePollPolicy(
                    expiresAtMillis: Int64(device.expiresAt.timeIntervalSince1970 * 1000),
                    intervalSeconds: Int64(device.intervalSeconds)
                )
                var terminalError: String?
                signInLoop: while !Task.isCancelled {
                    let now = Int64(Date().timeIntervalSince1970 * 1000)
                    if policy.isExpired(nowMillis: now) {
                        terminalError = "expired_token"
                        break signInLoop
                    }
                    let delayMillis = policy.nextDelayMillis(nowMillis: now)
                    try await Task.sleep(nanoseconds: UInt64(max(0, delayMillis)) * 1_000_000)
                    if policy.isExpired(nowMillis: Int64(Date().timeIntervalSince1970 * 1000)) {
                        terminalError = "expired_token"
                        break signInLoop
                    }
                    let result: OAuthTokenResult
                    do {
                        result = try await OAuthClient.pollToken(deviceCode: device.deviceCode)
                    } catch is CancellationError {
                        throw CancellationError()
                    } catch {
                        // Transient network failure: keep polling until the code expires.
                        continue signInLoop
                    }
                    switch result.error {
                    case nil:
                        if let token = result.accessToken, !token.isEmpty,
                           self.completeSignIn(result) {
                            guard attempt == self.signInAttempt else { return }
                            self.deviceLogin = nil
                            self.signInError = nil
                            self.signInPending = false
                            self.signInTask = nil
                            self.refresh()
                            return
                        }
                        terminalError = "invalid_response"
                        break signInLoop
                    case "authorization_pending":
                        continue signInLoop
                    case "slow_down":
                        policy.slowDown()
                        continue signInLoop
                    case "invalid_response":
                        continue signInLoop
                    default:
                        terminalError = result.errorDescription ?? result.error
                        break signInLoop
                    }
                }
                guard attempt == self.signInAttempt else { return }
                self.signInError = terminalError
                self.signInPending = false
                self.deviceLogin = nil
                self.signInTask = nil
            } catch is CancellationError {
                // Cancelled by the user.
            } catch {
                if !Task.isCancelled && attempt == self.signInAttempt {
                    self.signInError = error.localizedDescription
                    self.signInPending = false
                    self.deviceLogin = nil
                    self.signInTask = nil
                }
            }
        }
    }

    func cancelSignIn() {
        signInAttempt += 1
        signInTask?.cancel()
        signInTask = nil
        signInPending = false
        deviceLogin = nil
        signInError = nil
    }

    func signOut() {
        signInAttempt += 1
        signInTask?.cancel()
        signInTask = nil
        signInPending = false
        deviceLogin = nil
        signInError = nil
        let refreshToken = storedRefreshToken
        clearOAuthSession()
        if !refreshToken.isEmpty {
            Task { await OAuthClient.revoke(refreshToken: refreshToken) }
        }
        refresh()
    }

    private func completeSignIn(_ token: OAuthTokenResult) -> Bool {
        guard let access = token.accessToken, !access.isEmpty else { return false }
        let refresh = token.refreshToken.flatMap { $0.isEmpty ? nil : $0 } ?? storedRefreshToken
        guard !refresh.isEmpty else { return false }
        // Persist tokens immediately; profile email lookup is best-effort and must not
        // delay or block completing sign-in.
        saveOAuth(
            accessToken: access,
            refreshToken: refresh,
            expiresAt: Date().timeIntervalSince1970 + TimeInterval(token.expiresInSeconds),
            orgId: token.orgId ?? storedOrgId,
            email: oauthEmail
        )
        signedIn = true
        Task { [weak self] in
            guard let email = await OAuthClient.fetchEmail(accessToken: access), !email.isEmpty else { return }
            guard let self, self.storedAccessToken == access else { return }
            self.oauthEmail = email
            UserDefaults.standard.set(email, forKey: Self.oauthEmailKey)
        }
        return true
    }

    private func freshAccessToken(force: Bool, staleToken: String? = nil) async throws -> String? {
        guard hasOAuth else { return nil }
        let observedAccess = storedAccessToken
        let expectedStale = staleToken ?? observedAccess
        if !force, !observedAccess.isEmpty,
           storedExpiresAt > Date().timeIntervalSince1970 + 300 {
            return observedAccess
        }
        if force, !observedAccess.isEmpty, observedAccess != expectedStale,
           storedExpiresAt > Date().timeIntervalSince1970 + 300 {
            return observedAccess
        }
        // Refresh tokens are single-use and rotate. Share a single in-flight refresh
        // so concurrent callers cannot invalidate each other with the same token.
        if let existing = refreshTask {
            return try await existing.value
        }
        let refresh = storedRefreshToken
        guard !refresh.isEmpty else {
            clearOAuthSession()
            throw AuthFailure("signed_out", signedOut: true)
        }
        let task = Task { [weak self] () throws -> String in
            guard let self else { throw AuthFailure("signed_out", signedOut: true) }
            let (status, result) = try await OAuthClient.refresh(refreshToken: refresh)
            if status == 401 || result.error == "invalid_grant" {
                // Only clear the session if the refresh token we used is still stored;
                // otherwise another refresh already rotated it.
                if self.storedRefreshToken == refresh {
                    self.clearOAuthSession()
                    throw AuthFailure("signed_out", signedOut: true)
                }
                let latest = self.storedAccessToken
                if !latest.isEmpty, self.storedExpiresAt > Date().timeIntervalSince1970 + 300 {
                    return latest
                }
                throw AuthFailure("signed_out", signedOut: true)
            }
            guard status == 200, let newAccess = result.accessToken, !newAccess.isEmpty else {
                throw AuthFailure(result.errorDescription ?? result.error ?? "HTTP \(status)")
            }
            let rotated = result.refreshToken.flatMap { $0.isEmpty ? nil : $0 } ?? refresh
            self.saveOAuth(
                accessToken: newAccess,
                refreshToken: rotated,
                expiresAt: Date().timeIntervalSince1970 + TimeInterval(result.expiresInSeconds),
                orgId: result.orgId ?? self.storedOrgId,
                email: self.oauthEmail
            )
            return newAccess
        }
        refreshTask = task
        defer { refreshTask = nil }
        return try await task.value
    }

    // MARK: Status refresh

    private enum FetchOutcome {
        case ok(String)
        case unauthorized
        case forbidden
        case failure(StatusError)
    }

    private func fetchStatus(token: String, orgId: String?) async -> FetchOutcome {
        var req = URLRequest(url: URL(string: "https://opencode.ai/console/api/go/status")!)
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("OpenCodeGoStatus-macOS/0.1", forHTTPHeaderField: "User-Agent")
        if let orgId, !orgId.isEmpty {
            req.setValue(orgId, forHTTPHeaderField: "x-org-id")
        }
        req.timeoutInterval = 20
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse else {
                return .failure(.invalidResponse)
            }
            if http.statusCode == 401 { return .unauthorized }
            if http.statusCode == 403 { return .forbidden }
            guard http.statusCode == 200 else {
                return .failure(.server(http.statusCode))
            }
            guard let body = String(data: data, encoding: .utf8) else {
                return .failure(.invalidResponse)
            }
            return .ok(body)
        } catch {
            return .failure(.other(error.localizedDescription))
        }
    }

    func refresh() {
        Task {
            do {
                var sessionRejected = false
                var oauthForbidden = false
                if hasOAuth {
                    do {
                        if let token = try await freshAccessToken(force: false) {
                            var outcome = await fetchStatus(token: token, orgId: storedOrgId)
                            let needsRefreshRetry: Bool
                            switch outcome {
                            case .unauthorized, .forbidden: needsRefreshRetry = true
                            default: needsRefreshRetry = false
                            }
                            if needsRefreshRetry {
                                do {
                                    if let refreshed = try await freshAccessToken(force: true, staleToken: token) {
                                        outcome = await fetchStatus(token: refreshed, orgId: storedOrgId)
                                    }
                                } catch let failure as AuthFailure where failure.signedOut {
                                    sessionRejected = true
                                    outcome = .unauthorized
                                }
                            }
                            guard !sessionRejected else { throw StatusError.sessionExpired }
                            switch outcome {
                            case .ok(let body):
                                try self.apply(body)
                                return
                            case .unauthorized:
                                clearOAuthSession()
                                sessionRejected = true
                            case .forbidden:
                                oauthForbidden = true
                            case .failure(let err):
                                throw err
                            }
                        }
                    } catch let failure as AuthFailure where failure.signedOut {
                        sessionRejected = true
                    } catch let err as StatusError {
                        throw err
                    } catch {
                        throw StatusError.other(error.localizedDescription)
                    }
                }

                let key = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !key.isEmpty else {
                    if sessionRejected { throw StatusError.sessionExpired }
                    if oauthForbidden { throw StatusError.noGoSubscription }
                    throw StatusError.notConfigured
                }
                switch await fetchStatus(token: key, orgId: nil) {
                case .ok(let body):
                    try self.apply(body)
                case .unauthorized:
                    throw StatusError.invalidKey
                case .forbidden:
                    throw StatusError.noGoSubscription
                case .failure(let err):
                    throw err
                }
            } catch let err as StatusError {
                self.error = err
                if self.windows.isEmpty { self.menuLabelForceError() }
            } catch {
                self.error = .other(error.localizedDescription)
                if self.windows.isEmpty { self.menuLabelForceError() }
            }
        }
    }

    func setThresholdAlerts(_ enabled: Bool) {
        guard enabled else {
            thresholdAlerts = false
            UserDefaults.standard.set(false, forKey: Self.thresholdAlertsKey)
            return
        }
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { [weak self] granted, _ in
            Task { @MainActor in
                self?.thresholdAlerts = granted
                UserDefaults.standard.set(granted, forKey: Self.thresholdAlertsKey)
            }
        }
    }

    private func notifyThreshold(_ window: UsageWindow) {
        let center = UNUserNotificationCenter.current()
        let windowName = NSLocalizedString("window.\(window.id)", bundle: .main, comment: "")
        let body = String(
            format: NSLocalizedString("alert.threshold", bundle: .main, comment: ""),
            windowName,
            "\(window.percent)"
        )
        let content = UNMutableNotificationContent()
        content.title = "OpenCode Go"
        content.body = body
        content.sound = .default
        center.add(
            UNNotificationRequest(
                identifier: "threshold-\(window.id)-\(window.level)",
                content: content,
                trigger: nil
            )
        )
    }

    private func apply(_ body: String) throws {
        let parsed = StatusParser().parse(json: body)
        guard let snapshot = parsed.snapshot else {
            throw StatusError.invalidResponse
        }
        let previousLevels = lastLevels
        lastLevels = Dictionary(uniqueKeysWithValues: snapshot.windows.map { ($0.id, $0.level) })
        if thresholdAlerts {
            for window in snapshot.windows {
                let old = previousLevels[window.id]
                let crossed = (old == .NORMAL && (window.level == .WARNING || window.level == .CRITICAL))
                    || (old == .WARNING && window.level == .CRITICAL)
                if crossed { notifyThreshold(window) }
            }
        }
        self.windows = snapshot.windows
        self.endsAt = snapshot.endsAtEpochMillis.map {
            Date(timeIntervalSince1970: Double($0) / 1000.0)
        }
        self.canceled = snapshot.cancelAtPeriodEnd
        self.extraUsage = snapshot.extraUsage
        self.lastUpdated = Date()
        self.error = nil
    }

    private func menuLabelForceError() {
        objectWillChange.send()
    }
}

// MARK: - UI

enum UsagePalette {
    static let normal = dynamic(light: (0.29, 0.47, 0.35), dark: (0.45, 0.66, 0.52))
    static let warning = dynamic(light: (0.60, 0.42, 0.14), dark: (0.74, 0.57, 0.33))
    static let critical = dynamic(light: (0.72, 0.32, 0.32), dark: (0.80, 0.42, 0.42))

    private static func dynamic(light: (CGFloat, CGFloat, CGFloat), dark: (CGFloat, CGFloat, CGFloat)) -> Color {
        Color(nsColor: NSColor(name: nil) { appearance in
            let isDark = appearance.bestMatch(from: [.darkAqua, .aqua]) == .darkAqua
            let c = isDark ? dark : light
            return NSColor(srgbRed: c.0, green: c.1, blue: c.2, alpha: 1)
        })
    }
}

struct MeterRow: View {
    let w: UsageWindow
    let now: Date
    @EnvironmentObject private var loc: Localization

    private var titleKey: String {
        switch w.id {
        case "fiveHour": return "window.fiveHour"
        case "week": return "window.week"
        case "month": return "window.month"
        default: return w.id
        }
    }

    private var statusColor: Color {
        switch w.level {
        case .CRITICAL: return UsagePalette.critical
        case .WARNING: return UsagePalette.warning
        case .NORMAL: return UsagePalette.normal
        }
    }

    private var resetsAt: Date {
        Date(timeIntervalSince1970: Double(w.resetsAtEpochMillis) / 1000.0)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(loc.t(titleKey))
                    .font(.system(size: 12, weight: .semibold))
                Spacer(minLength: 8)
                Text("\(w.usedFormatted) / \(w.limitFormatted)")
                    .font(.system(size: 11).monospacedDigit())
                    .foregroundStyle(.secondary)
                Text("\(w.percent)%")
                    .font(.system(size: 11, weight: .semibold).monospacedDigit())
                    .foregroundStyle(statusColor)
                    .frame(minWidth: 32, alignment: .trailing)
            }
            ProgressView(value: w.progress)
                .progressViewStyle(.linear)
                .tint(statusColor)
            HStack(spacing: 4) {
                Label(loc.t("meter.resets", loc.date(resetsAt, dateStyle: .abbreviated, timeStyle: .shortened)), systemImage: "clock")
                    .font(.system(size: 10))
                    .foregroundStyle(.tertiary)
                Spacer(minLength: 4)
                Text(
                    TimeFormatter().formatRemaining(
                        fromEpochMillis: Int64(now.timeIntervalSince1970 * 1000),
                        toEpochMillis: w.resetsAtEpochMillis,
                        language: loc.language.rawValue,
                    )
                )
                .font(.system(size: 10).monospacedDigit())
                .foregroundStyle(statusColor)
            }
        }
    }
}

struct PanelView: View {
    @ObservedObject var model: StatusModel
    @EnvironmentObject private var loc: Localization
    @State private var showSettings = false

    var body: some View {
        Group {
            if showSettings {
                SettingsView(model: model, showSettings: $showSettings)
            } else {
                statusContent
            }
        }
        .padding(14)
        .frame(width: 340)
    }

    private var statusContent: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("OpenCode Go").font(.headline)
                    if let e = model.endsAt {
                        Text(loc.t("period.until", loc.date(e, dateStyle: .abbreviated, timeStyle: .omitted)))
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer()
                if model.canceled {
                    Text(loc.t("status.cancelled"))
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(UsagePalette.critical)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(UsagePalette.critical.opacity(0.14), in: Capsule())
                }
            }

            if let err = model.error {
                Label(loc.message(for: err), systemImage: "exclamationmark.triangle.fill")
                    .font(.caption)
                    .foregroundStyle(UsagePalette.warning)
            }

            VStack(alignment: .leading, spacing: 12) {
                ForEach(model.windows, id: \.id) { w in
                    MeterRow(w: w, now: model.now)
                }
            }

            if !model.windows.isEmpty {
                Text(loc.t(model.extraUsage ? "extra.on" : "extra.off"))
                    .font(.caption2).foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            Divider()

            HStack(spacing: 6) {
                if let t = model.lastUpdated {
                    let stale = model.error != nil && !model.windows.isEmpty
                    let time = loc.date(t, dateStyle: .omitted, timeStyle: .shortened)
                    Text(stale ? loc.t("stale.at", time) : loc.t("updated.at", time))
                        .font(.caption2).monospacedDigit()
                        .foregroundStyle(stale ? AnyShapeStyle(UsagePalette.warning) : AnyShapeStyle(.tertiary))
                }
                Spacer()
                iconButton("safari", loc.t("action.openConsole")) {
                    if let url = URL(string: "https://opencode.ai/console") {
                        NSWorkspace.shared.open(url)
                    }
                }
                iconButton("arrow.clockwise", loc.t("action.refresh")) { model.refresh() }
                iconButton("gearshape", loc.t("action.settings")) { showSettings = true }
            }
        }
    }

    private func iconButton(_ symbol: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 12, weight: .medium))
                .frame(width: 22, height: 22)
                .contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .foregroundStyle(.secondary)
        .help(label)
        .accessibilityLabel(label)
    }
}

struct SettingsView: View {
    @ObservedObject var model: StatusModel
    @EnvironmentObject private var loc: Localization
    @Binding var showSettings: Bool
    @State private var keyAtOpen = ""
    @State private var updateStatus: String?
    @State private var latestRelease: LatestRelease?
    @State private var checkingUpdates = false

    private var appVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0.1.0"
    }

    private func checkUpdates() {
        guard !checkingUpdates else { return }
        checkingUpdates = true
        updateStatus = nil
        latestRelease = nil
        Task {
            let result = await UpdateChecker.latest(currentVersion: appVersion)
            switch result {
            case .available(let release):
                latestRelease = release
                updateStatus = loc.t("updates.available", release.tag)
            case .upToDate:
                updateStatus = loc.t("updates.upToDate")
            case .failed:
                updateStatus = loc.t("updates.failed")
            }
            checkingUpdates = false
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 6) {
                Button {
                    showSettings = false
                    if model.apiKey != keyAtOpen { model.refresh() }
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 12, weight: .medium))
                        .frame(width: 22, height: 22)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .foregroundStyle(.secondary)
                .help(loc.t("action.back"))
                .accessibilityLabel(loc.t("action.back"))
                Text(loc.t("settings.title")).font(.headline)
                Spacer()
            }

            Divider()

            VStack(alignment: .leading, spacing: 8) {
                Text(loc.t("settings.account")).font(.system(size: 12, weight: .semibold))

                if model.signedIn {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(loc.t("settings.signedIn")).font(.caption)
                        if let email = model.oauthEmail, !email.isEmpty {
                            Text(email).font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                    Button(loc.t("settings.signOut")) { model.signOut() }
                        .controlSize(.small)
                } else if let device = model.deviceLogin {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(loc.t("settings.deviceCode")).font(.caption)
                        Text(device.userCode)
                            .font(.system(size: 20, weight: .bold, design: .monospaced))
                            .textSelection(.enabled)
                        Text(device.verificationUrl)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .textSelection(.enabled)
                            .fixedSize(horizontal: false, vertical: true)
                        HStack(spacing: 8) {
                            Button(loc.t("settings.openPage")) {
                                if let url = URL(string: device.verificationUrl) {
                                    NSWorkspace.shared.open(url)
                                }
                            }
                            Button(loc.t("settings.cancel")) { model.cancelSignIn() }
                        }
                        .controlSize(.small)
                        HStack(spacing: 6) {
                            ProgressView().controlSize(.small)
                            Text(loc.t("settings.signingIn"))
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                    }
                } else if model.signInPending {
                    HStack(spacing: 6) {
                        ProgressView().controlSize(.small)
                        Text(loc.t("settings.signingIn"))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                } else {
                    Button(loc.t("settings.signIn")) { model.startSignIn() }
                        .controlSize(.small)
                }

                if let err = model.signInError {
                    Text(loc.t("settings.signInError", loc.oauthError(err)))
                        .font(.caption2)
                        .foregroundStyle(UsagePalette.critical)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }

            Divider()

            HStack {
                Text(loc.t("settings.language")).font(.system(size: 12, weight: .semibold))
                Spacer()
                Picker(loc.t("settings.language"), selection: $loc.language) {
                    ForEach(AppLanguage.allCases) { lang in
                        Text(lang.title).tag(lang)
                    }
                }
                .labelsHidden()
                .pickerStyle(.menu)
                .fixedSize()
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(loc.t("settings.menuBar")).font(.system(size: 12, weight: .semibold))
                    Spacer()
                    Picker(loc.t("settings.menuBar"), selection: $model.menuBarFormat) {
                        ForEach(MenuBarFormat.allCases) { format in
                            Text(loc.t(format.titleKey)).tag(format)
                        }
                    }
                    .labelsHidden()
                    .pickerStyle(.menu)
                    .fixedSize()
                }
                Text(loc.t("menubar.hint"))
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            VStack(alignment: .leading, spacing: 4) {
                Toggle(loc.t("settings.alerts"), isOn: Binding(
                    get: { model.thresholdAlerts },
                    set: { model.setThresholdAlerts($0) }
                ))
                .font(.system(size: 12, weight: .semibold))
                Text(loc.t("alerts.hint"))
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text(loc.t("settings.apiKey")).font(.system(size: 12, weight: .semibold))
                SecureField(loc.t("settings.apiKey.placeholder"), text: $model.apiKey)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { model.refresh() }
                Text(loc.t("settings.apiKey.hint"))
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            HStack {
                Text(loc.t("settings.refresh")).font(.system(size: 12, weight: .semibold))
                Spacer()
                Picker(loc.t("settings.refresh"), selection: $model.refreshInterval) {
                    ForEach(StatusModel.refreshOptions) { opt in
                        Text(loc.t(opt.key)).tag(opt.seconds)
                    }
                }
                .labelsHidden()
                .pickerStyle(.menu)
                .fixedSize()
            }

            Divider()

            VStack(alignment: .leading, spacing: 6) {
                Text(loc.t("settings.about")).font(.system(size: 12, weight: .semibold))
                Text(loc.t("settings.version", appVersion))
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
                HStack(spacing: 8) {
                    Button(loc.t("updates.check")) { checkUpdates() }
                        .controlSize(.small)
                        .disabled(checkingUpdates)
                    if let release = latestRelease {
                        Button(loc.t("updates.download", release.tag)) {
                            NSWorkspace.shared.open(release.url)
                        }
                        .controlSize(.small)
                    }
                }
                if let status = updateStatus {
                    Text(status)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .onAppear { keyAtOpen = model.apiKey }
    }
}

@main
struct OpenCodeGoApp: App {
    @StateObject private var model = StatusModel()
    @StateObject private var loc = Localization()

    var body: some Scene {
        MenuBarExtra {
            PanelView(model: model)
                .environmentObject(loc)
        } label: {
            MenuBarLabelView(model: model)
        }
        .menuBarExtraStyle(.window)
    }
}
