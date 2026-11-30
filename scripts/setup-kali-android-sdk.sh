#!/usr/bin/env bash
# Install JDK 17 + Android SDK (command-line tools) on Kali/Debian. Run as a normal user with sudo.
set -euo pipefail

SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
API=35; BUILD_TOOLS=35.0.0

echo "==> apt update + install JDK 17 + deps"
sudo apt-get update
sudo apt-get install -y openjdk-17-jdk unzip wget curl git

echo "==> Android SDK root: $SDK_ROOT"
mkdir -p "$SDK_ROOT/cmdline-tools"

if [ ! -d "$SDK_ROOT/cmdline-tools/latest" ]; then
  TMP="$(mktemp -d)"
  # Latest commandline-tools URL changes; check https://developer.android.com/studio#command-tools
  wget -O "$TMP/cmdtools.zip" "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
  unzip -q "$TMP/cmdtools.zip" -d "$TMP"
  mv "$TMP/cmdline-tools" "$SDK_ROOT/cmdline-tools/latest"
fi

SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
export ANDROID_SDK_ROOT="$SDK_ROOT" ANDROID_HOME="$SDK_ROOT"
export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$SDK_ROOT/platform-tools:$SDK_ROOT/build-tools/$BUILD_TOOLS:$PATH"

echo "==> accept licenses"
yes | "$SDKMANAGER" --licenses >/dev/null || true

echo "==> install platform $API + build-tools + platform-tools"
"$SDKMANAGER" "platforms;android-$API" "build-tools;$BUILD_TOOLS" "platform-tools"

cat >> "$HOME/.bashrc" <<EOF

# Android SDK (added by setup-kali-android-sdk.sh)
export ANDROID_HOME="$SDK_ROOT"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export PATH="\$ANDROID_HOME/cmdline-tools/latest/bin:\$ANDROID_HOME/platform-tools:\$ANDROID_HOME/build-tools/$BUILD_TOOLS:\$PATH"
EOF

echo
echo "✔ Done. Run:  source ~/.bashrc"
echo "  Then in the project:  printf 'sdk.dir=%s\\n' \"\$ANDROID_HOME\" > local.properties   (NOT committed)"
echo "  Java: $(java -version 2>&1 | head -1)"
