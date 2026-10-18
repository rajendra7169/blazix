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
