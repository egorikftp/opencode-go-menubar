# OpenCodeGoStatus

A tiny macOS menu bar app that shows your **OpenCode Go** usage limits at a glance.

## Features

- Menu bar label with the current monthly usage, e.g. `OC 42%`
- Usage windows: **5 hours**, **Week**, **Month** — spent / limit, percentage, reset time
- Color-coded progress (green → yellow at 70% → red at 90%)
- Subscription period end date, cancelled status, Extra Usage on/off
- Manual refresh, open console, configurable auto-refresh (5 min – 1 hour)
- English and Russian UI
- No Dock icon (`LSUIElement`)

## Requirements

- macOS 13.0 or later
- Xcode 15+

## Build & Run

Open `OpenCodeGoStatus.xcodeproj` in Xcode and run the `OpenCodeGoStatus` scheme, or from the terminal:

```sh
xcodebuild -project OpenCodeGoStatus.xcodeproj -scheme OpenCodeGoStatus -configuration Release build
```

## API key

The app needs an API key from OpenCode Go:

1. Open **Settings** → **API key** and paste it (stored in `UserDefaults`), **or**
2. Leave the field empty — the key is read from `~/.zcode/v2/provider_config.json` (provider `opencode-go-chat`).

## Privacy

No keys are bundled with the app. The key is only sent as `Authorization: Bearer <key>` to:

```
https://opencode.ai/console/api/go/status
```

## License

[MIT](LICENSE) © 2026 Yahor
