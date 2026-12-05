# Building CAT TALK AI

## Where the APK comes from

The authoring environment has **no JDK, no Android SDK, and no network route to
Google Maven or Maven Central**, so Gradle cannot run there. The project is
delivered as source and is built by CI
(`.github/workflows/android.yml`), which compiles the app, runs the unit and
instrumented tests, lints, and uploads a `cattalk-debug-apk` artifact. No APK is
committed to the repository.

## Requirements

| Tool | Version |
|---|---|
| JDK | 17 (Temurin recommended) |
| Android SDK | Platform 34, Build-Tools 34.0.0 |
| Gradle | 8.7 — use the committed wrapper (`./gradlew`), no install needed |
| Android Studio | Ladybug (2024.2.1) or newer |
| Python | 3.10+ (only for the repo tools) |

`local.properties` (not committed) must contain:

```properties
sdk.dir=/absolute/path/to/Android/sdk
```

Copy `local.properties.example` as a starting point.

## First build

```bash
# The wrapper (script + gradle-wrapper.jar) is committed; no Gradle install needed.
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

If the wrapper is ever missing, regenerate it once with a local Gradle:
`gradle wrapper --gradle-version 8.7`.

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

## Shipping a signed release

The wrapper, the signing config and the R8 rules are all in place, and CI proves
the release build (unsigned) on every push — so the only missing input is your
keystore.

1. **Create the keystore once** (needs `keytool`, which ships with the JDK):

   ```bash
   mkdir -p ~/keystores
   keytool -genkeypair -v -keystore ~/keystores/cattalk-upload.jks \
     -alias cattalk-upload -keyalg RSA -keysize 4096 -validity 10000 \
     -dname "CN=CAT TALK AI, O=Your Name, C=IN"
   ```

2. **Build the signed bundle:**

   ```bash
   export CATTALK_RELEASE_STORE_FILE=~/keystores/cattalk-upload.jks
   export CATTALK_RELEASE_STORE_PASSWORD='...'
   export CATTALK_RELEASE_KEY_ALIAS=cattalk-upload
   export CATTALK_RELEASE_KEY_PASSWORD='...'
   ./ci/build-release.sh
   ```

   Or put the same four names in a git-ignored `keystore.properties` and just run
   the script. Output: `app/build/outputs/bundle/release/app-release.aab`
   (Play) and `app/build/outputs/apk/release/app-release.apk` (testing).

3. **Verify before uploading:**

   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```

4. **Upload** the `.aab` to the internal-testing track first. Details, the Play
   checklist and key-recovery options are in `docs/SIGNING.md`.

CI can build it instead: add `KEYSTORE_BASE64` (the `.jks` base64-encoded),
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` as repository secrets, set
the repository variable `ENABLE_RELEASE=true`, then run the "Signed release
bundle (optional)" workflow manually.
