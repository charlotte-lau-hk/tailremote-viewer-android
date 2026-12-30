# TailRemote Viewer (Unofficial) for Android

> **Disclaimer:** This is an **unofficial, independent third-party Android WebView wrapper** for [TailRemote](https://github.com/LewisOrton/tailremote) over [Tailscale](https://tailscale.com/). It is not affiliated with or endorsed by TailRemote or Tailscale.

A lightweight (~1.5 MB) Android viewer that opens your TailRemote hosts inside an **isolated Android System WebView** (Chromium engine) with **zero Chrome profile** and **strict Tailscale HTTPS (`*.ts.net`) enforcement**.

## Features
- **Isolated Chromium engine (no Chrome profile):** Runs on Android System WebView completely isolated from Google Chrome (no Google account, bookmarks, tabs, history, or address bar). TailRemote's own UI preferences (`localStorage` / cookies) persist inside this app's private sandbox, with a one-tap **Clear Isolated WebView Data** button in settings.
- **Saved hosts list + QR scanner:** Add, edit, pin, and delete `https://<host>.ts.net:7443` hosts, or scan TailRemote's QR code directly.
- **Optional Tailnet host sync:** Connect a **read-only** Tailscale OAuth client (`devices:core:read`) or API access token (stored encrypted locally with Android Keystore AES-256-GCM) to list your tailnet machines and live-probe `https://<host>.ts.net:7443/api/status` over your active Tailscale VPN.
- **Tailscale-only security:** Enforces `https://*.ts.net` on top-level navigation and WebRTC permissions, disables cleartext HTTP (`usesCleartextTraffic="false"`), and rejects invalid TLS certificates.
- **Remote workstation viewer UX:**
  - Fullscreen immersive mode + keep-screen-on + orientation selector (Auto / Landscape / Portrait)
  - Auto-collapsing **Side-Edge Floating Pill** (draggable up/down, snaps left/right, clear of TailRemote's top bar; expands to show host name, tailnet FQDN, resolved Tailscale IP, Reload, and Disconnect)
  - Accidental back-swipe confirmation guard
  - Hardware-accelerated WebRTC playback and Android file picker support for TailRemote file transfer
- **Backup & Restore (Google Drive / Files):** Export and restore your saved hosts, viewer settings, and **AES-256-GCM + PBKDF2-encrypted** Tailscale OAuth/API credentials directly via Android's system file picker (Google Drive or local storage) — no Google Sign-In required inside the app.

## Download & Install
1. Download the latest `TailRemoteViewer-v*.apk` from [**Releases**](https://github.com/charlotte-lau-hk/tailremote-viewer-android/releases).
2. Open the APK on your Android phone (Android 8.0+ / API 26+) and allow **Install unknown apps** when prompted.
3. Make sure the **Tailscale** Android app is connected to your tailnet.

> **Tip (Auto-updates):** You can track and auto-update this app from GitHub Releases using [Obtainium](https://github.com/ImranR98/Obtainium).

> **Tip (Using another VPN on Android):** Android allows one active VPN per profile. To keep another VPN running in your Personal profile while using Tailscale + TailRemote Viewer, run both inside an Android **Work Profile** (e.g., via Shelter or Insular).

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

### Automated GitHub Releases
Push a version tag (e.g., `git tag v1.0.4 && git push origin v1.0.4`) to trigger `.github/workflows/release.yml`, which signs the APK using repository secrets (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) and publishes the APK + `SHA256SUMS.txt`.

## License
[MIT](LICENSE)
