#!/usr/bin/env bash
# Build on Kali. Usage: ./scripts/build.sh [debug|release]
set -euo pipefail
MODE="${1:-debug}"
cd "$(dirname "$0")/.."

[ -f local.properties ] || { echo "sdk.dir=${ANDROID_HOME:-$HOME/android-sdk}" > local.properties; }

./gradlew clean
./gradlew testDebugUnitTest
if [ "$MODE" = "release" ]; then
  ./gradlew assembleRelease
  APK=app/build/outputs/apk/release/app-release.apk
else
  ./gradlew assembleDebug
  APK=app/build/outputs/apk/debug/app-debug.apk
fi

echo "✔ APK: $(pwd)/$APK"
ls -l "$APK"
