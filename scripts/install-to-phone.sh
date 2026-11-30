#!/usr/bin/env bash
# Install debug APK to a connected phone over USB. Requires adb + USB debugging.
set -euo pipefail
cd "$(dirname "$0")/.."
APK="app/build/outputs/apk/debug/app-debug.apk"
[ -f "$APK" ] || { echo "Build first: ./scripts/build.sh debug"; exit 1; }

adb start-server
echo "==> connected devices:"; adb devices
adb install -r -t "$APK"     # -r reinstall, -t allow test packages
echo "✔ Installed. Open 'HACKER Z24' on your phone."
echo "  Phone must allow 'Install unknown apps' for your shell/adb, and USB debugging authorized."
