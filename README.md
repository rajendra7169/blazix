<div align="center">

<img src="docs/assets/logo.png" width="112" alt="Blazix logo: a flame running into a play button" />

# Blazix

**A free, open-source video player. No ads, no tracking, no account needed.**

<a href="https://github.com/rajendra7169/blazix/releases/latest"><img src="docs/assets/buttons/get-android.png" width="150" alt="Download for Android" /></a> <a href="https://github.com/rajendra7169/blazix/releases/latest"><img src="docs/assets/buttons/get-iphone.png" width="150" alt="Download for iPhone" /></a> <a href="https://github.com/rajendra7169/blazix/releases/latest"><img src="docs/assets/buttons/get-linux.png" width="150" alt="Download for Linux" /></a>

[![Release](https://img.shields.io/github/v/release/rajendra7169/blazix?color=FF7A1A&label=release)](https://github.com/rajendra7169/blazix/releases/latest)
[![License](https://img.shields.io/badge/license-GPL--3.0-FF7A1A.svg)](LICENSE)
![Android](https://img.shields.io/badge/Android-8.0%2B-FF7A1A)
![iPhone](https://img.shields.io/badge/iPhone-iOS%2017%2B-FF7A1A)
![Linux](https://img.shields.io/badge/Linux-deb%20%7C%20AppImage-FF7A1A)

</div>

<p align="center">
<img src="docs/assets/screens/1-home.png" width="24%" alt="Home with videos picked for you" />
<img src="docs/assets/screens/2-watch.png" width="24%" alt="A video playing, with its channel and Up next" />
<img src="docs/assets/screens/3-shorts.png" width="24%" alt="Shorts in a feed of their own" />
<img src="docs/assets/screens/4-music.png" width="24%" alt="Music with new releases, charts and moods" />
</p>
<p align="center">
<img src="docs/assets/screens/5-channel.png" width="24%" alt="A channel's page" />
<img src="docs/assets/screens/6-library.png" width="24%" alt="Library with history, playlists and downloads" />
<img src="docs/assets/screens/7-look.png" width="24%" alt="Look and feel with a live preview" />
<img src="docs/assets/screens/8-settings.png" width="24%" alt="Settings" />
</p>

## Features

**Watching**
- Any quality the video has, up to 4K, 60 fps and HDR, with separate defaults for Wi-Fi and mobile data
- Popup player and picture in picture, background play and a sleep timer
- One player over the whole app: browse with the video in the mini player without losing your place
- Chapters, captions, live streams with live chat, and a practice loop for any part of a video

**Offline**
- Downloads at any quality, kept inside the app and played from there
- Offline picks and offline Shorts, ready for when you have no connection

**Shorts, your way**
- Their own tab with a daily limit, or hidden everywhere with one switch
- Time watched as charts, a break reminder and a bedtime reminder

**Yours**
- Look & feel: light, dark or system, pure black, colour from what's playing or an accent you pick, and a style for every part of the player
- Signing in is optional. History, likes, playlists and follows live on your device; signing in adds your own recommendations and subscriptions
- New video alerts and reminders for the channels you follow
- Watch together with a room code, and cast to a TV
- What song is this? Recognise the music in a video or around you
- Sponsor skipping from [SponsorBlock](https://sponsor.ajay.app) and dislike counts from [Return YouTube Dislike](https://returnyoutubedislike.com), both optional
- Backups of everything you keep, in one file

## Download

Every version is on the [Releases](https://github.com/rajendra7169/blazix/releases/latest) page.

| Platform | File | Needs |
|---|---|---|
| Android | `blazix-<version>.apk` | Android 8.0 or newer |
| iPhone and iPad | `blazix-<version>.ipa` | iOS 17 or newer, installed with SideStore, AltStore or another sideloading app |
| Linux | `blazix_<version>_amd64.deb` | Ubuntu 24.04 or newer, Debian 13 or newer, or a system built on them (Linux Mint 22, Pop!_OS 24.04, Zorin OS 18) |
| Linux | `blazix-<version>-linux-x86_64.AppImage` | Fedora 39 or newer, Arch, openSUSE Tumbleweed and other Linux systems from 2023 on, with VLC installed |

On Ubuntu and Debian, install it with `sudo apt install ./blazix_<version>_amd64.deb`, so apt also brings the VLC engine Blazix plays videos with. Elsewhere, install VLC from your system's packages, then make the AppImage runnable (`chmod +x`) and open it.

The apps check for new versions themselves and show what's new before you update. Nothing is ever forced.

Found a problem? Open **Report a bug** on the account page or in Settings, copy the report, and add it to a new [issue](https://github.com/rajendra7169/blazix/issues).

## Building

There are no CI workflows in this repository. Each package is built on our own machines with JDK 21:

| Package | Command |
|---|---|
| Android | `./gradlew :android:assembleRelease` |
| Linux | `./gradlew :desktop:packageDeb` |
| iPhone | on Codemagic, from `codemagic.yaml` |

| Folder | What |
|---|---|
| `core/` | The engine shared by every app: the video service client, downloads and data (Kotlin Multiplatform) |
| `ui/` | Screens shared by Android and computers (Compose Multiplatform) |
| `android/` | The Android app |
| `desktop/` | The computer app (Compose Desktop with libVLC) |
| `ios/` | The iPhone app (SwiftUI) |
| `docs/` | Decisions, the feature list and how updates work |

## Thank you

| Project | Used for |
|---|---|
| [libVLC](https://www.videolan.org/vlc/libvlc.html) by VideoLAN and the VLC authors (LGPL-2.1) | Playing video on computers |
| [SongRec](https://github.com/marin-m/SongRec) by Marin M. (GPL-3.0) | The song signature, ported to Kotlin |
| [MusicRecognizer](https://github.com/aleksey-saenko/MusicRecognizer) by Aleksey Saenko (GPL-3.0) | The recognition flow, by way of the [Blazify](https://github.com/rajendra7169/blazify) music app |
| [SponsorBlock](https://sponsor.ajay.app) (data under CC BY-NC-SA 4.0) | Sponsor segments to skip |
| [Return YouTube Dislike](https://returnyoutubedislike.com) | Dislike counts |
| [LRCLIB](https://lrclib.net) | Song lyrics |
| Bricolage Grotesque and Instrument Sans (SIL Open Font License) | The app's fonts, licences in `licenses/fonts` |

And the open-source libraries the apps are built on: Jetpack Compose, Compose Multiplatform, Media3, Ktor, Coil, QuickJS and Kotlin.

## More from the developer

- [Blazify](https://github.com/rajendra7169/blazify): music with no ads, and a YouTube Music client
- [Blazbuds](https://github.com/rajendra7169/blazbuds): control your wireless earbuds
- [Fitevo](https://github.com/rajendra7169/fitevo): fitness, food and workouts with AI

## Disclaimer

Blazix is an independent project. It is not affiliated with, funded, authorized or endorsed by Google LLC, YouTube or any video service, and it uses none of their logos. All trademarks belong to their respective owners. Blazix stores no videos: everything is streamed from the service when you watch it, or kept inside the app on your own device when you download it.

## Licence

GPL-3.0. See [LICENSE](LICENSE).

Copyright (C) 2026 Rajendra Pandey
