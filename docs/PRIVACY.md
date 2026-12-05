# Privacy

## Short version

- Audio is captured **only** while you hold the record control or the hands-free
  turn is active, and a visible recording indicator is shown.
- Audio is processed **on the device**. It is never uploaded.
- Recordings are saved only if you enable **Save recordings**.
- Cloud AI is **off by default** and requires explicit consent. When enabled, only
  text and small numeric acoustic summaries are sent — never audio.
- You can delete all data from Settings.

## What is stored on your device

| Data | Where | Retention |
|---|---|---|
| Conversation text, classifications, moods | Room database | until you delete it |
| Cat profiles | Room database | until you delete them |
| Favourite sounds | Room database | until you toggle them |
| Raw recordings (opt-in) | app-private files | until you delete them / local cleanup |
| Exported summaries | app cache | cleared on "Clear cache" |
| Settings | DataStore | until reset |
| AI API key | EncryptedSharedPreferences (Keystore) | until you remove it |

Nothing is written to shared storage. "Delete all data" clears the database,
recordings, cache and preferences; the API key is cleared separately and
explicitly.

## What leaves the device

Only when **Cloud AI** is enabled *and* consent is granted *and* the classifier is
confident enough:

- the detected sound class and confidence,
- a compact acoustic summary (duration, pitch, centroid, burst count),
- optional active-profile context (name, personality) you entered,
- the last human sentence in the conversation, if present.

It goes to the endpoint you configured with your own API key. If you never
configure one, no network AI call is ever made.

**Audio itself is never transmitted.** There is no upload path in the codebase;
the cloud client only accepts `AiInterpretationRequest`, which has no audio field.

## Permissions

| Permission | Why | When |
|---|---|---|
| `RECORD_AUDIO` | capture cat vocalisations and human speech | requested when you first record/speak |
| `INTERNET`, `ACCESS_NETWORK_STATE` | cloud AI (optional) | always declared, only used when you enable it |
| Billing permissions | in-app purchases | provided by Play Billing |

No location, contacts, camera, SMS or background-audio permission is requested.
`MicrophonePermissionTest` asserts that only `RECORD_AUDIO` appears among the
dangerous permissions.

## Third parties

- **Speech recognition** uses the platform recogniser. On many devices that is
  Google's service, which may send audio for transcription under Google's policy.
  The app discloses this in Settings and offers typing as an alternative.
- **Text-to-speech** is on-device (the platform TTS engine).
- **Cloud AI** is your chosen provider, under your own account and key.
- **Play Billing** is handled by Google Play.

No analytics SDK is bundled. `analyticsOptIn` exists so a future integration cannot
silently default to on.

## Children

The app is not directed at children and collects no personal data by design.

## Changes

This document is the source of truth for the Play Store data-safety declaration.
Update both together.
