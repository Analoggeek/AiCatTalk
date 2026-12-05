# Testing

## What runs where

| Layer | Location | Runs on | Speed |
|---|---|---|---|
| Pure logic | `domain/src/test`, `core/model` | JVM | ms |
| DSP + assets | `core/audio/src/test` | JVM (real WAV bytes) | fast |
| Classifier + cloud parsing | `core/ai/src/test` | JVM | fast |
| Persistence | `core/database/src/test` | Robolectric | seconds |
| ViewModels | `feature/*/src/test` | JVM + coroutines-test | fast |
| UI + permissions + audio pipeline | `app/src/androidTest` | emulator/device | minutes |

Run everything:

```bash
python3 tools/static_check.py          # no SDK needed
./gradlew testDebugUnitTest            # all JVM tests
./gradlew connectedDebugAndroidTest    # needs a device/emulator
```

## The static checker

`tools/static_check.py` is not a linter; it is a **build-break net** for an
environment without a compiler. It verifies:

1. every `import com.aicattalk...` resolves to a declaration that exists;
2. `CoreType.member` accesses against `core:model` and `domain` resolve
   (nested types, companion members, extensions, enum built-ins accounted for);
3. stale/renamed symbols are gone;
4. braces and parentheses balance in every file;
5. no duplicate top-level declarations in the same package;
6. **every cross-module import has a matching Gradle `project(...)` dependency**;
7. **Hilt consistency**: `@Binds` targets have `@Inject` constructors, and no type
   is both `@Provides`-bound and `@Inject`-constructible;
8. **catalogue ↔ assets**: every `SoundAsset` id has a file and the declared
   duration matches the WAV within 100 ms; no unreferenced clips;
9. **resources and design tokens**: `R.string.*` ids exist, `CatTalkColors.*` and
   `extras.*` fields exist, `.entries` is never called on a non-enum;
10. **design tokens**: every `CatTalkColors.X` exists in `Color.kt` and every
    `extras.X` exists in `CatTalkExtraColors`;
11. **duplicate imports** in a file (a hard Kotlin error);
12. **undefined helper calls**: an assignment/return-position call such as
    `suggestedAction(mood, lang)` with no `fun suggestedAction(` in the file, and
    no matching import;
13. **translation completeness**: every `tr(...)` in `RuleBasedInterpreter` has 10
    arguments (9 real languages, no blank), Hindi is Devanagari, and **Hinglish is
    Latin script** — a Devanagari Hinglish string means someone pasted the Hindi
    argument;
14. **declared dependencies**: a module that imports `androidx.work`, `Room`,
    `Media3`, `Play Billing`, `Hilt`, `javax.inject`, `OkHttp` or TFLite must
    declare it in its own `build.gradle.kts`. `implementation` dependencies are not
    transitive on the compile classpath, so a module leaning on `:app`'s copy
    compiles only by accident;
15. **string resources across modules**: `R.string.*` ids are collected from *every*
    module (a feature module cannot reference `:app`'s `R`), every file using
    `R.string` imports an `R` class, and no `feature`/`core`/`data`/`domain` file
    imports `com.aicattalk.app.R`.

Each check was negative-tested by deliberately breaking the code: renaming a real
symbol, injecting a bogus enum entry, using `SoundCategory.entries` on a class,
removing a Gradle dependency, dropping `@Inject` from a bound class, adding a
duplicate Hilt binding, editing a catalogue duration, deleting an asset path,
typo-ing both a string resource and a brand colour, duplicating an import, renaming
the `suggestedAction` function (the real bug it was written for), copying a Hindi
string into the Hinglish slot, deleting `:data`'s Billing and `:feature:home`'s
`javax.inject` declarations, dropping a module's `R` import, and pointing a feature
screen at `com.aicattalk.app.R`. All fifteen were caught. It cannot replace the
compiler — it is a net, not a proof.

## Numerical verification performed in this environment

Because the sandbox cannot compile, the numeric expectations in the tests were
each reproduced independently in Python before being written into Kotlin:

| Test | Verified result |
|---|---|
| `FeatureExtractorTest` pitch (300/440/700/900/1100 Hz @16 k) | errors 0.6 %, 1.0 %, 0.6 %, 1.2 %, 3.0 % — all < 5 % |
| `AudioPipelineInstrumentedTest` pitch (620 Hz @44.1 k) | 621 Hz on the real buffer path |
| `FeatureExtractorTest` burst counting (3 × 250 ms + 120 ms gaps) | exactly 3 bursts at a 0.42 × max threshold |
| `FeatureExtractorTest` steady vs pulsed energy variation | 0.00 vs 0.84 |
| `FeatureExtractorTest` white noise voicing | 0 voiced frames (threshold 0.32) |
| `AudioFiltersTest` trim/normalise/fade expectations | 11 840 samples kept of 32 000; peak 0.85; edge fade 80/12 000 |
| `SignalHeuristicClassifierTest` all 8 cases | PURR 76, MEOW 64, MEOW 82, CHIRP 72, DISTRESS 89, HISS 82, UNKNOWN 97, MEOW 79 |
| `CatSoundCatalogTest` rotation/category invariants | 19 ids, all categories populated, no orphan files |

This is not a substitute for running the tests — it is how the expected values
were chosen, so a failure on CI means a real regression rather than a guessed
constant.

## Unit test highlights

- `IntentClassifierTest` — 9 languages, stop precedence, unknown fallback.
- `CatResponsePlannerTest` — every intent yields a plan inside the pitch window;
  sleeping plans never contain a meow.
- `AiResponseValidatorTest` — medical claims rejected, confidence clamped, certainty
  language softened.
- `RuleBasedInterpreterTest` — low confidence → Unknown with no interpretation text;
  every mood has text in every language; distress adds vet advice.
- `AnalyzeCatAudioUseCaseTest` — no consent → no cloud call; cloud failure → rule
  path + visible error; rejected payload → fallback.
- `FftTest`, `FeatureExtractorTest`, `AudioFiltersTest` — numerical DSP properties.
- `AssetFeatureParityTest` — Kotlin features vs the Python calibration reference on
  the real assets.
- `WavLoaderTest` — RIFF parsing, down-mix, rejection of float/truncated files.
- `SignalHeuristicClassifierTest` — pins the calibrated decisions.
- `CloudAiClientTest` — HTTPS enforcement, fenced-JSON extraction, malformed payload
  → `InvalidPayload` (never a fake success).
- `CatTalkDatabaseTest` — single-active-profile invariant, conversation grouping,
  search filters, favourites.
- `HumanToCatViewModelTest` — end-to-end typing → plan → playback → TTS → history.

## Instrumented tests

- `NavigationTest` — real Activity + Hilt + Compose tree; asserts the Cat → Human
  screen states "no trained model" when none is bundled.
- `AudioPipelineInstrumentedTest` — feature extraction of 2 s of audio stays well
  under real time; TTS engine initialises without crashing.
- `MicrophonePermissionTest` — only `RECORD_AUDIO` is requested among dangerous
  permissions.

Emulators generally have no usable microphone. Tests that would need one assert a
*typed failure* instead of silently skipping, so a broken pipeline still fails
the build.

## Manual checklist before release

1. Human → Cat: speak in all three language families; verify the gloss, the sound
   and the history entry.
2. Cat → Human: play a sound near the mic from 1 m; verify confidence, alternative
   and explanation are shown, and that a quiet room yields "record again".
3. Toggle airplane mode: the cloud badge flips to Offline, results still appear.
4. Revoke the microphone permission mid-flow: the app shows the permission error
   and the indicator disappears.
5. Enable "Save recordings", record, replay from History; disable it, record again,
   confirm no new file appears.
6. Billing: use a licence-testing account; verify no premium state appears without
   a real purchase or restore.
