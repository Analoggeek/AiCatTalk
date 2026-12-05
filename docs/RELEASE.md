# Releasing CAT TALK AI

`1.0.0` is code-complete and merged to `main`. The pipeline builds, tests and
lints it, and proves the R8 release build on every push. What remains is
**signing**: a signed Play bundle needs a keystore, and that key is the one
artifact that must never be committed.
lints it, and proves the R8 release build on every push.

There are two different things people call "releasing", and only one of them
needs a key:

| Goal | Needs a keystore? | How |
|---|---|---|
| **Installable build for testers/users** | no | push a `v*` tag |
| **Play Store bundle** | **yes** | Option A or B below |

## Installable release (no keystore)

**Shipped:** [`v1.0.0`](https://github.com/Analoggeek/AiCatTalk/releases/tag/v1.0.0)
holds `CAT-TALK-AI-1.0.0-debug.apk` (40.5 MB), built by run
[47487759668](https://github.com/Analoggeek/AiCatTalk/actions/runs/47487759668)
after every gate passed.

For the next version, push a tag and CI publishes the debug-signed APK to a
GitHub Release:

```bash
git tag v1.0.0
git push origin v1.0.0
```

The `publish` job downloads the APK that the `build` job just produced (after the
static check, calibration gate, unit tests, lint and the API 34 instrumented
tests passed), renames it `CAT-TALK-AI-1.0.0-debug.apk`, and creates the release
with install instructions. Users can sideload it; the Play Store will reject it,
because debug signing is not a release identity.

## Play Store bundle (needs a keystore)

State at the time of writing:

| Gate | Status |
|---|---|
| `main` CI (build, lint, unit + instrumented tests) | green |
| Release build compiles with R8 + resource shrinking | green (unsigned) |
| Keystore | **missing** |
| Repository variable `ENABLE_RELEASE` | not set |
| Repository secrets `KEYSTORE_*` / `KEY_*` | not set |

Do the whole thing in about five minutes:

## Option A — build it yourself (recommended for the first release)

```bash
# 1. create the keystore once (keytool ships with the JDK)
mkdir -p ~/keystores
keytool -genkeypair -v -keystore ~/keystores/cattalk-upload.jks \
  -alias cattalk-upload -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=CAT TALK AI, O=Your Name, C=IN"

# 2. point the build at it
export CATTALK_RELEASE_STORE_FILE=~/keystores/cattalk-upload.jks
export CATTALK_RELEASE_STORE_PASSWORD='...'
export CATTALK_RELEASE_KEY_ALIAS=cattalk-upload
export CATTALK_RELEASE_KEY_PASSWORD='...'

# 3. static check -> tests -> signed AAB + APK
./ci/build-release.sh

# 4. verify the signature before uploading anywhere
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

Instead of step 2 you can write the same four names into a git-ignored
`keystore.properties`; both the script and `app/build.gradle.kts` read it.

Back the `.jks` up in two places **now**, and record its SHA-256 fingerprint.
See `docs/SIGNING.md` for what happens if it is lost.

## Option B — let CI build it

1. Repository → Settings → Secrets and variables → Actions:
   - **Secrets:** `KEYSTORE_BASE64` (`base64 -w0 cattalk-upload.jks`),
     `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
   - **Variables:** `ENABLE_RELEASE` = `true`.
2. Actions → *Android CI* → **Run workflow** (branch `main`).
3. Download the `cattalk-release` artifact (`.aab` + `.apk`).

The release job runs the same gates as `ci/build-release.sh` and refuses to
upload an APK that has no signature block.

## Then, in Play Console

Follow `docs/SIGNING.md` §4: enable Play App Signing, upload to internal
testing first, complete Data safety (audio stays on-device; only text is ever
sent, and only with consent), the content-rating questionnaire, and create the
two billing products `cattalk_premium_monthly` and `cattalk_premium_lifetime`.

## Versioning

`versionCode` is **1** and `versionName` is **1.0.0** in
`app/build.gradle.kts`. Increment `versionCode` before every subsequent upload,
including internal tracks — Play rejects a reused code. Keep `CHANGELOG.md` in
step with it.
