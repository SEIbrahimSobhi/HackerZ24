# دليل `HACKER Z24` على Kali Linux — كل الأوامر + كل الخطوات (بالتفصيل)

> **التطبيق:** `HACKER Z24` — **نفس الفكرة القديمة + `WebView` + الميزة المضافة (VPN مدمج + شهادة CA + التقاط من Chrome)**، كود نظيف من الصفر، للاستخدام **الشخصي + بتصريح**. **محلي بالكامل، مفيش أي إرسال لأي خادم خارجي.** 
> **الريبو:** `https://github.com/SEIbrahimSobhi/HackerZ24` (public، branch `main`). **package:** `com.example.devicebindingpoc`. 
> **مهم:** التطبيق **scaffold مش مُتحقق بالتجميع**، و**ميزة الـ VPN/MITM `TODO(verify)`** ومحتاج **مكتبة native + شهادة يدوية + اختبار جهاز حقيقي**؛ **مش أدّعي إنه «شغّال 100%».** التحقق النهائي عليك. **مفيش أي توكن أو مفتاح مطلوب في الملف ده.**

---

## ٠. المتطلبات (مرة واحدة)

- **Kali Linux** (أو Debian/Ubuntu). 
- **JDK 17** إجباري (`openjdk-17-jdk`). المشروع `sourceCompatibility = 17`. 
- **Android SDK** + `platforms;android-35` + `build-tools;35.0.0` + `platform-tools`. 
- `git`, `adb`, `unzip`, `wget`, `curl`. 
- **GitHub auth** للرفع فقط (مش للتنزيل، الريبو public): `gh auth login` **أو** SSH key **أو** HTTPS + **Personal Access Token بصلاحية `repo`** (ما يظهرش وما يتحطش في الملفات، و**امسحه بعد الاستخدام**). 
- **هاتف أندرويد** + **Developer options + USB debugging**. 
- Kali من **root**: استخدم مستخدم عادي للـ SDK و`adb`. 

> **أمان:** **متلزقش أي توكن/مفتاح** في الشات أو الملفات. `.gitignore` بيمنع رفع `local.properties`, `*.apk`, `*.jks/keystore`, `*.pem/key`, CA. `allowBackup=false`. **توكن مكشوف = امسحه (Revoke).** 

---

## ١. تحديث النظام + تثبيت الأدوات (Kali)

```bash
sudo apt update && sudo apt full-upgrade -y
sudo apt install -y \
  openjdk-17-jdk \
  git curl wget unzip \
  android-tools-adb \
  build-essential \
  ca-certificates
# gh CLI (اختياري للرفع):
sudo apt install -y gh

# تأكد من Java 17:
java -version
update-alternatives --list java || true
```
**لو فيه أكتر من Java:** `sudo update-alternatives --config java` واختار **17**. 

---

## ٢. Android SDK على Kali (command-line tools)

```bash
export ANDROID_HOME="$HOME/android-sdk"
mkdir -p "$ANDROID_HOME/cmdline-tools"
cd /tmp

# نزّل أحدث "command-line tools" من:
#   https://developer.android.com/studio#command-tools
# الاسم والإصدار بيتغيّر؛ مثال (لو لسه شغّال):
wget -O cmdtools.zip "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"

unzip -q cmdtools.zip -d "$ANDROID_HOME/cmdline-tools"
# لازم يبقى داخل مجلد اسمه 'latest':
mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest" 2>/dev/null || true

# PATH في ~/.bashrc:
cat >> ~/.bashrc <<'EOF'
export ANDROID_HOME="$HOME/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/35.0.0:$PATH"
EOF
source ~/.bashrc

# قبول الرخص:
yes | sdkmanager --licenses

# تثبيت المطلوبات:
sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"

# تحقق:
sdkmanager --version
adb version
ls "$ANDROID_HOME/platforms"
```

### أو سكربت جاهز (موجود في المشروع)
```bash
./scripts/setup-kali-android-sdk.sh
source ~/.bashrc
```

---

## ٣. تنزيل المشروع من GitHub

```bash
cd ~
git clone https://github.com/SEIbrahimSobhi/HackerZ24.git
cd HackerZ24

# الريبو public؛ لو كان private تحتاج auth:
#   gh auth login                                 # أو SSH key أو HTTPS token
```

---

## ٤. إعداد محلي (`local.properties` — مش مرفوع)

```bash
cp local.properties.example local.properties
# حط مسار SDK:
printf 'sdk.dir=%s\n' "$ANDROID_HOME" >> local.properties
cat local.properties
# مترفعش local.properties
```

**`.gitignore` بيمنعه.** لو ما فيش `local.properties`، `./gradlew` يستخدم `ANDROID_HOME`. 

---

## ٥. فحوصات قبل البناء (`doctor`)

```bash
./scripts/doctor.sh
# يفحص: java17, ANDROID_HOME, local.properties, adb, platform-35, gradlew, هاتف موصّل
```

---

## ٦. بناء التطبيق (APK)

```bash
# البناء الكامل + اختبارات + debug APK:
./gradlew clean
./gradlew testDebugUnitTest
./gradlew assembleDebug

# الناتج:
ls -l app/build/outputs/apk/debug/app-debug.apk
```

### أو سكربت جاهز
```bash
./scripts/build.sh debug      # clean + test + assembleDebug
# ./scripts/build.sh release  # يحتاج signing بتاعك (انظر §١١)
```

**لو التجميع فشل:** المشروع scaffold؛ اقرا `TODO(verify)`، صحّح أسماء AndroidX/Material مع نسخك، **أضف native tunnel للـ VPN** (§٩). **مفيش pre-built APK.** `gradlew` ينزّل Gradle 8.5 + AGP 8.5.2 + الـ deps من `google()`+`mavenCentral()`. 

---

## ٧. ترسله لهاتفك (ADB)

### (أ) تفعيل على الهاتف
1. الإعدادات ← **حول الهاتف**. 
2. اضغط **رقم الإصدار (Build number)** **7 مرات**. 
3. ارجع ← **خيارات المطوّر (Developer options)**. 
4. فعّل **تصحيح USB (USB debugging)**. 
5. (للتثبيت اليدوي) اسمح **«تثبيت تطبيقات غير معروفة» (Install unknown apps)**. 
6. وصّل USB ← اقبل **prompt التصحيح** على الهاتف. 

### (ب) عبر USB
```bash
adb start-server
adb devices                 # لازم تظهر 'device' (مش unauthorized/offline)
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
```
`-r` reinstall، `-t` test packages. 

### (ج) أو سكربت جاهز
```bash
./scripts/install-to-phone.sh
```

### (د) Wireless ADB (أندرويد 11+)
```bash
# على الهاتف: خيارات المطوّر → تصحيح Wi-Fi → Pair device with pairing code
adb pair <IP>:<PAIR_PORT>     # أدخل الكود
adb connect <IP>:<PORT>
adb devices
adb install -r -t app-debug.apk
```

### (هـ) يدويًا (من غير ADB)
```bash
# انسخ app-debug.apk للهاتف وافتحه، واسمح "تثبيت غير معروف"
cp app/build/outputs/apk/debug/app-debug.apk ~/
```

**Kali adb:** `sudo apt install android-tools-adb`؛ مسار `$ANDROID_HOME/platform-tools`. **`adb unauthorized`** → اقبل على الهاتف. 

---

## ٨. أول تشغيل على الهاتف + الأذونات

1. افتح **HACKER Z24**. 
2. اسمح **VPN** عند `VpnService.prepare`. 
3. اسمح **الإشعارات** (`POST_NOTIFICATIONS`, Android 13+). 
4. foreground service. 
5. **لا إرسال لأي خادم خارجي.** 

---

## ٩. الميزة المضافة: VPN مدمج + شهادة CA + التقاط من Chrome

### (أ) تحميل وتثبيت الشهادة (CA) — يدوي
1. في التطبيق اضغط **تحميل الشهادة / تثبيت CA** → التطبيق يصدّر **PUBLIC CA PEM** (مفتاح CA **مش** يتصدّر). 
2. ثبّتها كـ **CA certificate**: الإعدادات ← **الأمان** ← **التشفير وبيانات الاعتماد** ← **تثبيت شهادة** ← **شهادة CA** (المسار يختلف حسب الشركة/الإصدار). 
3. النظام **يحذّرك**؛ أنت **تؤكد**. **احذف الشهادة بعد الانتهاء.** 

### (ب) تشغيل VPN الالتقاط
- في التطبيق ابدأ الالتقاط. التطبيق يشغّل **VPN محلي** (TUN) + **MITM proxy** + يفتح **Chrome** (`com.android.chrome`) على `https://<الموقع>/login`. 

### (ج) التدفق
1. إذن VPN. 2. تثبيت CA. 3. **افتح Chrome** على الموقع. 4. **سجّل دخول بحسابك.** 5. **سجّل خروج.** 6. عد للتطبيق: **التقاط `mdk` + `device_id` + cookies + `Set-Cookie` + User-Agent** → **حفظ مشفّر + مشاركة ملف**. 7. **إيقاف VPN + حذف CA.** 

### (د) **الـ VPN ده scaffold — `TODO(verify)` (صادق)**
- **أندرويد مفيش API لإنشاء X.509** → `BouncyCastle`. 
- **`VpnService` يدّي TUN raw IP؛ مفيش TCP/IP-over-TUN في SDK** → **مكتبة native مثبّتة (`tun2socks`/`hev-socks5-tunnel`/`badvpn` `.so`+JNI، أو Java lib)** + **`protect(fd)` + `addDisallowedApplication(self)` + منع loops + منع QUIC/HTTP3**. `NativeTunnel` `TODO`. 
- **TLS-MITM كاملة `TODO`:** SSLSocket server بالـ leaf + **تحقق شهادة الأصل** + SNI + ALPN + **HTTP/1.1 + HTTP/2**. 
- **أندرويد 7+ (API24+): التطبيقات مش بتثق بـ user CA افتراضيًا + `networkSecurityConfig` + Chrome بيثق + `certificate pinning` يكسر + بعض المتصفحات تمنع.** 
- **inspect هوست واحد بس + محلي بالكامل + لا إرسال خارجي + `captureLoginCredentials` off by default + المستخدم يحذف CA + Stop VPN.** 

---

## ١٠. اختبار على الهاتف (Checklist تفصيلي)

### `WebView` (الفكرة القديمة، محفوظة + WebView رجع)
- [ ] `WebView` يفتح `https://student.metmans.edu.eg/login`. 
- [ ] **سجّل دخول بحسابك** → التقاط تلقائي عند `/home`|`/student/`|`/mail` → **حفظ + تفعيل**. 
- [ ] `mdk`+`device_id`+UA+`met_device_key`, `mdk` 5y `Secure;SameSite=Lax`, كوكيز. 
- [ ] **ملء تلقائي** `num_id`+`password` على `/login`. 
- [ ] **إنشاء/تعديل/حذف** بروفايل, `isOwnAccount`, **Tabs +/-**. 
- [ ] **Smart-Paste حافظة**, **جسر `127.0.0.1:2424`**, **bookmarklet `Z24_Extractor`**, **`z24://import`**, **استيراد ملف**. 
- [ ] **مشاركة `*_z24.json`** (بدون أسرار / بالكامل + تحذير), **مسح جلسة**, **سجل**. 
- [ ] **تخزين مشفّر (Keystore AES-256-GCM)**, مفيش backup, مفيش cleartext. 

### VPN + Chrome (الميزة المضافة): `TODO(verify)` + native tunnel
- [ ] إذن VPN + CA + **Chrome**. 
- [ ] login → logout → التقاط + حفظ + مشاركة. 
- [ ] محلي بالكامل + **Stop VPN** + **حذف CA**. 

---

## ١١. Release (اختياري)
```bash
# أضف signingConfig بنفسك (keystore مش مرفوع):
#   signingConfigs { release { storeFile=...; storePassword=...; keyAlias=...; keyPassword=... } }
./scripts/build.sh release
# الناتج app/build/outputs/apk/release/app-release.apk
```
**keystore + توكنات مش مرفوعة.** 

---

## ١٢. رفع/تحديث GitHub (لو عايز)

```bash
# gh auth login   أو SSH key أو HTTPS token (ما يظهرش + امسحه بعد)
cd ~/HackerZ24
git add -A
git commit -m "تحديث"
git push origin main
```
**`.gitignore`** + **ما ترفعش** `local.properties`, `*.apk`, keys, CA, `build/`. 

---

## ١٣. الأوامر السريعة (ملخص)

```bash
sudo apt update && sudo apt install -y openjdk-17-jdk git android-tools-adb unzip wget curl
# + Android SDK (§٢) + ANDROID_HOME + sdkmanager licenses + platform-35 + build-tools
git clone https://github.com/SEIbrahimSobhi/HackerZ24.git && cd HackerZ24
cp local.properties.example local.properties && printf 'sdk.dir=%s\n' "$ANDROID_HOME" >> local.properties
./scripts/doctor.sh
./gradlew clean testDebugUnitTest assembleDebug
adb devices && adb install -r -t app/build/outputs/apk/debug/app-debug.apk
# على الهاتف: Developer options → USB debugging; اسمح VPN + إشعارات; ثبّت CA; Chrome; login→logout; اختبر; احذف CA.
```

---

## ١٤. أخطاء شائعة وحلها

| المشكلة | الحل |
|---|---|
| `java not found` / مش JDK17 | `sudo apt install openjdk-17-jdk` + `update-alternatives --config java` |
| `SDK location not found` | `cp local.properties.example local.properties` + `sdk.dir=$ANDROID_HOME` أو `export ANDROID_HOME` |
| `sdkmanager` licenses | `yes \| sdkmanager --licenses` |
| `gradlew: Permission denied` | `chmod +x gradlew` |
| رابط command-line tools فشل | نزّل أحدث من `developer.android.com/studio#command-tools` → `cmdline-tools/latest` |
| `adb unauthorized` | اقبل prompt على الهاتف + `adb kill-server && adb start-server` |
| `adb: no devices` | USB debugging + كابل + wireless pair/connect + `adb devices` |
| `INSTALL_PARSE_FAILED` | تأكد APK كامل + `adb install -r -t` + مساحة |
| CA مش بيشتغل | user CA + Android7+ + `networkSecurityConfig` + pinning + حذف CA |
| VPN مش بيلتقط | `TODO(verify)` + **native tunnel** + `protect` + `addDisallowedApplication` + لا تلغي TLS + منع QUIC + HTTP2 |
| التجميع scaffold | اقرا `TODO(verify)`, صحّح أسماء libs، **ابعت رسالة الخطأ** |

---

## ١٥. الحقيقة الكاملة + الأمان

- **مش اتبنى ولم أتحقق** في هذه البيئة. **التجميع + الاختبار على Kali + الهاتف عليك.** 
- **VPN/MITM `TODO(verify)`.** 
- **محلي بالكامل + لا إرسال خارجي + لا telemetry.** 
- **استخدام شخصي + تصريح.** 
- **مفيش توكنات/مفاتيح/CA/`local.properties`/APK مرفوعة.** **امسح أي توكن اتكتب وامسح CA.** 
- **الأصلي البايظ مش مستخدم ولا مرفوع.** 
