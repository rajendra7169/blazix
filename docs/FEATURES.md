# Features

Everything Blazix should do, collected from research on 2026-10-18. Each item
is marked with a tier:

- **Base**: people expect this from any good video app. We match it.
- **Better**: others have it, but we do it clearly better.
- **New**: we found no other app that does this.

Every feature ships on Android and iPhone in the same step. *Desktop* marks
features that only make sense on Windows and Linux.

---

## 1. Playback

| Feature | Tier |
|---|---|
| Any quality the video has, up to 8K, 60 fps and HDR | Base |
| Separate default quality for Wi-Fi and mobile data | Base |
| Codec preference (AV1 / VP9 / H.264), with a fallback when the device can't decode one | Base |
| Audio track choice; original audio preferred over AI dubbing | Base |
| Captions: language choice, auto-translated, default language remembered | Base |
| Chapters in the seek bar, with a chapter list | Base |
| Frame previews while seeking | Base |
| Speed from 0.25x to 4x in custom steps, with pitch kept | Base |
| Speed remembered per channel | Better |
| Skip silence | Base |
| Resume where you stopped, on every video | Base |
| Live streams with rewind, and live chat | Base |
| Stats panel (codec, resolution, buffer, dropped frames) | Base |
| Loudness normalisation, so every video plays at the same volume | Better |
| Unplayable videos are skipped instead of stalling a playlist | Better |
| **Playback that survives service changes:** several ways to fetch a stream, tried in order, with automatic fallback | Better |
| **Auto speed:** speeds through slow parts, with a minimum you set | New |
| **Jump to the best part:** one tap goes to the most-replayed moment | New |

### Player controls

| Feature | Tier |
|---|---|
| Double-tap to seek, with the seek length set by you | Base |
| Swipe for volume and brightness; swipe areas adjustable | Base |
| Pinch to zoom; fill, fit and crop modes | Base |
| Long-press for 2x (or any speed you choose) | Base |
| Touch lock, so taps in a pocket do nothing | Base |
| Always-visible full-screen button | Base |
| Sleep timer with quick chips and an "end of video" option, plus a volume fade-out | Base |
| **On-the-go mode:** big audio-first controls when you are walking | New |

## 2. Popup, background and picture-in-picture

| Feature | Tier |
|---|---|
| Background play, audio only, so the video stream is not downloaded | Base |
| System picture-in-picture on Android and iPhone | Base |
| Floating popup window on Android that remembers its size and position | Base |
| Choose what leaving the app does: popup, background or pause | Base |
| Lock-screen and notification controls with chapter skip | Base |
| Car audio support on Android | Base |
| Audio-only "music mode", where the app acts as a music player | Base |
| *Desktop:* always-on-top mini window | Base |

## 3. Queue

| Feature | Tier |
|---|---|
| Add to queue or play next from anywhere, with drag to reorder | Base |
| Shuffle and play any playlist or channel | Base |
| Queue saved across restarts | Better |
| Stop after this video | Better |
| Autoplay with a countdown, which you can switch off | Base |

## 4. Offline (inside the app only)

Downloads stay in the app's private storage and play only inside Blazix. No
files are saved to the gallery or to shared storage.

| Feature | Tier |
|---|---|
| Download any quality, shown with each option's file size | Better |
| A default quality, or "ask every time" | Base |
| Audio-only download to save space | Base |
| Download a whole playlist or channel at once | Base |
| Queue manager: how many run at once; pause, resume and retry; continues after the connection drops | Better |
| Wi-Fi only, plus a storage floor below which downloads stop | Base |
| Scheduled downloads at a time you pick | Better |
| Download only part of a video, or split a long one by chapters | Better |
| Downloads are complete: captions in several languages, chapters, description, thumbnail and skip segments, so everything works with no internet | Better |
| No expiry, and no need to come back online to keep downloads | Better |
| Downloaded videos play through the normal player, so the local copy is used automatically | Better |
| Downloads included in backups | Better |
| Per-download live progress notification | Base |
| **Auto-download packs:** new uploads from channels you choose download on Wi-Fi while charging, within a storage cap, and are removed once watched | New |
| **Data budget:** set a monthly mobile-data limit; quality adjusts to stay under it and drops to audio only near the end | New |

## 5. Home, search and discovery

| Feature | Tier |
|---|---|
| Home feed, trending by country, related videos | Base |
| Search videos, channels and playlists, with suggestions and history | Base |
| Search filters: date, duration, type, features, plus sort | Base |
| Search and sort inside a channel or playlist | Base |
| Channel pages with every tab (videos, short videos, live, podcasts, playlists, posts) | Base |
| Paste a link anywhere to open it | Base |
| **Recommendations without an account:** worked out on the device from your history and subscriptions, with a "why this?" label and a slider from familiar to new | New |
| **Original titles:** never show auto-translated titles | Better |
| **Original-language lock per channel:** original audio and title, with optional captions in your own language | New |

## 6. Subscriptions and feeds

| Feature | Tier |
|---|---|
| Subscribe with no account | Base |
| Import subscriptions from the service's data export, or from a file or list of links | Base |
| Channel groups shown as tabs | Base |
| New-upload notifications, with quiet hours and a network rule | Base |
| Feed filters: hide watched, short videos, live, upcoming or members-only | Base |
| Play a feed as a playlist | Base |

## 7. Library

| Feature | Tier |
|---|---|
| Local playlists, with sort, reorder, remove duplicates and undo | Base |
| Bookmarked online playlists | Base |
| Watch later | Base |
| History with search and sort; pause history; incognito mode | Base |
| Multi-select with batch actions everywhere | Base |
| Full export and import of all data | Base |
| Automatic encrypted backups | Better |

## 8. Comments and video info

| Feature | Tier |
|---|---|
| Comments with replies, sorted by top or newest | Base |
| Description with tap-to-seek timestamps and links | Base |
| Translate a comment or description | Better |
| **Transcript tools:** search inside the transcript, jump to a quote, copy it, and generate chapters for videos that have none | New |

## 9. Filters and wellbeing

| Feature | Tier |
|---|---|
| Block channels, keywords and single videos everywhere | Base |
| Hide paid, members-only and AI-labelled videos | Base |
| Hide short videos completely, or limit them per day | Better |
| "Distraction free" switches: hide view counts, likes, recommendations, comments or chat; calm down ALL-CAPS titles | Base |
| **Subscribable blocklists:** follow shared lists of spam and low-quality channels, the way ad-block lists work | New |
| **Intent sessions:** choose "3 videos" or "20 minutes"; the app then ends cleanly, and a weekly report stays on the device | New |
| **Kids profile:** only approved channels, no search, locked with a PIN | New |

## 10. Privacy and network

| Feature | Tier |
|---|---|
| No account needed for anything | Base |
| No tracking or analytics; crash reports only when you choose to send them | Base |
| Proxy (HTTP / SOCKS) with a test button; IPv4-only switch | Base |
| Clean share links with tracking parameters removed | Better |
| Profiles, each with its own settings, history and subscriptions | Base |
| App lock with a PIN or fingerprint | Base |
| **Status inside the app:** when the service changes something and playback breaks, the app says so plainly and shows that a fix is coming | New |

## 11. Sync and devices

| Feature | Tier |
|---|---|
| **Sync with no server:** pair devices with a QR code; subscriptions, playlists, history and positions merge over the local network or an encrypted relay | Better |
| Send the current video to another device and continue there | Better |
| Cast to TVs and speakers on the local network (DLNA / UPnP) | Better |
| **Watch together:** a shared queue and synced playback with friends | New |
| Use the phone as a remote for the desktop app | Better |

## 12. Look and feel

| Feature | Tier |
|---|---|
| A unique design of our own, the same on every platform | Better |
| Light, dark and pure-black themes; accent colour; colours taken from the video's artwork | Base |
| Several app themes beyond light and dark | Base |
| List or grid, with the column count adjustable | Base |
| Reorderable navigation tabs | Base |
| Tablet and foldable layouts | Base |
| Data-saver mode with no images | Base |
| Per-app language | Base |

## 13. Short videos

| Feature | Tier |
|---|---|
| Full-screen vertical feed with swipe to the next video | Base |
| Like, comments, save offline and share beside the video | Base |
| "Full video" link when a short comes from a longer one | Base |
| Today's watch time and the daily limit shown on the feed itself | New |
| Hide short videos everywhere with one switch | Better |

## 14. Accessibility

| Feature | Tier |
|---|---|
| Full screen-reader support with labels on every control | Better |
| Caption style, size and position | Base |
| Large touch targets; respects the system text size | Base |
| Reduce-motion option | Base |

## 15. Desktop extras

| Feature | Tier |
|---|---|
| Keyboard shortcuts, configurable, with a `?` overlay | Base |
| Scroll over the player for volume, speed or position | Base |
| Theatre, full-window and full-screen modes | Base |
| Tabs and multiple windows | Better |
| Minimise to tray | Base |
| Screenshot to file or clipboard | Base |
| Controller/keyboard "TV mode" for the big screen | Base |
| Command-line flags and deep links | Base |
| UI scale | Base |

---

## Needs a decision

These rely on something outside the project, which conflicts with "we build it
ourselves":

1. **Community skip segments, dislike counts and clickbait-free titles.** These
   come from public community databases. Using one means naming it, because its
   licence requires credit. Without them, we could build our own version once
   Blazix has its own users.
2. **Casting to Google's TV devices.** This needs Google's closed casting
   library. Casting over DLNA / UPnP on the local network can be our own code.
3. **Signing in with a service account.** It gives history and recommendations
   from the account, but it carries account risk. It could be optional and off
   by default.
4. ~~**A full-screen short-video feed.**~~ Decided 2026-10-18: **yes**. It gets
   its own tab, with a daily time limit shown on screen, and it can still be
   hidden completely in settings.
5. **Other video sites.** Supporting more services multiplies the work. For now:
   one service, done well.
