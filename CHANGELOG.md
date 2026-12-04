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
  Gradle module dependencies, Hilt binding consistency and catalogue/asset parity.
- `tools/calibrate_classifier.py`: reference implementation of the feature
  extractor and scoring, used to calibrate against 19 labelled clips (19/19).
- `tools/train_cat_classifier.py`: trains and exports a `.tflite` matching
  `Spectrogram.kt`, refusing to export a model that does not beat the
  majority-class baseline.
- 22 test files (JVM + instrumented), a CI workflow, and a release script.

### Notes

- No APK is built in the authoring sandbox (no JDK/Android SDK, no Maven access).
  The build, CI and signing documentation is complete; the first compile happens
  on your machine or in `.github/workflows/android.yml`.
- No trained model is bundled. With an empty model directory the app runs the
  explainable heuristic and says so on screen.
