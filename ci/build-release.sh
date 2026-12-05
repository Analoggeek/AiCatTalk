#!/usr/bin/env bash
# Build a signed release AAB/APK locally.
#
#   export CATTALK_RELEASE_STORE_FILE=/abs/path/release.jks
#   export CATTALK_RELEASE_STORE_PASSWORD=...
#   export CATTALK_RELEASE_KEY_ALIAS=...
#   export CATTALK_RELEASE_KEY_PASSWORD=...
#   ./ci/build-release.sh
#
# See docs/SIGNING.md for keystore creation and Play Console setup.
set -euo pipefail
cd "$(dirname "$0")/.."

# Accept the same keystore.properties file that app/build.gradle.kts reads, so
# the two documented routes (env vars, properties file) behave identically here.
if [ -f keystore.properties ]; then
  while IFS='=' read -r key value; do
    case "$key" in
      \#*|"") continue ;;
      CATTALK_RELEASE_*) [ -z "${!key:-}" ] && export "$key=$value" ;;
    esac
  done < keystore.properties
fi

for var in CATTALK_RELEASE_STORE_FILE CATTALK_RELEASE_STORE_PASSWORD CATTALK_RELEASE_KEY_ALIAS CATTALK_RELEASE_KEY_PASSWORD; do
  if [ -z "${!var:-}" ]; then
    echo "ERROR: $var is not set" >&2
    exit 1
  fi
done

if [ ! -f "$CATTALK_RELEASE_STORE_FILE" ]; then
  echo "ERROR: keystore not found at $CATTALK_RELEASE_STORE_FILE" >&2
  exit 1
fi

echo "== static check =="
python3 tools/static_check.py

echo "== unit tests =="
./gradlew testReleaseUnitTest --stacktrace

echo "== release artifacts =="
./gradlew bundleRelease assembleRelease --stacktrace

echo
echo "Artifacts:"
ls -lh app/build/outputs/bundle/release/*.aab app/build/outputs/apk/release/*.apk 2>/dev/null || true
