# Signing and Play Store release

> **Starting from nothing?** Three commands and you have a signed bundle:
>
> ```bash
> mkdir -p ~/keystores
> keytool -genkeypair -v -keystore ~/keystores/cattalk-upload.jks \
>   -alias cattalk-upload -keyalg RSA -keysize 4096 -validity 10000 \
>   -dname "CN=CAT TALK AI, O=Your Name, C=IN"
> ```
>
> `keytool` prompts for the store and key passwords (press Enter twice to use one
> password). Then export the four variables from section 2 and run
> `./ci/build-release.sh`. `keytool` ships with the JDK — if it is missing, a
> `JDK 17` install is what you need, not another tool.

## 1. Create an upload keystore (once, keep it forever)

```bash
keytool -genkeypair -v \
  -keystore ~/keystores/cattalk-upload.jks \
  -alias cattalk-upload \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass 'YOUR_STORE_PASSWORD' \
  -keypass  'YOUR_KEY_PASSWORD' \
  -dname "CN=CAT TALK AI, OU=Mobile, O=Your Company, L=City, S=State, C=IN"
```

Rules:

- **Never** commit the `.jks`, the passwords, or a `keystore.properties` file.
- Back it up in at least two places. Losing an upload key means a support request
  to Google and a delay; losing an app-signing key with Play App Signing enabled
  is recoverable, losing it without is not.
- `keytool -list -v -keystore ...` should show the SHA-256 fingerprint — record it
  in your password manager alongside the file.

## 2. Provide the credentials

Option A — environment variables (used by `ci/build-release.sh` and CI):

```bash
export CATTALK_RELEASE_STORE_FILE=/abs/path/cattalk-upload.jks
export CATTALK_RELEASE_STORE_PASSWORD=...
export CATTALK_RELEASE_KEY_ALIAS=cattalk-upload
export CATTALK_RELEASE_KEY_PASSWORD=...
./ci/build-release.sh
```

Option B — `keystore.properties` in the repo root (git-ignored). Use the same
names as the environment variables, so the two paths are interchangeable:

```properties
CATTALK_RELEASE_STORE_FILE=/abs/path/cattalk-upload.jks
CATTALK_RELEASE_STORE_PASSWORD=...
CATTALK_RELEASE_KEY_ALIAS=cattalk-upload
CATTALK_RELEASE_KEY_PASSWORD=...
```

`app/build.gradle.kts` reads `keystore.properties`, then `local.properties`, then
the Gradle property of the same name, and only enables
`signingConfigs.release` when the store file exists — so debug builds work with
no signing setup at all. Confirm the file is ignored before you write it:

```bash
git check-ignore -v keystore.properties   # must print a .gitignore match
```

## 3. Build

```bash
./gradlew bundleRelease     # → app/build/outputs/bundle/release/app-release.aab
./gradlew assembleRelease   # → app/build/outputs/apk/release/app-release.apk
```

Verify before uploading:

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
bundletool build-apks --bundle=app-release.aab --output=cattalk.apks \
  --ks=cattalk-upload.jks --ks-key-alias=cattalk-upload
```

## 4. Play Console checklist

1. Enable **Play App Signing** (recommended: Google holds the app-signing key).
2. Upload the `.aab` to an **internal testing** track first.
3. Complete Data safety: the app records audio **only on user action**, stores it
   locally, and sends audio **never** — only text/feature summaries when the user
   has opted into cloud AI. Declare accordingly.
4. Content rating questionnaire: no user-generated content sharing, no ads.
5. Billing: create the products `cattalk_premium_monthly` and
   `cattalk_premium_lifetime`, add licence testers, verify purchases and restores
   on an internal-testing build.
6. Privacy policy URL — publish `docs/PRIVACY.md` content on your site.

## 5. Versioning

`versionCode` / `versionName` live in `app/build.gradle.kts`. Increment
`versionCode` for **every** upload, including internal tracks.

## 6. If the keystore is lost

- **Upload key lost, Play App Signing enabled** (the default for new apps):
  Google holds the app-signing key, so you request an upload-key reset in Play
  Console → Setup → App signing. Users keep updating normally.
- **Upload key lost, Play App Signing disabled:** you cannot update the listing
  under the same package. This is the one mistake with no recovery, which is why
  section 1 says back the file up twice.
- **App-signing key lost with Play App Signing enabled:** Google can reset it,
  but every user must reinstall.

Back up the `.jks` to at least two places (a password manager attachment plus
offline media) and record the SHA-256 fingerprint from
`keytool -list -v -keystore ... -storepass ...` next to it.

## 7. Key rotation

With Play App Signing you can request an upload-key reset without losing installs.
Without it, a new key means a new package listing. Document whichever model you
choose in your release runbook.
