# Installation Guide — Anamol Jarvis AI

## Requirements
- Android 8.0 (API 26) or newer (targetSdk 35 / Android 15)
- Recommended ABI: `arm64-v8a` (also available: `armeabi-v7a`, `x86_64`, `universal`)

## Steps
1. Download the APK matching your device ABI from your configured GitHub Releases page (or the `website/download.html` Download Center).
2. Optionally verify integrity against `SHA256SUMS.txt`:
   ```bash
   sha256sum Jarvis-v0.6.1-arm64-v8a.apk
   ```
3. Open the downloaded APK on Android and allow "Install unknown apps" when prompted.
4. Complete onboarding and enable only the permissions you want (Microphone, Accessibility for cursor automation, optional Draw Over Other Apps for the passive pass-through HUD overlay, Notifications). Choose `SHAKE` mode in **TOOLS** if you prefer zero idle microphone usage.

## Upgrading
Install newer releases signed with the same release keystore to preserve your settings and local data. Never install a debug-signed APK over a release-signed APK.
