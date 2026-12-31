# Model Policy & Privacy — Anamol Jarvis AI

This policy documents exactly how Jarvis downloads, verifies, stores, and executes local (offline) AI models in the Android application.

## 1. On-Demand Downloads Only
- Jarvis **never** automatically downloads the entire 20-model catalog.
- Models are downloaded only when you explicitly tap **Download** in **Offline Model Hub** (or when no cloud model is configured and your network setting permits downloading the default model).
- License-gated models (e.g., Meta Llama 3.2, Google Gemma 3) and models requiring conversion open the official Hugging Face repository so you can review and accept upstream terms directly.

## 2. Official Sources & Transport Security
- Direct GGUF downloads use **HTTPS** URLs from public Hugging Face repositories.
- Non-HTTPS remote URLs are rejected by `GgufDownloader`.
- Resume uses standard HTTP `Range` requests when supported by the server.

## 3. Integrity & Format Validation
Before any downloaded file can be selected for local inference, Jarvis checks:
- Exact file size against the server `Content-Length` / `X-Linked-Size`.
- Valid **GGUF** magic header (`GGUF`).
- **SHA-256** checksum whenever published by the server (`X-Linked-ETag`) or catalog manifest.
- Corrupt or mismatched files are rejected and removed rather than silently loaded.

## 4. Strict Offline Mode Privacy
When **Offline Mode** (`AiMode.OFFLINE`) is selected:
- All cloud AI providers are **blocked** in both `AiRouter.plan()` and `AiRouter.ready()`.
- There is **no silent fallback** to cloud APIs if local inference fails.
- Only the embedded on-device `llama-server` runtime is permitted; all saved external and loopback server profiles are excluded in Offline Mode.

## 5. Storage & User Control
- Downloaded models are stored inside app-private storage (`filesDir/local_models/`).
- You can **Pause** (keeping `.part` for resume), **Resume**, **Cancel** (deleting `.part`), **Verify**, **Load / Unload from RAM**, **Re-download**, or **Delete** any model at any time.
- App backup is disabled (`android:allowBackup="false"`).

## 6. Third-Party Model Licenses
Jarvis is licensed under GPL-3.0-only, while each downloaded model remains governed by its own upstream license (Apache 2.0, MIT, Qwen Research License, Llama 3.2 Community License, Gemma Terms of Use, etc.). Check the **Model Details** sheet before downloading or redistributing any model.
