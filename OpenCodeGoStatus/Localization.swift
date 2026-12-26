import SwiftUI

enum AppLanguage: String, CaseIterable, Identifiable {
    case en
    case ru

    var id: String { rawValue }

    var title: String {
        switch self {
        case .en: return "English"
        case .ru: return "Русский"
        }
    }
}

final class Localization: ObservableObject {
    private static let languageKey = "language"

    @Published var language: AppLanguage {
        didSet {
            UserDefaults.standard.set(language.rawValue, forKey: Self.languageKey)
            bundle = Self.loadBundle(for: language)
        }
    }

    private var bundle: Bundle

    init() {
        let saved = UserDefaults.standard.string(forKey: Self.languageKey)
        let initial = saved.flatMap(AppLanguage.init(rawValue:)) ?? Self.systemLanguage
        language = initial
        bundle = Self.loadBundle(for: initial)
    }

    private static var systemLanguage: AppLanguage {
        let preferred = Locale.preferredLanguages.first ?? "en"
        return preferred.hasPrefix("ru") ? .ru : .en
    }

    private static func loadBundle(for language: AppLanguage) -> Bundle {
        if let path = Bundle.main.path(forResource: language.rawValue, ofType: "lproj"),
           let localized = Bundle(path: path) {
            return localized
        }
        return .main
    }

    var locale: Locale { Locale(identifier: language.rawValue) }

    func t(_ key: String) -> String {
        bundle.localizedString(forKey: key, value: nil, table: "Localizable")
    }

    func t(_ key: String, _ args: CVarArg...) -> String {
        String(format: bundle.localizedString(forKey: key, value: nil, table: "Localizable"), arguments: args)
    }

    func date(_ date: Date, dateStyle: Date.FormatStyle.DateStyle, timeStyle: Date.FormatStyle.TimeStyle) -> String {
        date.formatted(Date.FormatStyle(date: dateStyle, time: timeStyle).locale(locale))
    }

    func oauthError(_ code: String) -> String {
        switch code {
        case "expired_token": return t("oauth.error.expiredToken")
        case "access_denied": return t("oauth.error.accessDenied")
        case "invalid_grant": return t("oauth.error.invalidGrant")
        case "slow_down": return t("oauth.error.slowDown")
        default: return code
        }
    }

    func message(for error: StatusError) -> String {
        switch error {
        case .notConfigured: return t("error.notConfigured")
        case .invalidKey: return t("error.invalidKey")
        case .sessionExpired: return t("error.sessionExpired")
        case .noGoSubscription: return t("error.noGo")
        case .invalidResponse: return t("error.invalidResponse")
        case .server(let code): return t("error.server", code)
        case .other(let detail): return t("error.other", detail)
        }
    }
}
