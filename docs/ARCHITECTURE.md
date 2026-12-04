# Architecture

## Principles

1. **Domain is pure Kotlin.** `core:model` and `domain` are JVM modules with no
   Android classes, so the intent classifier, response planner, rule interpreter
   and validator are unit-testable in milliseconds.
2. **Features never touch implementations.** Feature modules (and `core:audio`,
   `core:ai`) depend on domain *contracts*. `data` supplies the Hilt bindings.
   This is enforced mechanically by `tools/static_check.py`.
3. **State flows one way.** Each screen has one `ViewModel` exposing an immutable
   `UiState` through `StateFlow`; composables render, never mutate.
4. **No silent fallbacks.** Every degraded path (no model, no API key, no
   network, no permission, no recogniser) has a typed error and a visible status.

## Module graph

```
                        ┌──────────────┐
                        │ core:model   │  pure Kotlin: enums, features, analysis,
                        └──────┬───────┘  settings, intent plan, errors
                               │
                        ┌──────▼───────┐
                        │   domain     │  use cases, contracts, intent classifier,
                        └──┬────┬──────┘  response planner, rule interpreter, validator
                           │    │
        ┌──────────────────┘    └───────────────────┐
        │                                            │
┌───────▼────────┐   ┌──────────────┐   ┌───────────▼────────┐
│ core:audio     │   │ core:database│   │ core:ai            │
│ FFT/mel/pitch  │   │ Room + DAOs  │   │ spectrogram, TFLite│
│ recorder/player│   │ migrations   │   │ heuristic, cloud   │
│ catalog        │   └──────────────┘   │ connectivity       │
└───────┬────────┘                      └───────────┬────────┘
        │        ┌──────────────┐                  │
        └────────►  data        ◄──────────────────┘
                 │ repositories, storage, speech,   │
                 │ billing, workers, Hilt bindings  │
                 └───────┬──────────┘
                         │
   ┌─────────────────────▼──────────────────────────────┐
   │ app ── navigation + bottom bar + theme             │
   │  ├─ feature:home          ├─ feature:catprofile    │
   │  ├─ feature:translator    ├─ feature:soundlibrary  │
   │  ├─ feature:conversation  ├─ feature:settings      │
   │  └─ feature:subscription                           │
   └────────────────────────────────────────────────────┘
```

`core:common` (dispatchers, extensions) and `core:designsystem` (theme,
components) are leaf utilities used by features and `app`.

## Human → Cat data flow

```
Mic ─► SpeechRecognizerService ─► text
                                  │
                                  ▼
                        IntentClassifier (14 intents, 9 languages)
                                  │ HumanIntent + confidence
                                  ▼
                   [optional] AiInterpretationClient.classifyHumanIntent
                        accepted only if MORE confident than local
                                  ▼
                        CatResponsePlanner ──► CatIntentPlan
                                                (vocalizations, pitchFactor,
                                                 pattern, displayText, reason)
                                  ▼
                   SpeakCatResponseUseCase ──► AudioPlayer.playSequence
                                                (asset per vocalization)
                                  ▼
                 ConversationRepository.saveTurn (human direction)
```

The planner is deterministic: the same intent always yields the same recipe, so
the app never plays random sounds. Pitching is clamped to 0.85–1.12 so the sample
never sounds synthetic.

## Cat → Human data flow

```
AudioRecord 44.1 kHz ─► AudioFilters (DC, hum, gate, trim, normalise)
                                │
                                ▼
                     VAD segmentation + silence auto-stop
                                │
                                ▼
                 FeatureExtractorImpl ──► AcousticFeatures
                                │
                                ▼
                 CatSoundClassifier (TFLite if present, else heuristic)
                                │ SoundClassification (type, confidence, alternatives)
                                ▼
                 RuleBasedInterpreter ──► MoodInterpretation
                 (published priors × measured acoustics; UNKNOWN below 0.25)
                                │
                    ┌───────────┴────────────┐
                    │ cloud consent + online?│
                    └───────────┬────────────┘
                                ▼
                 AiInterpretationClient ──► raw JSON
                                ▼
                 AiResponseValidator (schema, clamp ±0.15, medical-claim filter,
                                       certainty softening)
                                │ valid?             │ invalid?
                                ▼                    ▼
                        cloud interpretation   rule-based result + visible reason
```

A rejected or failed cloud call **never** produces a success state: the rule
result is shown, `cloudError` is surfaced, and the source badge says Offline.

## Persistence

| Store | Contents | Notes |
|---|---|---|
| Room v2 | `conversation_turns`, `cat_profiles`, `favorite_sounds` | `MIGRATION_1_2` adds `searchText` + indexes |
| DataStore (`cattalk_settings`) | user settings, languages, volumes, consent flags, tier, usage counters | typed keys, no secrets |
| EncryptedSharedPreferences (`cattalk_secure`) | AI API key | fails closed if the Keystore is unusable |
| App files | saved recordings (opt-in only) | WAV PCM16, app-private |
| Cache | text exports shared via FileProvider | wiped by "Clear cache" |

## Concurrency

- `AppDispatchers` (in `core:common`) centralises IO/Default/Main.
- Recording and analysis run in `viewModelScope`; cancellation releases the mic,
  stops playback and clears the recording indicator.
- The player has a 12 s watchdog so a corrupt asset cannot hang a screen.
- WorkManager (`CleanupWorker`) prunes stale exports on a daily constraint.

## Error model

`CatTalkError` is a sealed type with 19 cases (`MicPermissionDenied`,
`SpeechNotRecognized`, `EmptyAudio`, `LowConfidence`, `CloudUnavailable`,
`InvalidApiKey`, `Offline`, …). Each maps to a localised, actionable message and
— where relevant — a suggestion. No screen ever shows a raw exception.

## Testing seams

Everything that talks to the outside world is an interface: `AudioRecorder`,
`AudioPlayer`, `FeatureExtractor`, `CatSoundClassifier`, `SpeechRecognizerService`,
`TextToSpeechService`, `AiInterpretationClient`, repositories, `ConnectivityMonitor`,
`AudioStorageContract`. Tests substitute hand-written fakes (see
`HumanToCatViewModelTest`) or real implementations (Room in-memory, `WavLoader` on
the actual asset bytes).
