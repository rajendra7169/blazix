# Decisions

Settled choices, newest last. Change one only on purpose, and note why here.

## 2026-10-18: the start

- **What it is:** a video client written from scratch with its own UI, not a
  fork. It has no ads, a popup player, and offline viewing at any quality.
- **Name:** Blazix for now. Not "BlazeTube" or "BlazTube", and no "Tube" in
  the name at all.
- **App ID:** `com.blazify.video` everywhere (Android package, iOS bundle,
  desktop), so a rename only touches the display name and icon.
- **Offline works inside the app only.** No MP4 or other files are saved to
  the gallery or to shared storage. Downloads live in the app's private storage
  and play only inside the app, the same way Blazify does. Video-only and
  audio-only streams are kept separately and played together, so every quality
  works without muxing.
- **Apps:**
  - Android: native, Kotlin + Jetpack Compose.
  - iPhone: native, Swift + SwiftUI.
  - Windows and Linux: one Kotlin + Compose Desktop app.
  - `core/` is the engine: the video service client, downloads and data, written
    once in Kotlin Multiplatform and used by all three apps. The iPhone app
    calls it as a compiled framework. Every UI stays native.
- **Order:** every feature is built for Android and iPhone in the same step,
  never one platform first. Desktop follows as closely as it can.
- **Repository:** this one repo for every platform, private on GitHub while
  being built, made public at the first beta.
- **No CI workflows.**
  - The Windows installer is built in a VM.
  - The `.deb` and other Linux packages are built locally.
  - No `.exe`, and no link to one, ever goes to GitHub.
  - Downloads are offered through links on the website.
- **Keeping clear of takedowns:**
  - No copyrighted songs, artists or videos in tests, screenshots or docs.
  - No video service logos or colours.
  - The code that talks to the video service is written here, by us. No other
    client's library, extractor or server is used.
- **Commits:** authored as Rajendra Pandey and SSH-signed.

## 2026-10-18: how we work

- **Ours:** the UI, the engine and every part that talks to the video service
  are written here.
- **Libraries:** the best open-source libraries and the platforms' own toolkits
  are used wherever they help.
- **Never:** no code copied or ported from another video app, and no other
  app's library.
- **No other app's name** appears in the code, the UI or the docs. The only
  exception is a credit that a licence requires.
- **Small steps.** Each task is short, ends in its own commit, and is pushed.
  Nothing runs for long unattended.

## 2026-10-18: design direction

- **Short videos are in**, with their own tab. The daily limit shows on the
  feed, and one switch hides them everywhere.
- **First design direction:** a near-black background, one ember accent, large
  rounded cards, small smooth animations that switch off when the phone asks
  for reduced motion, and five tabs: Home, Shorts, Explore, Offline, Library.
  Settings are grouped, searchable, and each row shows its current value.
