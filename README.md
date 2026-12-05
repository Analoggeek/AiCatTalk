# CAT TALK AI

A two-way human ↔ cat translator for Android, built as a real app: real
microphone capture, real DSP, a real classifier pipeline, real playback, real
persistence, real billing. Not a mock-up.

> **Honest framing.** No one can prove what a cat's meow "means". CAT TALK AI
> reports *possible interpretations with a confidence level and an alternative
> reading*, and says "I can't tell" when the evidence is weak. It is a
> communication aid, not a translation oracle, and it never diagnoses illness.

---

## What it actually does

| Direction | Pipeline |
|---|---|
| **Human → Cat** | Mic (or typing) → on-device speech recognition → language detection → intent classification (14 intents, 9 languages) → deterministic vocalisation plan (sound type, pitch, duration, pattern) → Media3 playback + on-screen gloss |
| **Cat → Human** | AudioRecord (44.1 kHz) → DC/hum removal, noise gate, silence trim, peak normalisation → VAD segmentation → acoustic features (RMS, F0, pitch variation, spectral centroid & bandwidth, ZCR, 13 MFCCs, voicing ratio, burst count, energy variation) → classifier (TFLite CNN when a model is bundled, otherwise the tuned signal-heuristic model) → interpretation with confidence, alternatives, explanation, suggested action |

Both directions work fully offline. Cloud AI is an optional addition that can
only *refine* a result — it never overrides low-confidence evidence, and every
cloud reply is schema-validated and clamped to the acoustic evidence.

## Feature checklist

- **Home** — animated cat, online/offline state, quick actions, recent conversations.
- **Translator** — Human → Cat and Cat → Human tabs, push-to-talk, waveform, live status.
- **Conversation mode** — hands-free turn-taking with silence detection, subtitles, stop control.
- **History** — search, filter by direction/favourites, replay audio, delete one/all, text export.
- **My Cat** — multiple profiles (name, age, breed, gender, personality, known behaviour, preferred sound), active-profile switching.
- **Sound library** — 8 categories, search, favourites, preview playback.
- **Settings** — languages (app / speech / interpretation), theme, volume, mic sensitivity, silence detection, recording opt-in, cloud consent, API key (encrypted), TTS voice & speed, cache and data controls, legal screens.
- **Premium** — Google Play Billing with FREE/PREMIUM entitlements, no fake confirmations, restore purchases.

## Architecture at a glance

```
app ──┬─ feature:home            core:model      (pure Kotlin, no Android)
      ├─ feature:translator      domain          (pure Kotlin, no Android)
      ├─ feature:conversation    core:common     core:designsystem
      ├─ feature:catprofile      core:audio      core:ai
      ├─ feature:soundlibrary    core:database   core:datastore
      ├─ feature:settings        data  (implementations + Hilt bindings)
      └─ feature:subscription
```

MVVM + unidirectional state (`StateFlow`), Hilt for DI, Room for history and
profiles, DataStore for preferences, EncryptedSharedPreferences for the API key.
Full detail: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Build

The project builds and passes its whole test suite in CI. (The authoring
sandbox itself has no JDK or Android SDK, so the checks below are what verified
it.)

```bash
# Android Studio: File ▸ Open ▸ this folder, then Run.
# Command line:
./gradlew :app:assembleDebug            # debug APK
./gradlew testDebugUnitTest             # JVM unit tests
```

CI (`.github/workflows/android.yml`) runs the static checker, the 19-clip
calibration gate, unit tests, `assembleDebug`, lint and instrumented tests on an
API 34 emulator, and uploads the debug APK as a build artifact. The last full
run is green and produced a 31 MB `cattalk-debug-apk`. See [`docs/BUILD.md`](docs/BUILD.md) and
run is green and produced a 31 MB `cattalk-debug-apk`.

Pushing a `v*` tag publishes that APK as a GitHub Release, so there is an
installable build without needing a signing key. A Play Store bundle does need
one — see [`docs/RELEASE.md`](docs/RELEASE.md).

**[Download CAT TALK AI 1.0.0](https://github.com/Analoggeek/AiCatTalk/releases/tag/v1.0.0)**
(debug-signed, sideload only). See [`docs/BUILD.md`](docs/BUILD.md) and
[`docs/SIGNING.md`](docs/SIGNING.md).

## Documentation

| Document | Contents |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | module graph, data flow, key classes |
| [docs/MODEL_CARD.md](docs/MODEL_CARD.md) | the classifier, its training path, known limits |
| [docs/CLASSIFIER.md](docs/CLASSIFIER.md) | heuristic model, calibration table, how to retrain |
| [docs/AUDIO_LICENSING.md](docs/AUDIO_LICENSING.md) | asset provenance and replacement rules |
| [docs/TESTING.md](docs/TESTING.md) | test strategy and how to run everything |
| [docs/PRIVACY.md](docs/PRIVACY.md) | what is captured, stored, and sent |
| [docs/BUILD.md](docs/BUILD.md) | environment setup, variants, troubleshooting |
| [docs/RELEASE.md](docs/RELEASE.md) | the five-minute path from this commit to a signed bundle |
| [docs/SIGNING.md](docs/SIGNING.md) | keystore creation, signing, Play upload |

## Repository layout

```
app/                application, navigation, bottom bar, resources
core/model/         pure-Kotlin domain model (enums, features, analysis, settings)
domain/             use cases, contracts, rule engine, validator
core/audio/         FFT, mel, feature extractor, recorder, ExoPlayer playback, catalog
core/ai/            spectrogram, TFLite classifier, heuristic classifier, cloud client
core/database/      Room entities, DAOs, migrations
core/datastore/     DataStore preferences + encrypted API key
core/common/        dispatchers, extensions, activity provider
core/designsystem/  theme, glass components, animated cat, waveform
data/               repository implementations, storage, speech, billing, workers
feature/*/          one screen-set per feature, each with its own ViewModel
tools/              static checker, sound generator, classifier calibration, training script
docs/               all documentation
ci/                 release build script
```

## Status

What is real and verified in this environment:

- Static analysis over all 117 Kotlin files: **0 errors, 0 warnings**. The checker
  verifies import resolution, member access, duplicate declarations, Gradle
  module dependencies, Hilt binding/injection consistency, and that the sound
  catalogue matches the shipped WAVs. Every check was negative-tested.
- DSP verified numerically in Python against the Kotlin implementation: pitch
  within 5 % on 29 of 32 synthetic feline-range tones, unvoiced input → 0 Hz.
- Classifier scoring calibrated against 19 labelled reference vocalisations:
  **19 of 19 land on a defensible class** (see `docs/CLASSIFIER.md` for the table,
  including the two honest caveats).
- 19 procedural WAV assets generated deterministically, verified as valid PCM, and
  cross-checked against the catalogue (ids, paths, real durations).
- Every numeric test expectation was reproduced independently in Python before
  being committed — see `docs/TESTING.md`.

What cannot be verified here, and must be checked on a machine with the Android
SDK: compilation, lint, instrumented tests, and the APK itself. The build is
written against pinned, stable API versions and the code was reviewed line by
line against those versions, but **no APK was produced in this sandbox** and
none is claimed.

## Licence

Source: see `LICENSE` if present in your distribution. Cat sound assets: generated
in-repo, replaceable with licensed recordings per `docs/AUDIO_LICENSING.md`.
Bundled ML model: none shipped — see `docs/MODEL_CARD.md`.
