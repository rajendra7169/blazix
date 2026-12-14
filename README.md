# Blazix

**A free, open-source video player for Android, iPhone, Windows and Linux.**
No ads, offline viewing inside the app at any quality, and a popup player. No
account needed.

*Blazix is a working name. The app ID is `com.blazify.video` on every platform,
so the name can change without anyone reinstalling.*

Downloads come with the first beta, from
[rajendrapandey.info.np](https://rajendrapandey.info.np).

---

## Features

### Watching
- **Any quality the video has**, up to 4K, 60 fps and HDR, with a separate
  default for Wi-Fi and mobile data
- **Popup player and picture in picture**: keep watching while you use other apps
- **Background play**, with a sleep timer
- **One player over the whole app**: browse with the video in the mini player,
  and opening a video never loses your place
- **Chapters, captions and live streams** with live chat
- **Practice loop**: repeat any part of a video

### Offline
- **Downloads at any quality**, kept inside the app and played from there
- **Offline Shorts and offline picks** for when you have no connection

### Shorts, your way
- **Their own tab**, with a daily limit, or hide them everywhere with one switch
- **Wellbeing**: time watched as charts, a break reminder and a bedtime reminder

### Help from the community, both optional
- **Sponsor skipping** with data from [SponsorBlock](https://sponsor.ajay.app)
- **Dislike counts** from [Return YouTube Dislike](https://returnyoutubedislike.com)

### Together and on the big screen
- **Watch together**: a room code, and everyone plays in sync
- **Cast to a TV** with a code from the TV, and AirPlay on iPhone

### Yours
- **Look & Feel at the centre**: light, dark or system, pure black, colour from
  what's playing or an accent you choose, and a style for every part of the player
- **Signing in is optional**: history, likes, playlists and follows live on your
  device. Signing in only adds your own recommendations and subscriptions
- **New video alerts and reminders** for the channels you follow
- **What song is this?**: recognise the music playing in a video or around you
- **Backups** of everything you keep, in one file

---

## Layout

| Folder | What | Language |
|---|---|---|
| `android/` | The Android app | Kotlin + Jetpack Compose |
| `ios/` | The iPhone app | Swift + SwiftUI |
| `desktop/` | One app for Windows and Linux | Kotlin + Compose Desktop |
| `ui/` | Screens shared by Android and desktop | Kotlin + Compose Multiplatform |
| `core/` | The engine: video service client, downloads and data, shared by every app | Kotlin Multiplatform |
| `docs/` | Decisions and the feature list | Markdown |

## Building

There are no CI workflows in this repository. Each package is built on our own
machines:

- **Android:** `./gradlew :android:assembleRelease`
- **Linux:** `./gradlew :desktop:packageDeb` or `:desktop:packageRpm`
- **Windows:** `tools\windows\build.ps1`, with Java 21
- **iPhone:** on Codemagic, from `codemagic.yaml`

---

## Thank you

| Project | Used for |
|---|---|
| [libVLC](https://www.videolan.org/vlc/libvlc.html) by VideoLAN and the VLC authors (LGPL-2.1) | Playing video on computers. The Windows package carries it unchanged, with its licences and where its source is |
| [SongRec](https://github.com/marin-m/SongRec) by Marin M. (GPL-3.0) | The song signature, ported to Kotlin |
| [MusicRecognizer](https://github.com/aleksey-saenko/MusicRecognizer) by Aleksey Saenko (GPL-3.0) | The recognition flow, by way of the [Blazify](https://github.com/rajendra7169/blazify) music app |
| [SponsorBlock](https://sponsor.ajay.app) (data under CC BY-NC-SA 4.0) | Sponsor segments to skip |
| [Return YouTube Dislike](https://returnyoutubedislike.com) | Dislike counts |
| [LRCLIB](https://lrclib.net) | Song lyrics |
| Bricolage Grotesque and Instrument Sans (SIL Open Font License) | The app's fonts, licences in `licenses/fonts` |

And the open-source libraries the apps are built on: Jetpack Compose, Compose
Multiplatform, Media3, Ktor, Coil, QuickJS and Kotlin itself.

---

## Disclaimer

Blazix is an independent project. It is not affiliated with, funded, authorized
or endorsed by Google LLC, YouTube or any video service, and it uses none of
their logos. All trademarks belong to their respective owners. Blazix stores no
videos: everything is streamed from the service when you watch it, or kept
inside the app on your own device when you download it.

## Licence

GPL-3.0. See [LICENSE](LICENSE).

Copyright (C) 2026 Rajendra Pandey
