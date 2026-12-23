import SwiftUI

// MARK: - API model

struct MeterJSON: Codable {
    let resetsAt: String
    let limitMicroCents: String
    let usedMicroCents: String
}

struct AccessJSON: Codable {
    let startsAt: String
    let endsAt: String
    let cancelAtPeriodEnd: Bool
    let meters: [String: MeterJSON]
}

struct StatusJSON: Codable {
    let product: String
    let cancelAtPeriodEnd: Bool
    let useBalance: Bool?
    let access: AccessJSON
}

struct WindowInfo: Identifiable {
    let id: String
    let titleKey: String
    let limit: Double
    let used: Double
    let resets: Date

    var pct: Double { limit > 0 ? used / limit : 0 }

    func money(_ v: Double) -> String {
        String(format: v.truncatingRemainder(dividingBy: 1) == 0 ? "$%.0f" : "$%.2f", v)
    }
}

enum StatusError: Error {
    case notConfigured
    case invalidKey
    case server(Int)
    case other(String)
}

// MARK: - ViewModel

@MainActor
final class StatusModel: ObservableObject {
    static let apiKeyKey = "apiKey"
    static let refreshIntervalKey = "refreshInterval"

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
    ]

    @Published var windows: [WindowInfo] = []
    @Published var endsAt: Date?
    @Published var canceled = false
    @Published var extraUsage = false
    @Published var error: StatusError?
    @Published var lastUpdated: Date?

    @Published var apiKey: String {
        didSet { UserDefaults.standard.set(apiKey, forKey: Self.apiKeyKey) }
    }

    @Published var refreshInterval: TimeInterval {
        didSet {
            UserDefaults.standard.set(refreshInterval, forKey: Self.refreshIntervalKey)
            scheduleTimer()
        }
    }

    var menuLabel: String {
        if let m = windows.first(where: { $0.id == "month" }) {
            return "OC \(Int((m.pct * 100).rounded()))%"
        }
        return "OC"
    }

    private var timer: Timer?

    init() {
        let stored = UserDefaults.standard.double(forKey: Self.refreshIntervalKey)
        refreshInterval = stored > 0 ? stored : 1800
        apiKey = UserDefaults.standard.string(forKey: Self.apiKeyKey) ?? ""
        refresh()
        scheduleTimer()
    }

    private func scheduleTimer() {
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: refreshInterval, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.refresh() }
        }
    }

    func refresh() {
        Task {
            do {
                let typed = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
                let key = typed.isEmpty ? try Self.loadKey() : typed
                var req = URLRequest(url: URL(string: "https://opencode.ai/console/api/go/status")!)
                req.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
                req.timeoutInterval = 20
                let (data, resp) = try await URLSession.shared.data(for: req)
                guard let http = resp as? HTTPURLResponse else {
                    throw URLError(.badServerResponse)
                }
                if http.statusCode == 401 { throw StatusError.invalidKey }
                guard http.statusCode == 200 else {
                    throw StatusError.server(http.statusCode)
                }
                let status = try JSONDecoder().decode(StatusJSON.self, from: data)
                let mc = 100_000_000.0
                let titles: [(id: String, key: String)] = [
                    ("fiveHour", "window.fiveHour"),
                    ("week", "window.week"),
                    ("month", "window.month"),
                ]
                var ws: [WindowInfo] = []
                for (k, titleKey) in titles {
                    guard let m = status.access.meters[k] else { continue }
                    ws.append(WindowInfo(
                        id: k, titleKey: titleKey,
                        limit: Double(m.limitMicroCents)! / mc,
                        used: Double(m.usedMicroCents)! / mc,
                        resets: Self.parse(m.resetsAt)))
                }
                self.windows = ws
                self.endsAt = Self.parse(status.access.endsAt)
                self.canceled = status.access.cancelAtPeriodEnd
                self.extraUsage = status.useBalance ?? false
                self.lastUpdated = Date()
                self.error = nil
            } catch let err as StatusError {
                self.error = err
                if self.windows.isEmpty { self.menuLabelForceError() }
            } catch {
                self.error = .other(error.localizedDescription)
                if self.windows.isEmpty { self.menuLabelForceError() }
            }
        }
    }

    private func menuLabelForceError() {
        objectWillChange.send()
    }

    static func parse(_ iso: String) -> Date {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f.date(from: iso)
            ?? ISO8601DateFormatter().date(from: iso)
            ?? Date()
    }

    static func loadKey() throws -> String {
        let url = FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent(".zcode/v2/provider_config.json")
        if let data = try? Data(contentsOf: url),
           let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let cfg = root["config"] as? [String: Any],
           let rules = cfg["providerConfigRules"] as? [String: Any],
           let list = rules["providerRules"] as? [[String: Any]] {
            for r in list where r["providerId"] as? String == "opencode-go-chat" {
                if let c = r["config"] as? [String: Any],
                   let a = c["access"] as? [String: Any],
                   let k = a["apiKey"] as? String, !k.isEmpty { return k }
            }
        }
        throw StatusError.notConfigured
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
    let w: WindowInfo
    @EnvironmentObject private var loc: Localization

    private var statusColor: Color {
        if w.pct >= 0.9 { return UsagePalette.critical }
        if w.pct >= 0.7 { return UsagePalette.warning }
        return UsagePalette.normal
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(loc.t(w.titleKey))
                    .font(.system(size: 12, weight: .semibold))
                Spacer(minLength: 8)
                Text("\(w.money(w.used)) / \(w.money(w.limit))")
                    .font(.system(size: 11).monospacedDigit())
                    .foregroundStyle(.secondary)
                Text("\(Int((w.pct * 100).rounded()))%")
                    .font(.system(size: 11, weight: .semibold).monospacedDigit())
                    .foregroundStyle(statusColor)
                    .frame(minWidth: 32, alignment: .trailing)
            }
            ProgressView(value: min(w.pct, 1))
                .progressViewStyle(.linear)
                .tint(statusColor)
            Label(loc.t("meter.resets", loc.date(w.resets, dateStyle: .abbreviated, timeStyle: .shortened)), systemImage: "clock")
                .font(.system(size: 10))
                .foregroundStyle(.tertiary)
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
                ForEach(model.windows) { w in
                    MeterRow(w: w)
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
                    Text(loc.t("updated.at", loc.date(t, dateStyle: .omitted, timeStyle: .shortened)))
                        .font(.caption2).monospacedDigit().foregroundStyle(.tertiary)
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
            Text(model.menuLabel)
        }
        .menuBarExtraStyle(.window)
    }
}
