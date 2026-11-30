# Built-in VPN + MITM capture (the new feature)

## What you asked for, restated

Original flow required an **external app (Proxyman)**, manual CA install, manual login/logout,
and reading values by hand — slow. You asked for the app to **start a VPN inside itself**, have the
user **download + install a certificate**, then **enter the site, log in, log out**, and have the
**values + cookies captured automatically**, saved, and shareable, with a better UI. This document
explains **exactly how to build it, what it can and cannot do on Android, and what is implemented
vs. what remains `TODO(verify)`.**

## The exact flow (matches your request)

1. User taps **`drawerVpnStart` → "VPN الالتقاط المدمج"**.
2. App shows a **clear warning**: local-only, own account/own device, installs a CA, removable.
3. App requests VPN consent: `VpnService.prepare(context)` → system dialog → user grants.
4. App needs **`POST_NOTIFICATIONS`** (Android 13+) and foreground-service perms; calls
   `startForegroundService` + `startForeground`.
5. User taps **`drawerCertDownload` → "تحميل شهادة الـ CA"** → app exports **PUBLIC** CA PEM
   (`devicebinding-ca.pem`) → user **downloads + installs it** as a **CA certificate**
   (Android Settings → Security → Encryption & credentials → Install certificate → CA certificate;
   exact path varies by version; Android will warn; user must remove it afterwards).
   **Only our app + apps that trust user CAs will trust interception.**
6. App starts `CaptureVpnService`: builds a **TUN** interface, routes traffic, runs a **local MITM
   proxy**, and `addDisallowedApplication(ourPackage)` + `protect()` so upstream doesn't loop.
7. User opens **the target site in a trusted browser (or our own WebView)**, **logs in**, **logs out**.
8. App inspects **only the chosen host**, extracts `mdk`, `device_id`, cookies, `Set-Cookie`,
   `User-Agent`, site hidden fields (and, **off by default**, `num_id`/`password` from a login POST),
   builds a `DeviceProfile`, **saves it encrypted**, **activates it**, and lets the user **share it
   as a file** (`*_z24.json`, with a secrets warning / no-secrets option).
9. User can **stop VPN** and **uninstall the CA**. **Nothing leaves the device.**

## What is implemented in `vpn/` (scaffold) vs `TODO(verify)`

Implemented (source-level, **not built/verified**):
- `CaptureVpnService : VpnService` lifecycle, `BIND_VPN_SERVICE`, foreground notification,
  `Builder` (address/route/DNS/MTU/`setBlocking`/`addDisallowedApplication`/`setSession`),
  `protect`, `onRevoke`, `onDestroy`, stop action.
- `CaptureVpnController`: `prepare`, `start`, `stop`, `exportCaCertificate`, result wiring.
- `CertificateAuthority` (BouncyCastle): self-signed CA, per-host leaf (SAN, EKU serverAuth,
  BasicConstraints, 825-day validity), cache, **public** cert export. `loadCa()` reload is `TODO`.
- `MitmProxyServer` + `TlsInterceptor` structure; `TargetMatcher.default()` = `metmans.edu.eg` only;
  `CaptureStore`; `onHttpExchange` extracting Cookie/Set-Cookie/mdk/device_id/UA + optional login creds.
- `Tunnel` seam + `NoopTunnel` + `Tun2SocksTunnel` skeleton.

**NOT implemented / must be verified or added** (`TODO(verify)`):
- **A real `Tunnel`.** Android `VpnService` gives **raw IP packets** on a TUN fd. There is **no
  TCP/IP stack in the Android SDK**. You need a **pinned, reviewed native `tun2socks`/`hev-socks5-tunnel`/
  `badvpn`** (`.so` under `app/src/main/jniLibs/<abi>/`, `System.loadLibrary`, JNI) OR a Java TCP/IP
  library, forwarding to our local SOCKS5 at `127.0.0.1:8888`. `NoopTunnel` moves **no** packets.
- **Real SOCKS5 + HTTP CONNECT** state machine in `MitmProxyServer` (`readTargetHost`, `relay`).
- **Real TLS interception**: server-side `SSLSocket` presenting our issued leaf (keystore), client
  side `SSLSocket` to origin **with origin verification against system anchors (do NOT disable)**,
  SNI, ALPN, `protect(fd)`, pumping, HTTP/1.1 + **HTTP/2** handling, reassembly.
- **CA persistence** (`loadCa()`), encrypting `ca.key`, periodic leaf cleanup.
- Exact **Android 14 FGS type/permissions**, `POST_NOTIFICATIONS`, CA-install intent details per OEM.
- Full cleaning of exported temp files.

## Android limitations you must know (honest)

- **No API to create X.509 certs** → **BouncyCastle** required. **No built-in TCP/IP-over-TUN** →
  native tunnel required. This is why it's a scaffold, not a finished app.
- **Android 7+ (API 24+): third-party apps do NOT trust user-added CAs by default.** Only apps with
  `networkSecurityConfig` `<certificates src="user"/>` (like **this app**) and **Chrome** trust them.
  Other apps won't be captured. **Certificate pinning breaks MITM.** Some browsers block user CAs.
- **User CA store ≠ root.** No root needed, but security is weaker; **remove the CA when done**.
- **Don't disable origin TLS verification** on the upstream side, or you've replaced one MITM with a worse one.
- **QUIC/HTTP3** must be blocked; force TCP TLS. **DNS** must be routed/answered.
- **Cleartext** hosts can't be inspected (nothing to decrypt) but can be logged; our config forbids it anyway.
- **Loop prevention** (`addDisallowedApplication`, `protect`) is mandatory or you black-hole traffic.
- Capturing a **login POST password** is the most sensitive part; it's **off by default** and flagged.
- **Private Network Access** may affect the original `http://127.0.0.1` bookmarklet fetch; we emit
  `Access-Control-Allow-Private-Network`. The local bridge already coexists with the simpler path.

## Simpler, robust alternative (recommended too)

Because **this app already embeds its own `WebView`**, for your actual goal (capture `mdk`+
`device_id`+cookies+UA for **this** portal) **you don't need a system VPN at all**: read
`CookieManager` + `localStorage` + hidden fields (`WebViewCapture`, `SessionController`). The VPN is
offered to mimic Proxyman + capture an **external** browser, exactly as requested, as an advanced
option. Ship both: **easy in-app capture by default; VPN+MITM opt-in.**

## Security posture

Local-only; no telemetry; no upstream; targeted host only; own CA; public-only export; encrypted
storage; no backup; `networkSecurityConfig`; clear user warnings + CA removal; not for third parties.
