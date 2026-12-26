# OpenCodeGoStatus

Apps that show your **OpenCode Go** usage limits at a glance: a macOS menu bar app and an Android home-screen widget.

![OpenCode Go — macOS menu bar app, Android home-screen widget and Android settings](docs/screenshots/overview.png)

<sub>More screenshots: [macOS panel](docs/screenshots/macos-panel.png), [Android widget](docs/screenshots/android-widget.png), [Android settings](docs/screenshots/android-settings.png).</sub>

## Features

- Usage windows: **5 hours**, **Week**, **Month** — spent / limit, percentage, reset time
- Color-coded progress (green → yellow at 70% → red at 90%)
- Subscription period end date, cancelled status, Extra Usage on/off
- Manual refresh, open console, configurable auto-refresh
- English and Russian UI

### macOS

- Menu bar label format: progress rings with percentages for 5h / week / month (default), compact numbers (`4/82/71%`) or monthly only (`OC 71%`)
- Auto-refresh every 5, 15, 30 or 60 minutes, or once a day (default)
- No Dock icon (`LSUIElement`)

### Android

- Jetpack Glance home-screen widget (2×4 and larger, resizable): all three usage windows, reset times on taller layouts, refresh / console / settings actions
- Settings screen (Jetpack Compose Material 3): OpenCode sign-in (OAuth device flow) with API key fallback, language (system / English / Russian), refresh frequency (once a day by default, plus 15 min, 30 min, 1 hour, 3 hours), live usage card
- Offline cache of the last successful response: if a refresh fails, the widget keeps showing the last known values marked as old data; widget refresh via WorkManager
- Package `com.egoriku.opencodegostatus`, Android 8.0+ (API 26)

## Project structure

- `OpenCodeGoStatus/` — macOS SwiftUI app
- `OpenCodeGoStatus.xcodeproj` — Xcode project; a build phase runs Gradle to embed the shared module
- `shared/` — Kotlin Multiplatform module with pure domain logic (models, thresholds, micro-cent money formatting, status JSON parsing, OAuth device-flow response parsing) shared by macOS (via Kotlin Swift export, module `OpenCodeGoDomain`) and Android
- `android/` — Gradle root with `:app` (Compose settings + Glance widget) and `:shared` (mapped to `../shared`)

Network calls stay native on each platform (`URLSession` on macOS, `HttpURLConnection` on Android); both feed raw JSON into the shared `StatusParser` and `AuthParser`.

## Requirements

- macOS 15.0 or later (required by Kotlin Swift export)
- Xcode 16+
- JDK 17+ (JDK 21/25 works; Xcode run phase uses `JAVA_HOME` or `/usr/libexec/java_home`)
- Android SDK with API 37.1 platform and build-tools for the Android app

## Build & Run

### macOS

Open `OpenCodeGoStatus.xcodeproj` in Xcode and run the `OpenCodeGoStatus` scheme (the first build invokes `./android/gradlew -p android :shared:embedSwiftExportForXcode`), or from the terminal:

```sh
xcodebuild -project OpenCodeGoStatus.xcodeproj -scheme OpenCodeGoStatus -configuration Release build
```

### Android

```sh
./android/gradlew -p android :app:assembleDebug
```

The debug APK is written to `android/app/build/outputs/apk/debug/`. Install with `adb install -r <apk>`.

### Shared tests

```sh
./android/gradlew -p android :shared:jvmTest
./android/gradlew -p android :app:testDebugUnitTest
```

## Release signing

By default CI release builds are signed with the Android debug key and ad-hoc macOS signing so they stay installable without repository secrets. To publish production-signed artifacts, add repository secrets:

- Android: `ANDROID_KEYSTORE_BASE64` (base64 of the release `.jks`), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
- macOS: `MACOS_CERTIFICATE_P12_BASE64`, `MACOS_CERTIFICATE_PASSWORD`, `MACOS_TEAM_ID`, plus optional `MACOS_NOTARY_APPLE_ID` and `MACOS_NOTARY_PASSWORD` for notarization.

Locally the release keystore can be supplied with Gradle properties: `-PreleaseKeystorePath=... -PreleaseKeystorePassword=... -PreleaseKeyAlias=... -PreleaseKeyPassword=...`.

## Authentication

Both apps sign in with your OpenCode account by default, using the OAuth 2.0 device authorization flow (RFC 8628):

1. Open Settings → **Sign in with OpenCode**.
2. The browser opens the OpenCode device page; confirm the code shown in Settings.
3. The app stores the access and refresh tokens, refreshes the access token before expiry, and retries a rejected request once after refreshing.

Alternatively, paste an OpenCode Go **API key (fallback)** in Settings. OAuth is used first when connected; the API key is used when OAuth is not connected or the OAuth session is rejected. Network and server errors do not silently switch accounts.

On macOS tokens and the key are stored in the local Keychain; on Android they are stored in `EncryptedSharedPreferences` backed by the Android Keystore.

## Privacy

No credentials are bundled with the app. Credentials are only sent to OpenCode:

- OAuth device flow: `https://opencode.ai/console/auth/device/code`, `/auth/device/token`, and `/api/user`
- Usage: `GET https://opencode.ai/console/api/go/status` with `Authorization: Bearer <token>` (and `x-org-id` for OAuth sessions)

## License

[MIT](LICENSE) © 2026 Yahor
