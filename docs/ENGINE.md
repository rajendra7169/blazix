# Engine notes

How the engine gets a playable stream, and what the service is doing right
now. The door probe (`./gradlew :tools:probe:run --args="<link>"`) is how
these findings are checked again.

## Door status

### 2026-10-18, development machine (home broadband, Nepal)

Test video: a Creative Commons 4K film.

| Door | Answer |
|---|---|
| `phone` | Plays. 32 plain links up to 2160p, with no scrambled signature and no throttling parameter. But each link stops at **1–2 MB**: the first megabyte answers 206 and from 2 MB on it is 403. |
| `vr` | Refused: "Sign in to confirm you're not a bot". |
| `vision` | Refused the same way, or 400. |
| `tv` | Refused: "Sign in to confirm you're not a bot". |
| `tv-embedded` | Refused: "no longer supported in this application or device". The door is dead. |
| `web` | "Video unavailable" without the player script's signature timestamp. With it (player `0229cd64`, timestamp 20739) it answers, but all 40 formats come through the adaptive protocol only, with no plain link. |
| `android` | Answers, but only through the adaptive protocol: 39 of 40 formats have no plain link. |

**What it means:** the media server only gives the first megabyte or two
without a proof-of-origin token, and none of the requests above carry one.
Full playback needs one of:

- a token for the media server, made in a web engine on the device;
- the service's adaptive protocol, which the `web` and `android` doors use for everything; or
- a door that still serves whole files without either.

The token is the next piece of work.

### 2026-10-18, later: the visitor id

The doors were asked again, this time carrying a visitor id from
`/youtubei/v1/visitor_id`:

| Door | Answer |
|---|---|
| `vision` | **Plays whole files.** 24 plain links up to 2160p (VP9 4K60), plus HLS. Video and audio both answer at the start and halfway through. No scrambling, no token. |
| `phone` | Unchanged: plain links that stop after 1–2 MB. |
| `vr` | Still "confirm you're not a bot". |
| `tv` | Now "The page needs to be reloaded", which means the request lacks the device details a TV sends. |
| `web`, `android` | Unchanged: the adaptive protocol only. |

Without a visitor id, `vision` is told to prove it isn't a bot, so the visitor
id is what opens it. `vision` is now the first door. The token and the adaptive
protocol are still needed for the videos `vision` can't play (videos made for
children are one known case), so they stay in the plan as the next doors.

### 2026-10-18, later: the TV door's device details

The TV door is now sent as a Samsung Tizen TV (version 5.x, with make, model
and OS). It answers OK with 42 plain links up to 2160p, but every link is
refused at once (403). The links carry the `n` throttling parameter, which has
to be transformed by the player script first.

### 2026-10-18, later: the challenges solved

The player script has one routine that rewrites a stream link before it is
requested: it marks the link `alr=yes`, transforms `n`, and unscrambles the
signature. The engine finds it by that shape, not its name, exposes it, and
calls it in the embedded engine with a few browser stand-ins.

- The real player script (`0229cd64`) loads in about 300 ms. Each solve after
  that takes about 1 ms.
- Through the `tv` door alone, the test film resolves to 4K VP9 + Opus whole
  files in 3.7 s, including the first download of the player script.

So there are now two independent ways to play a video: `vision` (no
challenges) and `tv` (challenges solved).

### 2026-10-18, later: captions

- The `vision` door's answer has no caption list, even for videos with
  captions. The `web` and `tv` answers do, so the list is asked for through
  `web`.
- A track downloads in the JSON timed-text form with no token.
- Asking for an automatic translation (`tlang`) gets a 429 "Sorry…" page. That
  request wants a proof-of-origin token.

### 2026-10-18, later: proof-of-origin token, first attempt

A throwaway prototype (headless Chromium driven over its debugging protocol)
ran the whole token flow:

1. Load the YouTube home page and read the BotGuard challenge from its inline
   `window.ytAtN({'R': ...})` call: `bgChallenge.interpreterUrl`, `program` and
   `globalName`. Reading it from the page keeps the challenge matched to that
   page's `EVENT_ID` and visitor id.
2. Load the interpreter script, start the VM with
   `vm.a(program, setup, true, undefined, telemetry, [[], []], undefined, false, loggers)`,
   then take an async snapshot, passing an empty `webPoSignalOutput` array.
3. POST `[requestKey, snapshot]` to `/api/jnn/v1/GenerateIT`. The answer is
   `[integrityToken, ttlSeconds, refreshThreshold, fallback]`; TTL was 43200 s.
4. `webPoSignalOutput[0](integrityTokenBytes)` gives a minter. Calling the
   minter with a binding (video id or visitor id) gives a 127-byte token.

**Result: every step succeeds, but the tokens are rejected.**

- On the `mweb` door, links with `pot=` still stop after 1–2 MB, whether the
  token is bound to the video or the visitor. `n` is solved: the start answers.
- Caption translation still answers 429.
- The same happens in old and new headless modes, with the full VM argument
  list, and on one address with no IPv6.

**Not yet known why.** Possible causes:

- BotGuard flags an automated browser; a phone's WebView may pass.
- This address is distrusted; it also gets the bot check on several doors.
- `mweb` now wants the adaptive protocol whatever the token.

**Next test:** the same flow in a real Android WebView, on a phone, on mobile
data. Until then, playback relies on `vision` and `tv`, which need no token.

### 2026-10-18, later: first run on a real phone (Redmi Note 8, Android 16, Wi-Fi)

- The test app plays the 4K film through `vision` with no errors.
- At 2160p60 VP9 the phone fell behind real time. Its hardware VP9 decoder
  reports 2160p at 30 fps but only 1440p at 60 fps. Format choice now takes
  each decoder's own limits into account and picks 1440p60 here.
- After that, there are 0 dropped frames. The first seconds start slowly: the
  whole-file download runs at about 12 Mbit/s, close to the stream's own
  bitrate, which looks like the media server pacing a single open-ended
  request. Fetching in chunks of a few MB is the known way around this. It is
  the next playback improvement.

### 2026-10-18, later: chunked downloads

- Measured from the development machine on one file: an open-ended request
  (`bytes=0-`) is paced at 11.7 Mbit/s, while a bounded 10 MB request comes in
  at 70 Mbit/s.
- The Android player now reads media as back-to-back 10 MB requests. The file
  size comes from the link's own `clen` parameter, so the last piece is exact.
- On the phone, 25 s after pressing play: before, playback stalled at 5.2 s;
  after, it was at 24.1 s with 75.7 s buffered.

### 2026-10-18, later: the TV door on the phone

Typing `tv <link>` in the Android test app resolves through the TV door
alone. On the Redmi Note 8 the embedded JavaScript engine loaded (arm64) and
solved the real player script's challenges. Playback started in 4.8 s against
2.2 s for `vision`, the difference being the player script's first download,
and ran with 78.6 s buffered, 0 dropped frames and 0 errors.
