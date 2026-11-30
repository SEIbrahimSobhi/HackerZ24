# Architecture

Single-module Android app, Kotlin, no Compose (Material3 + XML + ViewBinding-ready),
clean separation replacing the original one-1078-line-file design.

## Original → v2 mapping (parity)

| Original (MainActivity.kt) | v2 |
|---|---|
| `AccountTabItem` | `model.AccountTabItem` |
| `DeviceProfile` | `model.DeviceProfile` (+ `device_type`,`os_version`,`cookies`,`captured_at`,`source`; key aliases; `met_device_key`) |
| `parseSmartProfileText` | `capture.CaptureParser.parseSmartProfileText` (+cookies; `user_agent` alias) |
| `captureAndAutoSaveProfile` | `capture.WebViewCapture.capture` (+hidden `device_type`/`os_version`/`num_id`; **activates**) |
| `activateProfileSession` | `session.SessionController.activate` (+`met_device_key`, re-apply cookies, `localStorage`) |
| `setInactiveState` | `session.SessionController.setInactive`/`clearSession` (+clearCache/form/history) |
| `injectCredentialsIfPresent` | `session.CredentialInjector.inject` |
| clipboard `OnPrimaryClipChangedListener` + onResume | `capture` + `MainActivity` (thread-safe `AtomicBoolean`) |
| local bridge `127.0.0.1:2424` | `capture.LocalBridgeServer` (UTF-8-safe, token, pool, PNA) |
| bookmarklet | `capture.BookmarkletFactory` (+token) |
| `z24://import` + VIEW file | `capture.DeepLinkHandler` + `MainActivity` |
| `handleIncomingIntent`/`onNewIntent` | `MainActivity` |
| `z24_profiles.json` plaintext | `data.ProfileRepository` **encrypted** `profiles.enc` + **legacy migration** |
| share `*_z24.json` | `ProfileRepository.writeShareFile` + `FileProvider` + **no-secrets option + warning** |
| profile editor / delete / tabs / drawer | `MainActivity` + `activity_main.xml` (**Material3**) |
| `activityLogs` | in-memory log |
| `activateAutoCaptureMode` | `MainActivity.activateAutoCaptureMode` |
| (none) | **`vpn.*` built-in VPN MITM** (new) |
| `setupWebView` | `SessionController.configureWebView` |
| `renderAccountTabs`,`setupAccountTabsListener`,`showAddTabDialog`,`showManageTabsDialog` | `MainActivity` |
| `isOwnAccount`,`num_id`,`password`,`mdk`,`device_id`,`user_agent`,`tabs` | `DeviceProfile` (same JSON keys) |

## Security vs original (explicit improvements)

| Original weakness | v2 |
|---|---|
| plaintext `z24_profiles.json` | Android Keystore AES-256-GCM `profiles.enc` + legacy migration |
| plaintext password + num_id + tokens | same shape but **encrypted at rest**; export **no-secrets** option + warning |
| `allowBackup=true` | `false` + backup/data-extraction exclusions |
| `usesCleartextTraffic=true` | `false` + `networkSecurityConfig` (loopback-only cleartext; trust system+user) |
| hardcoded colors, no styles, unused app_name, no i18n | Material3 theme, light/dark, strings, `values-en` ready, `@string/app_name` |
| no `.gitignore`, committed `app/build/**`+APK+caches, committed `local.properties`, no release/proguard | clean `.gitignore`, no artifacts, `local.properties.example`, `release`+proguard |
| no tests, no CI | unit tests; CI-ready |
| no `<queries>`, `exported=true` everything | `<queries>`, minimal `exported`, `BIND_VPN_SERVICE` |
| open bridge `CORS *` no auth | **token** + restricted CORS + PNA + (recommend locking CORS in prod) + UTF-8-safe + thread pool |
| no synchronization | `synchronized`, `AtomicBoolean`, `runOnUiThread`, UI-thread persistence |
| auto-capture saved but didn't activate; promised but not | **activates**; message matches |
| single Activity 1078 lines | packaged, separated, no-op safe |

## Data flow

```
sources ──► CaptureParser / WebViewCapture / LocalBridgeServer / DeepLink / VPN.TlsInterceptor
         ──► saveAndActivateImportedProfile ──► ProfileRepository(encrypted) + SessionController.activate
         ──► CredentialInjector (on /login) ──► shareProfileFile (FileProvider, no-secrets option)
```
