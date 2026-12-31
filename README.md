# TailRemote Viewer (Unofficial) for Android

> **Disclaimer:** This is an **unofficial, independent third-party Android WebView wrapper** for [TailRemote](https://github.com/LewisOrton/tailremote) over [Tailscale](https://tailscale.com/). It is not affiliated with or endorsed by TailRemote or Tailscale.

A lightweight (~1.6 MB) Android viewer that opens your TailRemote hosts inside an **isolated Android System WebView** (Chromium engine) with **zero Chrome profile** and **strict Tailscale HTTPS (`*.ts.net`) enforcement**.

## Features
- **Isolated Chromium engine (no Chrome profile):** Runs on Android System WebView completely isolated from Google Chrome (no Google account, bookmarks, tabs, history, or address bar). TailRemote's own UI preferences (`localStorage` / cookies) persist inside this app's private sandbox, with a one-tap **Clear Isolated WebView Data** button in settings.
- **Saved hosts + Home Screen shortcuts + Per-host orientation:** Add, edit, pin, and delete `https://<host>.ts.net:7443` hosts, set per-host orientation overrides, scan TailRemote QR codes, or pin **1-tap Home Screen shortcuts** directly to any machine.
- **Optional Tailnet host sync + clean Filter menu:** Connect a **read-only** Tailscale OAuth client (`devices:core:read`) or API access token (encrypted locally with Android Keystore AES-256-GCM) to list your tailnet machines, live-probe `:7443/api/status`, and filter by **Desktops only**, **Online only**, or **TailRemote ready only**.
- **Tailscale-only security + optional Biometric Lock:** Enforces `https://*.ts.net` on top-level navigation, WebRTC permissions, downloads, and JS bridges; disables cleartext HTTP (`usesCleartextTraffic="false"`); rejects invalid TLS certificates; and offers optional **Fingerprint / Face / PIN app lock**.
- **Remote workstation viewer UX:**
  - Fullscreen immersive mode + keep-screen-on + **Gboard auto-resize** (`imePadding` so the keyboard never covers your desktop)
  - Auto-collapsing **Side-Edge Floating Pill** (draggable up/down, snaps left/right) expanding to show **Host Name**, **Tailnet FQDN**, **live Tailscale IP + latency**, **Quick Host Switcher**, **1-tap Rotate**, **Editable Two-Way Clipboard Manager**, **Reload**, and **Disconnect**
  - **Two-way Clipboard Manager + native WebView clipboard bridge:** Pull text from your Mac/PC (`GET /api/clipboard`) or phone, edit freely with Gboard, and send straight back (`POST /api/clipboard`)
  - **Remote → Phone file downloads** (including WebRTC `blob:` transfers saved straight to Android Downloads) and Android file picker for uploads
  - **Wi-Fi ↔ 5G network-switch banner** with 1-tap reconnect, Bluetooth keyboard `Esc` forwarding, and accidental back-swipe confirmation guard
- **Encrypted Backup & Restore (Google Drive / Files):** Export and restore saved hosts, per-host preferences, viewer settings, and **PBKDF2 + AES-256-GCM encrypted** Tailscale OAuth/API credentials directly via Android's system file picker (Google Drive or local storage) — no Google Sign-In required inside the app.

## Download & Install
1. Download the latest `TailRemoteViewer-v*.apk` from [**Releases**](https://github.com/charlotte-lau-hk/tailremote-viewer-android/releases).
2. Open the APK on your Android phone (Android 8.0+ / API 26+) and allow **Install unknown apps** when prompted.
3. Make sure the **Tailscale** Android app is connected to your tailnet.

> **Tip (Auto-updates):** Track and auto-update directly from GitHub Releases using [Obtainium](https://github.com/ImranR98/Obtainium).

> **Tip (Using another VPN on Android):** Android allows one active VPN per profile. Keep another VPN running in your Personal profile while running **Tailscale + TailRemote Viewer** inside an Android **Work Profile** (e.g., via Shelter or Insular).

## Optional: Automatic Tailnet Host List
Android sandboxing prevents apps from reading the Tailscale Android app's local peer list directly. To populate your tailnet devices automatically:
1. Open the **Tailscale Admin Console** → **Settings** → **Trust credentials** → **OAuth clients**.
2. Create an OAuth client with **only** read access to Devices (`devices:core:read`). OAuth clients never expire.
3. In **TailRemote Viewer (Unofficial)**, tap the cloud-sync icon in the top bar, choose **OAuth Client (Recommended)**, and enter your **Client ID** and **Client Secret**.

## Build from Source
```bash
./gradlew assembleRelease
```

To sign with your own release keystore locally:
```bash
export KEYSTORE_FILE=/path/to/release.keystore
export KEYSTORE_PASSWORD="..."
export KEY_ALIAS="tailremote"
export KEY_PASSWORD="..."
./gradlew assembleRelease
```

## License
[MIT](LICENSE)
