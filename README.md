# OpenCodeGoStatus

Apps that show your **OpenCode Go** usage limits at a glance: a macOS menu bar app and an Android home-screen widget.

## Features

- Usage windows: **5 hours**, **Week**, **Month** — spent / limit, percentage, reset time
- Color-coded progress (green → yellow at 70% → red at 90%)
- Subscription period end date, cancelled status, Extra Usage on/off
- Manual refresh, open console, configurable auto-refresh
- English and Russian UI

### macOS

- Menu bar label with the current monthly usage, e.g. `OC 42%`
- Auto-refresh every 5, 15, 30 or 60 minutes
- No Dock icon (`LSUIElement`)

### Android

- Jetpack Glance home-screen widget (2×4 and larger, resizable): all three usage windows, reset times on taller layouts, refresh / console / settings actions
- Settings screen (Jetpack Compose Material 3): API key, language (system / English / Russian), refresh frequency (once a day by default, plus 15 min, 30 min, 1 hour, 3 hours), live usage card
- Offline cache of the last successful response: if a refresh fails, the widget keeps showing the last known values marked as old data; widget refresh via WorkManager
- Package `com.egoriku.opencodegostatus`, Android 8.0+ (API 26)

## Project structure

- `OpenCodeGoStatus/` — macOS SwiftUI app
- `OpenCodeGoStatus.xcodeproj` — Xcode project; a build phase runs Gradle to embed the shared module
- `shared/` — Kotlin Multiplatform module with pure domain logic (models, thresholds, micro-cent money formatting, status JSON parsing) shared by macOS (via Kotlin Swift export, module `OpenCodeGoDomain`) and Android
- `android/` — Gradle root with `:app` (Compose settings + Glance widget) and `:shared` (mapped to `../shared`)

Network calls stay native on each platform (`URLSession` on macOS, `HttpURLConnection` on Android); both feed the raw JSON into the shared `StatusParser`.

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
```

## API key

Both apps need an API key from OpenCode Go:

1. Open Settings → **API key** and paste it, **or**
2. On macOS, leave the field empty — the key is read from `~/.zcode/v2/provider_config.json` (provider `opencode-go-chat`).

On Android the key is stored in app-private `SharedPreferences`.

## Privacy

No keys are bundled with the app. The key is only sent as `Authorization: Bearer <key>` to:

```
https://opencode.ai/console/api/go/status
```

## License

[MIT](LICENSE) © 2026 Yahor
