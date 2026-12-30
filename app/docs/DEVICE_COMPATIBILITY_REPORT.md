# Supported Device Compatibility Report (`v0.4.0`)

| Dimension | Support Status | Notes |
|---|---|---|
| **Android 8.0–9.0 (API 26–28)** | Supported | Embedded Agent Runtime & Online Model Hub work fully. |
| **Android 10–15+ (API 29–35)** | Supported | Embedded Agent Runtime works fully. OS W^X/SELinux restricts direct execution of downloaded Linux binaries from app-private storage; use Termux bridge for `opencode serve`. |
| **ARM64 (`arm64-v8a`)** | Primary | Full support for Embedded Runtime, sherpa-onnx voice models, and official `opencode-linux-arm64.tar.gz` release archive check/install. |
| **x86_64 (`x86_64`)** | Supported | Embedded Runtime & official `opencode-linux-x64.tar.gz` archive supported. |
| **ARM32 (`armeabi-v7a`)** | Partial | Embedded Agent Runtime & Online Model Hub work fully. Upstream OpenCode does not publish a 32-bit ARM Linux archive. |
| **4 GB RAM Devices** | Optimized | Lightweight Embedded Runtime avoids launching Ubuntu containers. `DeviceCompatibility` flags `lowMemory` and recommends Embedded mode. File reads capped at 256 KB (agent workspace) / 2 MB (File Intelligence). |
| **6–8 GB RAM Devices** | Full | Comfortable headroom for Embedded Runtime, Voice Studio, Orb Studio, and optional Termux OpenCode bridge. |
| **Non-Root Devices** | Full Default | Zero root required for core assistant, Embedded Agent Server, Online Model Hub, Tool Registry, or SAF File Intelligence. |
| **Rooted Devices (Magisk / KernelSU)** | Optional | Read-only binary detection only. Root check is triggered exclusively when the user taps **Request Root Check**. |
| **Free / No-Login Experience** | Supported | No mandatory Jarvis account or login screen. Cloud providers (OpenRouter, DeepSeek, Gemini, OpenAI, Anthropic, Groq) require the user's own account/API key according to each provider's terms. |

## Items Requiring Physical Android Verification

- Real-world download interruption over cellular/Wi-Fi switching.
- Running `opencode serve` inside Termux on a physical ARM64 handset.
- Magisk/KernelSU interactive prompt behavior on rooted hardware.
- Live HTTPS provider API calls and latency with real user API keys.
- Background battery retention across manufacturer-specific battery savers (MIUI, OneUI, ColorOS).
