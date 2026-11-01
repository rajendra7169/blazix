# Blazix

A video player for Android, iPhone, Windows and Linux: no ads, offline viewing
inside the app at any quality, and a popup player.

*Blazix is a working name. The app ID is `com.blazify.video` on every platform,
so the name can change without anyone reinstalling.*

## Layout

| Folder | What | Language |
|---|---|---|
| `android/` | The Android app | Kotlin + Jetpack Compose |
| `ios/` | The iPhone app | Swift + SwiftUI |
| `desktop/` | One app for Windows and Linux | Kotlin + Compose Desktop |
| `core/` | Video service client shared by Android and desktop | Kotlin |
| `docs/` | Decisions and plans | Markdown |

## Building

There are no CI workflows in this repository. Each package is built where it
belongs:

- Android APK and Linux packages: on the development machine.
- Windows installer: in a Windows VM with Java 21, by `tools\windows\build.ps1`,
  and never uploaded to GitHub. No Android SDK is needed for it.
- iPhone: on Codemagic.

## Licence

GPL-3.0. See [LICENSE](LICENSE).

On computers, videos play through libVLC, by VideoLAN and the VLC authors. The Windows installer carries it, unchanged,
with its licences and where its source is; the Linux package has apt install it.

Copyright (C) 2026 Rajendra Pandey
