# Building CAT TALK AI

## Why there is no prebuilt APK in this repository

The authoring environment has **no JDK, no Android SDK, and no network route to
Google Maven or Maven Central**, so Gradle cannot resolve Android Gradle Plugin
or AndroidX artifacts here. The project is therefore delivered as complete,
reviewed source with a verified static check, and the APK is produced on your
machine or in CI. No APK is bundled or claimed.

## Requirements

| Tool | Version |
|---|---|
| JDK | 17 (Temurin recommended) |
| Android SDK | Platform 34, Build-Tools 34.0.0 |
| Gradle | 8.7 (via wrapper once generated) |
| Android Studio | Ladybug (2024.2.1) or newer |
| Python | 3.10+ (only for the repo tools) |

`local.properties` (not committed) must contain:

```properties
sdk.dir=/absolute/path/to/Android/sdk
```

Copy `local.properties.example` as a starting point.

## First build

```bash
# one-time: generate the wrapper JAR (not committed in this snapshot)
gradle wrapper --gradle-version 8.7

./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

Android Studio: **File ▸ Open**, pick the repository root, wait for sync, press Run.

## Useful commands

```bash
python3 tools/static_check.py           # dependency + symbol sanity, no SDK
./gradlew testDebugUnitTest             # JVM tests
./gradlew :app:lintDebug                # Android lint
./gradlew :app:assembleRelease          # unsigned release APK
./gradlew :app:bundleRelease            # AAB for Play (needs signing config)
python3 tools/generate_procedural_cat_sounds.py   # regenerate audio assets
python3 tools/calibrate_classifier.py             # classifier agreement report
```

## Build types and flavours

- `debug` — debuggable, `applicationIdSuffix = ".debug"` (so a debug build can sit
  next to a release install), R8 off.
- `release` — minify + resource shrink on, ProGuard rules in `app/proguard-rules.pro`
  keep TFLite, Room, kotlinx.serialization and Billing classes.
- Optional build-time AI defaults (never a key):

```properties
# gradle.properties or ~/.gradle/gradle.properties
CATTALK_AI_BASE_URL=https://api.openai.com/v1
CATTALK_AI_MODEL=gpt-4o-mini
```

Leave them empty to require the user to configure a provider in Settings.

## Dependency versions

Pinned in `gradle/libs.versions.toml`: AGP 8.5.2, Kotlin 2.0.21, KSP 2.0.21-1.0.25,
Hilt 2.52, Compose BOM 2024.09.03, Navigation 2.8.1, Lifecycle 2.8.6, Room 2.6.1,
DataStore 1.1.1, Media3 1.4.1, WorkManager 2.9.1, Play Billing 7.0.0, Retrofit
2.11.0, OkHttp 4.12.0, kotlinx-serialization 1.7.3, coroutines 1.8.1, TensorFlow
Lite 2.16.1, Accompanist 0.34.0, security-crypto 1.1.0-alpha06.

Compose compiler is provided by the Kotlin 2.0 Compose plugin
(`org.jetbrains.kotlin.plugin.compose`), not a separate version.

## Common build failures

| Symptom | Cause | Fix |
|---|---|---|
| `Unsupported class file major version` | JDK ≠ 17 | `./gradlew -Dorg.gradle.java.home=$JAVA_HOME` with a JDK 17 |
| `SDK location not found` | missing `local.properties` | set `sdk.dir` |
| `Could not resolve com.android.tools.build:gradle` | offline / proxy | allow Maven Central + Google Maven |
| `Class ... is not annotated with @HiltAndroidApp` | applied KSP wrong | plugins order: `hilt` then `ksp` |
| `No such property COMPOSE` in BOM | mixed Compose versions | use the BOM, do not pin individual Compose versions |
| Runtime crash in release only | missing ProGuard keep | add a `keep` for the class in `app/proguard-rules.pro` |

## Release build

See [SIGNING.md](SIGNING.md) and `ci/build-release.sh`.

## CI

`.github/workflows/android.yml` runs the static check, unit tests, debug build,
lint and instrumented tests on an API 34 emulator, then uploads the debug APK as
an artifact. The release job is manual (`workflow_dispatch`) and gated on
`vars.ENABLE_RELEASE == 'true'` so forks never try to sign.
