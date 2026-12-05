# Changelog

All notable changes to CAT TALK AI. Versions follow `versionName` in
`app/build.gradle.kts`.

## [1.0.0] — unreleased

First complete implementation.

### Added — product

- **Human → Cat translation.** Speech (platform recogniser) or typing → language
  detection → 14-intent classification in 9 languages → deterministic
  vocalisation plan (sound type, pitch factor, pattern) → Media3 playback with a
  spoken gloss. Intent recipes are fixed; no random sound selection.
- **Cat → Human interpretation.** AudioRecord capture → DC/hum removal, noise
  gate, silence trim, peak normalisation → VAD → 13 acoustic features → classifier
  → mood with confidence, alternative reading, explanation built from measured
  acoustics, and a suggested action. Returns **Unknown** ("record again") when the
  evidence is weak rather than inventing a translation.
- **Conversation mode.** Hands-free turn-taking, push-to-talk, silence detection,
  live waveform, subtitles, stop control.
- **History.** Search, direction/favourite filters, per-turn replay, delete one or
  all, plain-text export via FileProvider.
- **Cat profiles.** Multiple profiles (name, age, breed, gender, personality,
  known behaviour, preferred sound) with an active-profile selector.
- **Sound library.** 19 bundled clips across 8 categories, search, favourites,
  preview.
- **Settings.** App/speech/interpretation languages (independently selectable),
  theme, playback volume and speed, microphone sensitivity, silence detection,
  recording opt-in, cloud consent, encrypted API key handling, TTS voice/rate,
  cache and data controls, privacy and licence screens.
- **Premium.** Google Play Billing with FREE/PREMIUM entitlements, restore,
  acknowledgement; no state is shown as purchased without a Play-verified result.

### Added — engineering

- 17-module Gradle build (app + domain/data + 6 core + 8 feature modules) with a
  pinned version catalogue.
- Domain layer in pure Kotlin (no Android classes), so intent, planning,
  interpretation, validation and the use cases are JVM-testable.
- `SignalHeuristicClassifier`, an explainable acoustic-rule fallback that states
  its own limitations, plus a TFLite integration point for a trained model.
- `CloudAiClient` for OpenAI-compatible endpoints: HTTPS-only, user-supplied key,
  strict schema validation, confidence clamping, medical-claim filtering.
- `tools/static_check.py`: build-break checker covering imports, member access,
  Gradle module dependencies, **declared external dependencies**, **undefined helper
  calls**, **duplicate imports**, Hilt binding consistency, catalogue/asset parity,
  design tokens, **translation completeness** and **cross-module string resources**.
- `tools/calibrate_classifier.py`: reference implementation of the feature
  extractor and scoring, used to calibrate against 19 labelled clips (19/19).
- `tools/train_cat_classifier.py`: trains and exports a `.tflite` matching
  `Spectrogram.kt`, refusing to export a model that does not beat the
  majority-class baseline.
- 24 test files (21 JVM + 3 instrumented), a CI workflow, and a release script.

### Fixed before first release

- `RuleBasedInterpreter.suggestedAction` was **called but never defined** — a hard
  compile error in the most-used path. It now returns a localised, non-medical next
  step for all 11 moods.
- **Hinglish** returned Devanagari text. It now has its own Latin-script strings for
  every interpretation, alternative, explanation and suggested action, and the Home
  greeting uses "Namaste" rather than "नमस्ते" for Hinglish.
- **Play Billing 7**: `enablePendingPurchases()` now takes the required
  `PendingPurchasesParams`. Purchases are only reported as successful once
  acknowledgement succeeds.
- `:core:designsystem` exported the Play Billing SDK (unused) while `:data`, which
  actually uses it, did not declare it. Billing now belongs to `:data` alone.
- `:data` used WorkManager without declaring it; `WorkerModule` was annotated
  `@Module` despite providing nothing, and is now a plain object.
- `javax.inject` is declared explicitly in every module that imports it, rather than
  arriving transitively through Hilt.
- Nine user-facing screens had hardcoded English strings; these now live in each
  module's `res/values`, and the Home disclaimer uses `disclaimer_interpretation`
  plus `disclaimer_medical` instead of a literal.
- The bright-meow test asserted distress and veterinary advice unconditionally,
  though the computed mood is ATTENTION_SEEKING; the assertions are now tied to the
  reported mood.

### Verified

- The full CI pipeline is green: `testDebugUnitTest`, `:app:lintDebug`,
  `:app:assembleDebug` and `connectedDebugAndroidTest` on an API 34 emulator all
  pass, producing a 31 MB `cattalk-debug-apk` artifact.
- Feature-extraction parity is checked against the real shipped WAV bytes (the
  clips are exposed to `:core:audio`'s unit tests as a resource root), so the
  Python calibration and the Kotlin DSP cannot silently diverge.

### Notes

- The authoring sandbox has no JDK/Android SDK, so every compile, test and
  lint run happens in `.github/workflows/android.yml`; the local path
  (`./gradlew`, or `ci/build-release.sh` for a signed build) is documented but
  was not exercised there.
- No trained model is bundled. With an empty model directory the app runs the
  explainable heuristic and says so on screen.
- A signed Play bundle is **not** produced yet: it needs a keystore, which is
  deliberately not in the repository. `docs/RELEASE.md` is the complete path from
  this commit to a signed `.aab` (local script, or CI with `ENABLE_RELEASE=true`).
- A **Play Store** bundle is not produced yet: it needs a keystore, which is
  deliberately not in the repository. `docs/RELEASE.md` is the complete path from
  this commit to a signed `.aab` (local script, or CI with `ENABLE_RELEASE=true`).
- An **installable** build is published automatically: pushing a `v*` tag makes CI
  attach the debug-signed APK to a GitHub Release. It installs on any device; Play
  will not accept it, because debug signing is not a release identity.
