# Update Guide — Anamol Jarvis AI

## Configuring the Update Repository
Before publishing releases, update these two centralized config files so they match your GitHub repository:
1. `app/src/main/java/com/anamol/jarvis/config/AppLinks.kt` (`GITHUB_OWNER`, `GITHUB_REPO`, optional `WEBSITE_BASE_URL` and `CONTACT_EMAIL`)
2. `website/assets/config.js` (`githubOwner`, `githubRepo`, optional `websiteUrl` and `contactEmail`)

## Checking & Installing Updates In-App
1. Open **Settings → About → Check for Updates**.
2. Tap **Check for Updates** to query GitHub Releases. Drafts are ignored; pre-releases are separated unless opted in.
3. Jarvis selects strictly your matching device ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) or a verified `universal` APK. If no compatible ABI exists, it refuses to download an incompatible build.
4. Review the version, channel (`Stable` vs `Beta / Pre-release`), ABI match, APK size, release notes, and SHA-256 verification status.
5. Tap **Download Update**. Pause, resume (when HTTP Range is supported), cancel, and retry controls are provided.
6. Before launching Android's Package Installer, Jarvis verifies package ID, `minSdkVersion`, non-downgrade `versionCode`, and **signing certificate SHA-256** against the installed app.
7. Tap **Install Update**. If prompted, allow "Install unknown apps" for Jarvis and return to complete installation via Android's official Package Installer. Completed actions appear in **Update History**.

## Automatic Background Checks
Periodic background checks use **WorkManager** (`UpdateCheckWorker`) synchronized with Android `JobScheduler` (`UpdateSchedulerService`), respecting battery-not-low and optional Wi-Fi-only constraints. You can adjust or disable automatic checks inside **App Updates**.

## Release Signing
GitHub Actions (`build-latest.yml`) requires `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, and repository variable `RELEASE_SIGNER_SHA256`. It gates release publishing on passing unit tests, Android Lint, APK ABI validation, and `apksigner` checks, and uploads `SHA256SUMS.txt` alongside the APKs.
