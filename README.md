# TR Viewer — Unofficial TailRemote Viewer

> **Disclaimer:** **TR Viewer** is an **unofficial, independent, open-source Android client** for [TailRemote](https://github.com/LewisOrton/tailremote) over [Tailscale](https://tailscale.com/). It is not affiliated with or endorsed by TailRemote or Tailscale.

A lightweight (~2.2 MB) Android viewer that opens your TailRemote hosts inside an **isolated Android System WebView** (Chromium engine) with **zero Chrome profile**, **zero trackers**, and **strict Tailscale HTTPS (`*.ts.net`) enforcement**.

## Screenshots
| Saved Hosts (Dark) | Tailnet Discovery (Light) | Tailnet OAuth Sync (Light) |
| :---: | :---: | :---: |
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="210" alt="Saved Hosts Dark Theme" /> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="210" alt="Tailnet Discovery Light Theme" /> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="210" alt="Tailnet OAuth Sync Light Theme" /> |

| Viewer Settings (Light) | Remote Session & Side Pill | Remote Clipboard Editor |
| :---: | :---: | :---: |
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="210" alt="Viewer Settings Light Theme" /> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="210" alt="Remote Session Side-Edge Floating Pill" /> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="210" alt="Two-Way Remote Clipboard Editor" /> |

## Features
- **Isolated Chromium engine (no Chrome profile):** Runs on Android System WebView completely isolated from Google Chrome (no Google account, bookmarks, tabs, history, or address bar). TailRemote's own UI preferences (`localStorage` / cookies) persist only inside this app's private sandbox, with a one-tap **Clear Isolated WebView Data** button in settings.
- **Two-tab home screen (`Saved` & `Tailnet`):**
  - **Saved** (default): daily launcher with pinning, **1-tap Home Screen shortcuts**, per-host screen orientation overrides, live `:7443/api/status` latency badges, and QR code scanning.
  - **Tailnet**: optional read-only Tailscale API discovery (OAuth `devices:core:read` or API token, encrypted locally via Android Keystore AES-256-GCM) with a clean Filter menu (**Desktops only**, **Online only**, **TailRemote ready only**, **Hide already saved**).
- **Tailscale-only security + optional Biometric / PIN Lock:** Enforces `https://*.ts.net` on top-level navigation, WebRTC permissions, downloads, and JS bridges; disables cleartext HTTP (`usesCleartextTraffic="false"`); rejects invalid TLS certificates; and offers optional **Biometric / PIN app lock** with live profile capability status.
- **Remote workstation viewer UX:**
  - Fullscreen immersive mode + keep-screen-on + **Gboard auto-resize** (`imePadding` so the keyboard never covers your desktop)
  - Auto-collapsing **Side-Edge Floating Pill** (draggable up/down, snaps left/right) expanding to show **Host Name**, **Tailnet FQDN**, **live Tailscale IP + latency**, **Quick Host Switcher**, **1-tap Rotate**, **Editable Two-Way Clipboard Manager**, **Reload**, and **Disconnect**
  - **Two-way Clipboard Manager + native WebView clipboard bridge:** Pull text from your Mac/PC (`GET /api/clipboard`) or phone, edit freely with Gboard, and send straight back (`POST /api/clipboard`)
  - **Remote → Phone file downloads** (including WebRTC `blob:` transfers saved straight to Android Downloads) and Android file picker for uploads
  - **Wi-Fi ↔ 5G network-switch banner** with 1-tap reconnect, Bluetooth keyboard `Esc` forwarding, accidental back-swipe confirmation guard, and **Light / Dark / System theme** support
- **Encrypted Backup & Restore (Google Drive / Files):** Export and restore saved hosts, per-host preferences, viewer settings, and **PBKDF2 + AES-256-GCM encrypted** Tailscale OAuth/API credentials via Android's system file picker (Google Drive or local storage) — no Google Sign-In required inside the app.

## Why Tailscale HTTPS Only (No LAN / HTTP Direct Mode)?
TailRemote's Direct Mode (LAN / private IP) serves its web UI, access token login, and WebRTC signaling over **unencrypted plain HTTP** (see [TailRemote's `SECURITY.md`](https://github.com/LewisOrton/tailremote/blob/main/SECURITY.md)). **TR Viewer** intentionally supports **Tailscale HTTPS (`https://*.ts.net`) only** and does not allow LAN / plain-IP HTTP connections:
- **Zero cleartext traffic:** Keeps `android:usesCleartextTraffic="false"` and rejects untrusted TLS certificates, preventing access-token sniffing or WebRTC signaling MITM attacks on shared or untrusted Wi-Fi networks.
- **Strict origin isolation:** Top-level navigation, WebRTC permissions, file downloads, and clipboard bridges stay strictly pinned to verified `https://*.ts.net` tailnet hosts.
- **Clean FOSS security posture:** No cleartext HTTP exceptions needed in Android's Network Security Config, keeping the app straightforward to audit for GitHub / IzzyOnDroid / F-Droid users.

If you need LAN-only Direct Mode on a trusted home network, use a regular browser or TailRemote's upcoming official apps.

## Download & Install

### Option 1: Auto-Updates via Obtainium (Recommended)
[Obtainium](https://github.com/ImranR98/Obtainium) tracks GitHub Releases directly and notifies you whenever a new signed APK is published:
1. Install **Obtainium** on your Android phone (or inside your Work Profile).
2. Tap **Add App** and paste this repository URL:
   ```
   https://github.com/charlotte-lau-hk/tailremote-viewer-android
   ```
3. Tap **Add** — Obtainium automatically detects the signed `TRViewer-v*.apk` asset from Releases and handles future updates in one tap.

### Option 2: Manual APK Download
1. Download the latest `TRViewer-v*.apk` from [**Releases**](https://github.com/charlotte-lau-hk/tailremote-viewer-android/releases) (verify with `SHA256SUMS.txt` if desired).
2. Open the APK on your Android phone (Android 8.0+ / API 26+) and allow **Install unknown apps** when prompted.
3. Make sure the **Tailscale** Android app is connected to your tailnet.

> **Upgrading from v1.1.0 – v1.2.1 (`TailRemote Viewer`):** The package ID (`io.github.charlottelauhk.tailremoteviewer`) and release signing key are unchanged — installing `TRViewer-v1.2.2+.apk` upgrades smoothly in place while keeping all saved hosts and settings intact.

> **Tip (Using another VPN on Android):** Android allows one active VPN per profile. Keep another VPN running in your Personal profile while running **Tailscale + TR Viewer** inside an Android **Work Profile** (e.g. via Shelter or Insular). Note that Android Work Profiles manage fingerprints separately in Android Settings.

## Optional: Automatic Tailnet Host List
Android sandboxing prevents apps from reading the Tailscale Android app's local peer list directly. To populate your tailnet devices automatically:
1. Open the **Tailscale Admin Console** → **Settings** → **Trust credentials** → **OAuth clients**.
2. Create an OAuth client with **only** read access to Devices (`devices:core:read`). OAuth clients never expire.
3. In **TR Viewer**, switch to the **Tailnet** tab, tap **Connect Tailscale API** (or **API**), choose **OAuth Client (Recommended)**, and enter your **Client ID** and **Client Secret**.

## Build from Source
All dependencies are 100% open source and fetched from `google()` and `mavenCentral()`. Release APKs exclude Google's `DependencyInfoBlock` for clean F-Droid / IzzyOnDroid verification.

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
