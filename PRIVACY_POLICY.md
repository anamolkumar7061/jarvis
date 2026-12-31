# Privacy Policy — Anamol Jarvis AI

This policy accurately reflects the actual behavior of `com.anamol.jarvis` and its static companion website (`website/`).

## Local-First Storage & Privacy Controls
- DataStore preferences, offline QA cache, notes, app-scoped workspace/trash files, cursor profiles, saved memories, task history, recordings, and API keys stay in app-private storage on the device.
- Android cloud backup is disabled (`android:allowBackup="false"`, `android:fullBackupContent="false"`).
- Optional privacy toggles in **TOOLS**: `FLAG_SECURE` (hides recents preview and blocks screenshots), automatic clipboard clearing after paste, `SHAKE` wake mode (zero microphone activity while idle), and confirmed **Clear My Data** wipe.

## Sensitive Field Redaction
- Cursor recordings and diagnostic logs automatically redact passwords, OTP fields, and sensitive UI inputs.
- Diagnostic logs are exported only when the user explicitly selects Export.

## Voice & Cloud AI Providers
- Cloud AI and voice APIs are contacted **only** when the user configures a provider/endpoint and invokes them or enables cloud memory sharing.
- WhatsApp draft commands always require explicit user confirmation before launching WhatsApp.
- When **Offline Mode** is enabled, all saved cloud and loopback server profiles are strictly blocked with zero silent fallback; only the embedded on-device `llama-server` runtime is permitted.
- See `MODEL_POLICY.md` for details on on-demand GGUF model downloads, checksum/header verification, and third-party model licenses.

## GitHub Releases Update Checking
- When enabled and configured in `AppLinks.kt`, Jarvis schedules checks via **WorkManager** (`UpdateCheckWorker`) and `JobScheduler` (`UpdateSchedulerService`) against the GitHub Releases API over HTTPS and downloads APKs strictly from official GitHub release hosts.
- Updates are restricted to compatible device ABIs (or universal APKs) and verified for package ID, `minSdkVersion`, signing certificate compatibility, non-downgrade `versionCode`, and SHA-256 (when published).
- No personal identifiers are transmitted during update checks.

## Permissions
- **Microphone (`RECORD_AUDIO`)**: Voice commands and optional wake word listening (off while idle in `SHAKE` mode).
- **Draw Over Other Apps (`SYSTEM_ALERT_WINDOW`)**: Optional passive touch pass-through HUD overlay showing wake state, live transcript, and response bubble.
- **Accessibility Service**: Reading visible UI nodes and performing approved taps, scrolls, and cursor automation.
- **Install Unknown Apps (`REQUEST_INSTALL_PACKAGES`)**: Handing verified downloaded update APKs to Android's official Package Installer after the user taps Install.
- **Notifications (`POST_NOTIFICATIONS`)**: Foreground voice/overlay status, routines, and deduplicated update alerts.
- **Contacts & Phone (optional)**: Call Assistant and voice dialing when enabled.

## No Ads or Tracking
Jarvis does not bundle advertising SDKs, analytics trackers, or sell personal data.
