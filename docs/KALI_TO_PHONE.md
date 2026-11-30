# Kali Linux → GitHub → build → phone → test

## 0. Honest prerequisites
- JDK **17**. Android SDK **API 35** + build-tools. `git`. `adb`. `gh` (optional, for GitHub).
- This app has a **`vpn` scaffold**: `assembleDebug` builds **only if** it compiles; the **VPN
  capture needs a pinned native `tun2socks`/`hev-socks5-tunnel`/`badvpn`** + origin-verifying TLS
  to actually capture. Non-VPN features are plain Android. **Not pre-verified.**
- Personal use + permission; local-only; no off-device.

## 1. Push to GitHub (from Kali or this folder)
```bash
./scripts/push-github.sh <YOUR-GITHUB-USER-OR-ORG> HackerZ24 private
# needs: gh auth login   OR   SSH key   OR   HTTPS + Personal Access Token
```
`.gitignore` excludes `build/`, `local.properties`, `*.apk`, `*.jks/keystore`, `*.pem/key`, CA keys.
**Never commit `local.properties`, signing keys, or the on-device CA.**

## 2. On Kali: get the code
```bash
sudo apt update
sudo apt install -y openjdk-17-jdk git adb unzip wget curl gh   # adb may be 'android-tools-adb'
git clone https://github.com/<YOU>/HackerZ24.git
cd HackerZ24
```

## 3. Android SDK on Kali
```bash
./scripts/setup-kali-android-sdk.sh      # installs JDK17 + ~/android-sdk + platform 35 + build-tools + adb
source ~/.bashrc
cp local.properties.example local.properties
printf 'sdk.dir=%s\n' "$ANDROID_HOME" >> local.properties    # local.properties NOT committed
./scripts/doctor.sh
```
If `sdkmanager` URL changed, grab latest command-line tools from https://developer.android.com/studio#command-tools.

## 4. Build
```bash
./scripts/build.sh debug      # ./gradlew clean + test + assembleDebug -> app-debug.apk
# ./scripts/build.sh release  # needs YOUR signing config added
```
Output: `app/build/outputs/apk/debug/app-debug.apk`.
If it doesn't compile, read `TODO(verify)`, fix AndroidX/Material names for your versions, add native tunnel. **Nothing is pre-built.**

## 5. Phone
**Enable:** Settings → About phone → tap Build number ×7 → Developer options → **USB debugging**.
On phone, allow "Install unknown apps" for your file manager **and** USB-debugging prompt.

**Connect USB:** `adb devices` must show `device`. Then `./scripts/install-to-phone.sh`.
**OR wireless:** `adb pair <ip>:<pair-port>`, `adb connect <ip>:<port>`, `adb install -r app-debug.apk`.
**OR manual:** copy `app-debug.apk` to phone, open it, allow unknown apps. No Kali needed to run.

## 6. First run on phone
1. Open **HACKER Z24**. Grant **VPN** (`VpnService.prepare`) + **notifications** when asked.
2. **Download + install CA** → install as **CA certificate** (Settings → Security → Encryption &
   credentials → Install certificate → CA). Android warns; you confirm; **remove it when done.**
3. **Embedded WebView test** OR **VPN/Chrome test** below.
4. Logs/`Snackbar` show activity. **No off-device sending.**

## 7. Test checklist

**WebView (original idea, kept):**
- [ ] WebView loads `https://student.metmans.edu.eg/login`.
- [ ] Login your own account → auto-capture triggers on `/home`|`/student/`|`/mail` → saved + activated.
- [ ] `mdk`+`device_id`+UA restored; `met_device_key`; auto-fill `num_id`/`password` on `/login`.
- [ ] Add/edit/delete profile, tabs, share (with/without secrets), import, clear session, logs.

**VPN + Chrome (added feature):** `TODO(verify)` + native tunnel required.
- [ ] VPN consent granted; CA installed; **Chrome** (not WebView) used.
- [ ] Open target in Chrome → login → logout → capture `mdk`+`device_id`+cookies+UA → saved + shareable.
- [ ] Only chosen host inspected; nothing sent off-device; Stop VPN; **remove CA**.

## 8. Backup/security notes
`allowBackup=false`, encrypted `sessions.enc`/`profiles.enc`, no cleartext, `networkSecurityConfig`,
local-only bridge + token, manual share (no-secrets option). Personal use + permission still required.
