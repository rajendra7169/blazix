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
