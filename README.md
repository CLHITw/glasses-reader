# Glasses Reader

A reading assistant for **Rokid Glasses (RV101)**: look at a page, press the temple button, and a
short answer from **Claude** appears on the lens.

```
temple key (long press) ──► glasses camera ──► phone app ──► Claude API (photo + prompt)
                                                   │
lens  ◄── answer, split into pages ◄───────────────┘   short press = next page, double press or 30 s = screen off
```

The phone does all the work (Bluetooth link, Claude call, pagination) through Rokid's phone-side
**CXR-M SDK**; nothing has to be installed on the glasses.

## Status

| Part | State |
|---|---|
| Claude call, prompt, pagination, key handling (`core/`) | done, unit-tested |
| Test mode: phone camera + simulated lens | done |
| Rokid Glasses link (`app/src/rokid/`) | written against the SDK, **not yet tested on hardware** |

## Modules

- `core/` – plain Kotlin, no Android: `ReaderSession` (the press → photo → Claude → pages loop),
  `Paginator` (CJK-aware wrapping for the small lens), `Prompts`, `ClaudeVisionClient`
  (official Anthropic Java SDK). The glasses are behind the `GlassesLink` interface, so the CXR-M
  implementation can be swapped (e.g. for a CxrGlobal / CXR-L wrapper).
- `app/` – Android app (Compose).
  - flavor `phone`: test mode only, no Rokid dependency.
  - flavor `rokid`: test mode + `CxrGlassesLink` (CXR-M SDK), run from a foreground service so it
    keeps working with the phone locked.

## Install

Every push to `main` builds both APKs and attaches them to the **latest** release
(Actions → build, or Releases → latest). Install `glasses-reader-phone.apk` to try test mode, or
`glasses-reader-rokid.apk` once the glasses are here.

## Setup

1. **Claude API key** – create one at console.anthropic.com and paste it into *Settings* in the
   app. It is stored only in the app's private storage on the phone; it is never in this repo.
2. **Rokid credentials** (glasses only) – on the Rokid developer platform (ar.rokid.com), finish
   identity verification, then get the *client secret* and, after binding the glasses' SN,
   download the device authentication file (`.lc`). Enter / import both in *Settings*.
3. *Glasses* tab → **Start**. The first time, put the glasses in pairing mode; the app scans for
   them, pairs, and remembers them.

## Build locally

```
./gradlew :app:assemblePhoneDebug      # needs the Android SDK
CORE_ONLY=1 ./gradlew :core:test       # core only, no Android SDK needed
```

The CXR-M version can be changed with `-PcxrVersion=…` (default 1.2.2; the code also compiles against 1.0.4).
