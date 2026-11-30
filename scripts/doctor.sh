#!/usr/bin/env bash
# Environment sanity checks.
set -uo pipefail
ok(){ echo "✔ $*"; }; bad(){ echo "✖ $*"; }
command -v java >/dev/null && ok "java: $(java -version 2>&1|head -1)" || bad "java not found (need JDK 17)"
java -version 2>&1 | grep -q '"17' && ok "JDK 17" || bad "need JDK 17 (this project: sourceCompatibility 17)"
[ -n "${ANDROID_HOME:-}" ] && ok "ANDROID_HOME=$ANDROID_HOME" || bad "ANDROID_HOME not set"
[ -n "${ANDROID_SDK_ROOT:-}" ] && ok "ANDROID_SDK_ROOT=$ANDROID_SDK_ROOT" || true
[ -f local.properties ] && ok "local.properties present" || bad "create local.properties (sdk.dir=...)"
command -v adb >/dev/null && ok "adb present" || bad "adb not found (platform-tools)"
[ -d "${ANDROID_HOME:-/nonexistent}/platforms/android-35" ] && ok "platform android-35" || bad "missing platforms;android-35"
[ -x ./gradlew ] && ok "gradlew executable" || bad "chmod +x gradlew"
adb devices 2>/dev/null | tail -n +2 | grep -q device && ok "a phone is connected" || echo "• no phone connected (fine for build)"
