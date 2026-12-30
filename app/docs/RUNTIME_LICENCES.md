# Runtime Dependency & Licence Report (`v0.4.0`)

Anamol Jarvis AI (`com.anamol.jarvis`) bundles only open-source libraries and never embeds proprietary AntiGem code, credentials, branding, or private assets.

| Component | Source / Purpose | Licence |
|---|---|---|
| **Anamol Jarvis AI** | Application source code | GPL-3.0-only (earlier commits MIT; see `NOTICE`) |
| **OpenCode (optional runtime)** | `https://github.com/anomalyco/opencode` (downloaded on user request from official GitHub releases; not bundled in APK) | MIT (verify current upstream `LICENSE` on release page) |
| **AndroidX Core / AppCompat** | Core Android UI & lifecycle APIs | Apache-2.0 |
| **Material Components** | Material 3 widgets & theming | Apache-2.0 |
| **OkHttp 4.12.0** | HTTPS client for providers, GitHub releases, and resumable downloads | Apache-2.0 |
| **Apache Commons Compress 1.27.1** | Safe `.tar.gz` archive extraction for optional runtime archives | Apache-2.0 |
| **Anthropic Java SDK 2.34.0** | Native Claude API adapter | MIT |
| **sherpa-onnx 1.13.8** | On-device wake word, ASR, and Kokoro TTS | Apache-2.0 |
| **JUnit / Robolectric / MockWebServer** | Local JVM & HTTP unit testing (test scope only) | EPL-1.0 / MIT / Apache-2.0 |

## Credential & Provider Disclosure

- No shared or private API keys are embedded in the APK.
- OpenRouter, DeepSeek, Google Gemini, OpenAI, Anthropic, and Groq require the user's own API key/account where applicable.
- Local servers (Ollama, LM Studio, custom HTTPS `/v1`) require no cloud account.
