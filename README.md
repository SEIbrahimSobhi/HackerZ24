# HACKER Z24  (package `com.example.devicebindingpoc`)

A **brand-new, clean** build (not the old broken code) with the **same name, same idea, same
features as the original `DeviceBindingPoC`/`HACKER Z24`, PLUS the added feature**:

> **Built-in VPN (MITM) capture + local CA certificate + capture from external Chrome — in addition
> to the in-app `WebView`.** 

**Personal use + user has permission. Local-only. Nothing is sent off-device.**

## Kept from the original (parity) — including WebView
- **Embedded `WebView`** + JS + DOM storage + progress; `WebView` capture after login; `CookieManager`.
- Device-binding replay: clear storage/cookies/cache → set UA → set `mdk` + `device_id` cookies →
  re-apply captured cookies → load first tab; auto-fill `num_id`+`password` on `/login`.
- Profile manager + per-account **Tabs**; `z24://import` + file `VIEW`; **local bridge `127.0.0.1:2424`**;
  **bookmarklet `Z24_Extractor`**; **Smart-Paste clipboard**; manual profiles; share `*_z24.json`;
  activity log. Same profile JSON shape.
- Same app name **HACKER Z24**, same `applicationId`/`namespace` `com.example.devicebindingpoc`.

## Added (new)
- **`vpn.*` built-in VPN + MITM + local CA + Chrome capture** (in addition to WebView/external).
- **Material 3** improved design; **encrypted** storage; **hardened** security; clean project;
  tests; `.gitignore`; `local.properties.example`; `release`+proguard; no committed artifacts.

## Honest status
Clean scaffold, **not built/verified here** (no Android SDK). VPN core `TODO(verify)`; needs a
**pinned native `tun2socks`/`hev-socks5-tunnel`/`badvpn`** + origin-verifying TLS + on-device test +
manual CA install. **Android 7+ doesn't trust user CAs for third-party apps; pinning breaks MITM.**
See `docs/`. Build on your machine with Android Studio. Personal use + permission; still local-only.
