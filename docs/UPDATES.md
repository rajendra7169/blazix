# Updates

The apps look for a newer version once a day, and when asked in Settings. They
ask these places in order and use the first that answers:

1. The website: `https://rajendrapandey.info.np/blazix/android.json` on Android,
   `ios.json` on the iPhone, `desktop.json` on computers.
2. GitHub: the latest release of the repository named in
   `UpdateFeeds.GITHUB_REPO` (`core/.../update/UpdateFeeds.kt`). Change only
   that constant if the repository moves.
3. GitLab (`UpdateFeeds.GITLAB_REPO`), then Codeberg (`UpdateFeeds.CODEBERG_REPO`).

The website is ours, so it keeps working whatever happens to a code host.

## The website's note

```json
{
  "versionName": "1.0.1",
  "versionCode": 10001,
  "date": "2026-12-20",
  "notes": { "en": "Starts faster.", "ne": "छिटो खुल्छ।" },
  "page": "https://rajendrapandey.info.np/blazix",
  "files": [
    {
      "name": "blazix-1.0.1.apk",
      "urls": [
        "https://gitlab.com/…/blazix-1.0.1.apk",
        "https://codeberg.org/…/blazix-1.0.1.apk",
        "https://github.com/…/blazix-1.0.1.apk"
      ],
      "sha256": "64 hex characters",
      "size": 31457280
    }
  ]
}
```

- `versionName` (required): the version people see. `version` is read too.
- `versionCode`: Android's version code. When given, it decides whether the
  version is newer. Without it, the names are compared number by number.
  On the iPhone it is the build number (`CFBundleVersion`).
- `notes`: what's new. Either plain text, or text per language code
  (`en`, `ne`, `pt-BR`…). The app uses the phone's language, then its main
  language, then `en`, then any.
- `page`: a web page for the version. The iPhone opens it from the update popup, so
  for `ios.json` point it at the download or IPA page.
- `files`: the version's files. Each has `name`, `urls` (the same file on
  several hosts, tried in order; `url` with one address is read too), and
  optionally `sha256` (hex, checked after download) and `size` in bytes.
  Only `https://` addresses are used.
- Unknown fields are ignored, and `date` is only for people reading the file.

On Android, the app takes the `.apk` whose name contains the phone's processor
type (`arm64-v8a`…). If none does, it takes one with no processor type in its
name. A single universal `blazix-<version>.apk` is the simplest choice.

## Android

- The check is a few kilobytes. A newer version shows in a popup as the app
  opens (held back while a video fills the screen). Nothing downloads until
  the person taps Update. On mobile data, the popup shows the size first.
- The download goes to the app's cache. It is tried at each address in turn,
  and a dropped connection carries on from the bytes already saved.
- Before the system installer opens, the app checks the file's SHA-256 (when
  given) and that the APK is signed with the same key as the installed app. A
  file that fails either check is deleted and never offered to the installer.
- No update is ever forced. Later hides that version until a newer one comes
  out. Settings › About › Check for updates and the account page's Check for
  updates row always show it again.
- Builds for stores that update apps themselves turn the updater off:
  `./gradlew -Pblazix.updater=false …` (`BuildConfig.UPDATER`).
- The version is the `appVersion` constant at the top of
  `android/build.gradle.kts`. The version code comes from it as
  major × 10000 + minor × 100 + patch, so 1.0.0 is 10000 and 1.2.3 is 10203.
  When publishing, put that same number in `versionCode`.

### Testing with a note of your own

The website address can be swapped for another on a test phone from adb. Only
someone with the phone on adb can do this:

```sh
adb shell setprop debug.blazix.updates http://127.0.0.1:8000/android.json
adb reverse tcp:8000 tcp:8000          # the phone's 127.0.0.1:8000 is the desk's
python3 -m http.server 8000            # in the folder with android.json and the APK
adb shell setprop debug.blazix.updates ""   # back to the website
```

Plain `http://` addresses work only in debug builds. A release build needs an
`https://` note. The test APK has to be signed with the same key as the
installed app and carry a higher version code.

## iPhone

The iPhone can't install an update itself. It shows "Blazix X is here" in a
popup with what's new, and an Update button that opens the note's `page`, or
the GitHub releases page if there is no `page`.
