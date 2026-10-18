# Plan

The order of work. Each step is small, ends in its own commit, and is ticked
here when it is done.

## Phase 1: the first video plays, on Android and iPhone

The riskiest part is getting a playable stream from the service at all, so it
comes first. The UI is designed in parallel and built in phase 2.

### Engine (`core/`)

- [x] **Link parsing**: any pasted link or bare id turns into a video id.
- [x] **Network layer**: one HTTP client for every platform, with JSON,
  compression and timeouts.
- [x] **Client profiles**: the "doors" the service accepts (client name,
  version, user agent, device details), in a fixed order. They live in a table
  that can later be updated from our own server without an app update.
- [x] **Player request**: ask for one video through one door, and read the
  answer into our own models: can it play and why not, the title, channel,
  length and thumbnails, every format, and the manifest links.
- [x] **Door probe**: a developer tool that asks every door for a test video
  and reports which ones return playable links from this network.
- [x] **Format choice**: pick the best video-only and audio-only streams for a
  quality limit and the codecs the device can decode.
- [x] **Stream check**: confirm the chosen link really answers before playing.
  If it doesn't, the next door is tried.
- [x] **Door fallback**: try each door in order and keep the first one whose
  links answer through to the middle. A door that only plays the start is the
  last resort.
- [x] **Player script**: fetch the service's player script and read its
  signature timestamp.
- [x] **Script runner**: runs that script with one small embedded JavaScript
  engine, the same on every platform.

### Engine, two tracks taken in turns (decided 2026-10-18)

The `vision` door already plays whole files. From here the engine grows in
two tracks, one step of each in turn.

**Browse**, the data the real app shows:

- [x] **Search**: videos, channels, playlists and short videos, page by page.
- [x] **Video page**: likes, upload date, full description, the channel, and
  related videos.
- [x] **Captions**: the list of tracks, and one track's lines with their times.
  Automatic translation is refused (429) without a proof-of-origin token, so
  it waits on the token step.
- [x] **Channel**: header, tabs, and uploads page by page.
- [x] **Playlist**: details and items page by page, in both header shapes.
- [ ] **Home and charts** without an account.
- [ ] **Search suggestions** while typing.

**Backup doors**, for when `vision` can't play a video (videos made for
children are one known case):

- [x] **TV door**: send the full device details it now asks for. It now
  answers with 42 links up to 2160p, which are refused until the throttling
  challenge is solved.
- [x] **Signature challenge**: our own solver, run through the script runner.
- [x] **Throttling challenge**: the same for the `n` parameter. With both
  solved, the TV door plays whole 4K files on its own.
- [ ] **Proof-of-origin token**: made in each platform's web engine. Also
  needed for translated captions. A first prototype mints tokens, but
  YouTube rejects them from this machine (see ENGINE.md). The next test is
  in a real Android WebView on a phone.
- [ ] **Adaptive protocol**: the service's own streaming protocol, for the
  doors that use nothing else.

### Apps

- [x] **Android test app**: paste a link, and it plays with video and audio
  together. Checked on an Android 15 emulator on 2026-10-18: a 4K VP9 + Opus
  film played through the `vision` door with no errors.
- [ ] **iPhone test app**: the same in SwiftUI, linked to the engine framework.
  It is the first iPhone build. The code and the Codemagic recipe are written;
  it waits for the first cloud build.
- [ ] **Tested on both phones**: plays, seeks, keeps playing in the background,
  and no crashes in the logs. Android done on 2026-10-18 (Redmi Note 8): it
  plays with 0 errors and 0 dropped frames once the decoder limits are
  respected. The iPhone waits for its first build.
- [x] **Chunked downloads**: fetch media in pieces of a few MB, so the media
  server doesn't pace one long request and playback starts at once. On the
  phone, 25 s after pressing play: before, stuck at 5.2 s with an empty
  buffer; after, at 24.1 s with 75.7 s buffered and 0 dropped frames.

## Phase 2: the real apps

The design was approved on 2026-10-18. Android and desktop share one Compose UI
module (`ui/`); the iPhone has the same screens in SwiftUI. Every step lands on
Android and iPhone together, and on desktop as soon as it has a window.

- [x] **Look**: colours, both fonts, shapes and motion, the same on every
  platform.
- [x] **App frame**: the five tabs (Home, Shorts, Explore, Offline, Library),
  the mini player above them, and moving between screens.
- [x] **Building blocks**: thumbnails with images, video cards and rows, chips,
  switches and section headings, with their animations.
- [x] **Look & Feel hub**: light, dark or the system, pure black, colour from
  what's playing, the wallpaper (Android) or an accent, the layout of video
  lists and how much things move, with a live preview built from the app's own
  parts. Choices are kept in the shared engine, so every platform reads the
  same ones and builds the same colours. The player, mini player, popup and
  seek bar get their own choices here as each of them is built.
- [x] **Explore and search** on real results: suggestions, recent searches,
  results by kind (the service sorts them), and the topic pages as tiles.
- [x] **Watch**: the player with our own controls and seek bar, the video
  page, like, watch later, follow, description and an endless up next. It
  resumes where the person stopped. Chapters come with the seek-bar styles.
- [x] **Channel** and **playlist**, with channel tabs and saving.
- [x] **Home** on real feeds. The service gives a signed-out visitor an empty
  home page, so Home is built on the device from history, follows and the
  topic pages.
- [x] **Shorts**: an endless swipe-up feed, started from what the person watches.
- [x] **Library**: continue watching, history, likes, watch later, follows and
  saved playlists, all on the device with no account.
- [x] **Offline**: downloads inside the app at a chosen quality or sound
  only, for videos and short videos, picking up where they stopped, playing
  with no connection.
- [x] **Settings**: playing, feeds, community help, downloads and privacy.
- [x] **Player over the whole app**: drag between the full page and the mini
  player, swipe up for full screen; quality, speed, captions, repeat, sleep
  timer, autoplay, chapters, double tap to jump, brightness and volume swipes
  in full screen, sponsor skipping and dislike counts from open community
  projects, comments with replies, a play-next queue.
- [x] **Popup player** over other apps (Android), picture in picture, background
  play with lock-screen controls, as chosen in Settings.
- [x] **Account**: optional sign-in on Google's own page; the account's home,
  subscriptions and library come to the device, and likes, dislikes,
  subscriptions and Watch later go back.
- [x] **Feed previews**, a long-press menu (play next, save, download, share,
  not interested, don't recommend), Shorts comments, voice search (Android).
- [x] **Desktop window** on the same screens. Playing on the desktop is next.

## Phase 3: offline, popup and the rest

Downloads inside the app, the popup player and the queue, then everything else
from [FEATURES.md](FEATURES.md).

## Phase 4: desktop, then the first release

The Windows and Linux app on the same engine, then a beta for all platforms.
The repo goes public at that point.
