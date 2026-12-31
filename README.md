<div align="center">

<img src="docs/images/icon.png" alt="Anamol Jarvis AI official emblem" width="180" />

# Anamol Jarvis AI

**THINK • PLAN • EXECUTE**

*A modular, privacy-first Android AI assistant with a central cognitive brain, multi-agent orchestration, customizable AI profiles & animated Orbs, offline neural speech, Accessibility phone control, and an OpenCode-compatible localhost agent runtime.*

[![Version](https://img.shields.io/badge/Version-0.6.1-E4E4E7?style=flat-square&labelColor=050505)](CHANGELOG.md)
[![Package](https://img.shields.io/badge/Package-com.anamol.jarvis-A1A1AA?style=flat-square&labelColor=050505)](app/build.gradle.kts)
[![Android](https://img.shields.io/badge/Android-SDK%2026%E2%80%9335-A1A1AA?style=flat-square&labelColor=050505)](app/build.gradle.kts)
[![License](https://img.shields.io/badge/License-GPLv3-E4E4E7?style=flat-square&labelColor=050505)](LICENSE)

</div>

---

## Table of Contents

- [A. Introduction](#a-introduction)
- [B. Visual Identity & Screenshots](#b-visual-identity--screenshots)
- [C. Core Features](#c-core-features)
- [D. System Architecture](#d-system-architecture)
- [E. Agent Runtime Architecture & Localhost Server](#e-agent-runtime-architecture--localhost-server)
- [F. AI Model Setup Guide](#f-ai-model-setup-guide)
- [G. Voice Studio & Speech Configuration](#g-voice-studio--speech-configuration)
- [H. AI Creator, Orb Studio & Cursor Studio](#h-ai-creator-orb-studio--cursor-studio)
- [H2. AI Call Assistant & Smart Phone Call Management](#h2-ai-call-assistant--smart-phone-call-management)
- [H3. Universal Connector & Plugin Hub](#h3-universal-connector--plugin-hub)
- [H4. v0.5.0 — Performance Engine, Command Brain, Multi-Cursor & Custom Voice APIs](#h4-v050--performance-engine-command-brain-multi-cursor--custom-voice-apis)
- [H5. v0.6.0 — Hindi-First, Offline-First Master Upgrade](#h5-v060--hindi-first-offline-first-master-upgrade)
- [H6. v0.6.1 — Complete AI Cursor Engine Rebuild](#h6-v061--complete-ai-cursor-engine-rebuild)
- [H7. Cursor Engine Part A — Intelligence, Target Detection &amp; Memory](#h7-cursor-engine-part-a--intelligence-target-detection--memory)
- [H8. Cursor Engine Part B — Movement, Animation, Sound &amp; Visual Experience](#h8-cursor-engine-part-b--movement-animation-sound--visual-experience)
- [H9. Cursor Engine Part C — Multi-Cursor, Recording, Replay, Recovery &amp; Final Integration](#h9-cursor-engine-part-c--multi-cursor-recording-replay-recovery--final-integration)
- [I. Installation & First-Run Guide](#i-installation--first-run-guide)
- [J. Developer & Build Setup](#j-developer--build-setup)
- [K. Permissions & Security](#k-permissions--security)
- [L. Privacy](#l-privacy)
- [M. Device Compatibility](#m-device-compatibility)
- [N. Troubleshooting](#n-troubleshooting)
- [O. Known Limitations & Verification Status](#o-known-limitations--verification-status)
- [P. Roadmap](#p-roadmap)
- [Q. Contributing](#q-contributing)
- [R. License, Changelog & Credits](#r-license-changelog--credits)

---

## A. Introduction

**Anamol Jarvis AI** (`com.anamol.jarvis`, short launcher label **Jarvis**) is an on-device and cloud-hybrid personal Android AI agent designed to **Think, Plan, and Execute** tasks directly on your phone.

Instead of wrapping a single cloud chat box, Jarvis brings together:

- **Jarvis Brain (`brain/JarvisBrain.kt`)**: Central intent understanding, memory recall, model routing, and execution coordination.
- **Multi-Agent Orchestration (`agent/MultiAgentOrchestrator.kt`)**: Routes complex goals through specialized internal agent roles (Planner, Researcher, Coding, Browser, Android Control, Verification, and more) while keeping simple commands instant.
- **On-Device & Hybrid Speech (`voice/`)**: Offline `"Hey Jarvis"` wake-word detection, offline streaming ASR, Hindi/Hinglish recognition via Google SpeechRecognizer, and neural **Kokoro** or cloud TTS.
- **OS-Level Phone Automation (`accessibility/`)**: Accessibility-powered screen reading and automation gated by hard confirmation checks (`SensitiveActions`) before calls, sends, payments, or deletions.
- **OpenCode-Compatible Localhost Runtime (`runtime/`)**: Compatibility detector, verified downloader (`SHA-256`), and token-protected `127.0.0.1` HTTP + MCP JSON-RPC agent server.
- **Hardware-Backed Credential Storage (`security/`)**: API keys encrypted at rest with Android Keystore (`AES-256-GCM`) and scrubbed from diagnostic logs.

> **Important upgrade note (from `v0.1.0`):** Changing the Android application ID from `com.jarvis.assistant` (`v0.1.0`) to `com.anamol.jarvis` (`v0.2.0+`) causes Android to install Anamol Jarvis AI alongside older `v0.1.0` builds as a separate app. Export memories from `v0.1.0` if you want to carry them over.

---

## B. Visual Identity & Screenshots

### Brand System

Anamol Jarvis AI follows a high-contrast **Super-Black & Metallic Silver** design language paired with bundled geometric and monospace typography (`Space Grotesk`, `Inter`, `JetBrains Mono`):

| Token | Dark Default (`values-night`) | Light Alternative (`values`) | Role |
|---|---|---|---|
| `bg` / `splash_bg` | `#050505` | `#F7F7F8` | Primary canvas & super-black splash backdrop |
| `surface` | `#111111` | `#FFFFFF` | Graphite cards and elevated sheets |
| `surface_high` | `#1B1B1B` | `#ECECEF` | Charcoal interactive controls |
| `stroke` | `#26262A` | `#DFDFE4` | Subtle metallic borders |
| `accent` | `#E4E4E7` | `#18181B` | High-contrast metallic silver primary accent |
| `accent_silver` | `#A1A1AA` | `#71717A` | Secondary indicators & metadata badges |

The official Anamol Jarvis AI crest sits across the adaptive Android launcher icon, `SplashActivity`, Home dashboard header, Settings header, About screen, AI profile identity, and monochrome notification silhouette.

### Existing UI Screenshots

> *Note: The UI screenshots below in [`docs/images/`](docs/images) capture core screens from earlier `v0.1`/`v0.2` builds (`icon.png` reflects the updated `v0.4.0` crest). Newer `v0.3`/`v0.4` studios (Voice Studio, AI Creator, Orb Studio, Cursor Studio, Agents Hub, Runtime Manager, Online Model Hub, Splash) run in-app and can be inspected via Robolectric screenshot capture or a device build.*

<table>
  <tr>
    <td align="center"><img src="docs/images/home.png" width="220" alt="Home screen"/><br/><sub><b>Home Dashboard &amp; Arc Orb</b></sub></td>
    <td align="center"><img src="docs/images/models.png" width="220" alt="Models screen"/><br/><sub><b>AI Model Chains &amp; Failover</b></sub></td>
    <td align="center"><img src="docs/images/settings.png" width="220" alt="Settings screen"/><br/><sub><b>Settings Hub</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/onboarding.png" width="220" alt="Onboarding screen"/><br/><sub><b>Setup Walkthrough</b></sub></td>
    <td align="center"><img src="docs/images/model-edit.png" width="220" alt="Model editor screen"/><br/><sub><b>Provider Configuration</b></sub></td>
    <td align="center"><img src="docs/images/downloads.png" width="220" alt="Model downloads screen"/><br/><sub><b>On-Device Voice &amp; ASR</b></sub></td>
  </tr>
</table>

<div align="center">
  <img src="docs/images/island-listening.png" width="220" alt="Task Island Listening" />
  <img src="docs/images/island-expanded.png" width="220" alt="Task Island Expanded" />
  <img src="docs/images/island-speaking.png" width="220" alt="Task Island Speaking" />
  <br/>
  <sub><b>Task Island States:</b> Listening · Expanded Task Card · Speaking</sub>
</div>

---

## C. Core Features

### Implemented Features

| Category | Capability | Key Modules |
|---|---|---|
| **Central Intelligence** | Intent classification, structured planning, memory-aware prompt assembly, and fast-path routing | `JarvisBrain`, `TaskPlanner`, `FastCommandRouter` |
| **Multi-Agent System** | Coordinated routing across 12 internal agent roles (Planner, Research, Browser, Coding, Android Control, Verification, Memory, File, Voice, Device, Security, Performance) | `MultiAgentOrchestrator`, `AgentRegistry`, `AgentsHubActivity` |
| **AI Providers & Failover** | Built-in presets for Claude (Anthropic), OpenAI, Google Gemini (`auto` model resolution), DeepSeek, OpenRouter, Groq, LM Studio, Ollama, and Custom endpoints with ordered fallback & circuit breaker | `Settings.kt`, `OnlineModelCatalog`, `AiRouter`, `OnlineModelHubActivity` |
| **Agent Runtime & Server** | Device capability detector, verified `anomalyco/opencode` archive downloader (`SHA-256`), `127.0.0.1`-only HTTP + `/mcp` JSON-RPC server with Keystore Bearer auth, and 10 workspace-confined agent tools | `DeviceCompatibility`, `AgentRuntimeManager`, `LocalAgentServer`, `AgentToolRegistry`, `RuntimeManagerActivity` |
| **On-Device & Cloud Speech** | Offline `"Hey Jarvis"` & custom wake-phrase spotting (`sherpa-onnx`), offline Kroko streaming ASR, Hindi/Hinglish recognition via Google SpeechRecognizer, Kokoro offline TTS, Gemini/OpenAI/ElevenLabs/Fish Audio cloud voices, and interactive Voice Studio | `VoiceInput`, `Kokoro`, `Speaker`, `ReplyStreamer`, `VoiceStudioActivity` |
| **Custom AI & Visual Orbs** | Create unlimited named AI profiles (Jarvis, Ultron, Friday presets or custom identities) with custom greetings, language, instructions, avatars, 15 Orb designs, 7 geometric shapes, and Floating Orb controls | `AiProfileStore`, `AiProfilesActivity`, `OrbStudioActivity`, `ArcReactorView`, `FloatingBubble` |
| **Cursor & Screen Intelligence** | Animated Accessibility-backed overlay cursor with audio feedback + structured accessibility screen analysis | `CursorOverlayController`, `CursorStudioActivity`, `ScreenIntelligence`, `ScreenIntelActivity` |
| **Productivity & Device** | Persistent SQLite + FTS4 memory with JSON export/import, Skills Store, File Intelligence, Browser Assistant (HTTPS-only + private-IP blocking), App Manager, Daily Routines, Task Replay History, Performance Center, and Notification Center | `MemoryStore`, `SkillStore`, `FileIntelligence`, `BrowserAssistantActivity`, `AppManagerActivity`, `RoutinesActivity`, `PerformanceCenterActivity`, `NotificationCenterActivity` |
| **Universal Connector Hub** | 140+ categorized integrations across A–L (`Live Ready`, `Needs Setup`, honest `Planned` notes), Multi-Account Keystore vault, OAuth 2.0 PKCE (`com.anamol.jarvis://oauth2redirect`), OpenAPI 3.x/Custom REST/GraphQL Builder, MCP Manager with per-tool approvals, and JobScheduler Workflows | `ConnectorCatalog`, `ConnectorExecutor`, `ConnectorRouter`, `OAuthPkceManager`, `OpenApiImporter`, `McpManager`, `WorkflowEngine`, `WorkflowSchedulerService` |
| **Security & Hardening** | Android Keystore (`AES-256-GCM`) secret encryption, secret redaction in logs/notifications, loop-back localhost binding, confirmation gates (`Send`/`Call`/`Pay`/`Delete`), and password-window redaction | `CredentialCipher`, `SensitiveActions`, `DiagnosticLog`, `SecurityActivity` |

### Device-Dependent & Experimental Capabilities

- **Background Screen-Off Wake Word**: Relies on OEM foreground-microphone policies; Realme/Xiaomi/Samsung process managers may suspend background mic capture unless battery optimization is set to **Unrestricted**.
- **External upstream `OpenCode` Linux ELF execution**: On Android 10+ non-root devices, OS W^X / SELinux policies restrict executing binaries unpacked directly from app-private files directories. `DeviceCompatibility` detects this automatically and defaults to **Embedded Non-Root Agent Mode** or **Termux Bridge Mode**.
- **Embedded `llama-server` GGUF Runtime**: Optional local LLM engine (`EmbeddedRuntime`) requires ~1 GB RAM and either Termux scripts or CI-bundled native binary builds; phone control via small local 1.5B models is significantly slower than cloud models.
- **Root Execution Mode**: Disabled by default (`Root` probes never invoke `su` unless the user explicitly opts in on a rooted device).

---

## D. System Architecture

```mermaid
flowchart TB
    subgraph UI["UI, Splash & Overlays"]
        SPL["SplashActivity (#050505)"] --> HOME["MainActivity / HomeFragment / Studios"]
        OVL["ArcReactorView / FloatingBubble / Task Island / CursorOverlay"]
    end

    subgraph BRAIN["Jarvis Brain Core"]
        JB["JarvisBrain & Intent Classifier"]
        TP["TaskPlanner"]
        MAO["MultiAgentOrchestrator (12 Agent Roles)"]
        JB --> TP --> MAO
    end

    subgraph EXEC["Execution, Automation & Skills"]
        FAST["FastCommandRouter & FastActionExecutor"]
        PHONE["PhoneAgent + SensitiveActions Confirmation Gate"]
        TOOLS["AgentToolRegistry & SkillStore"]
        A11Y["JarvisAccessibilityService + ScreenIntelligence"]
        PHONE --> A11Y
    end

    subgraph AI["Models & Agent Runtime"]
        ROUTER["AiRouter + CircuitBreaker (Auto / Online / Offline)"]
        CLOUD["Claude / OpenAI / Gemini / DeepSeek / OpenRouter / Groq"]
        SRV["LocalAgentServer (127.0.0.1 HTTP + /mcp + Bearer Auth)"]
        RT["AgentRuntimeManager & EmbeddedRuntime (llama-server / Termux)"]
        ROUTER --> CLOUD
        ROUTER --> RT
        SRV --> TOOLS
    end

    subgraph VOICE["Voice & Audio Pipeline"]
        MIC["AudioRecord (MicGain) + KWS ('Hey Jarvis')"]
        ASR["Offline Kroko ASR / Google hi-IN SpeechRecognizer"]
        TTS["Kokoro Neural TTS / Cloud Voices / System TTS"]
        MIC --> ASR --> JB
        MAO --> TTS
    end

    subgraph SEC["Security & Persistence"]
        KC["CredentialCipher (Android Keystore AES-256-GCM)"]
        MEM["MemoryStore (SQLite + FTS4 + Portable JSON)"]
    end

    HOME --> JB
    JB --> FAST
    JB --> MAO
    MAO --> PHONE
    MAO --> ROUTER
    MAO --> SRV
    ROUTER --> KC
    JB --> MEM
```

### Codebase Package Layout (`app/src/main/java/com/anamol/jarvis/`)

| Package | Responsibility |
|---|---|
| `ui/` | `SplashActivity`, `MainActivity`, `HomeFragment`, `ModelsFragment`, `ActivityFragment`, `SettingsFragment`, `SettingsCategoryActivity`, `OnboardingActivity`, `VoiceStudioActivity`, `CustomVoiceApiActivity`, `AiProfilesActivity`, `OrbStudioActivity`, `CursorStudioActivity`, `MultiCursorMonitorActivity`, `TaskOrchestratorActivity`, `CommandBrainActivity`, `CommandHistoryActivity`, `RuntimeManagerActivity`, `OnlineModelHubActivity`, `AgentsHubActivity`, `SkillsStoreActivity`, `ConnectorDetailActivity`, `CustomConnectorActivity`, `McpManagerActivity`, `WorkflowsActivity`, `OAuthCallbackActivity`, `FileIntelligenceActivity`, `ScreenIntelActivity`, `BrowserAssistantActivity`, `DeviceIntelligenceActivity`, `AppManagerActivity`, `DeveloperWorkspaceActivity`, `PerformanceCenterActivity`, `NotificationCenterActivity`, `SecurityActivity`, `OfflineActivity`, `FloatingBubble`, `ArcReactorView` |
| `brain/` | `JarvisBrain`, `CommandBrain` (SQLite learned commands + history + hybrid router), `CommandPackManager` (SHA-256 offline packs + rollback) |
| `perf/` | `PerformanceEngine` — real startup/recognition/execution/AI/voice/model latency ring buffers, CPU delta, RAM/heap, cache hit rate, `initOnce` guard, error log |
| `connectors/`, `mcp/`, `workflows/` | `ConnectorCatalog` (140+ manifests A–L), `ConnectorAccountStore` (Keystore vault), `ConnectorExecutor`, `OAuthPkceManager`, `OpenApiImporter`, `ConnectorRouter`, `ConnectorSecurity`, `McpManager`, `WorkflowEngine`, `WorkflowSchedulerService` |
| `agent/` | `PhoneAgent`, `MultiAgentOrchestrator`, `AgentRegistry`, `TaskPlanner`, `Llm`, `AnthropicSession`, `OpenAiCompatibleSession`, `GeminiModels`, `SensitiveActions` |
| `ai/` | `AiRouter`, `AiMode`, `OnlineModelCatalog`, `Endpoints`, `CircuitBreaker`, `LocalServerManager` |
| `runtime/` | `DeviceCompatibility`, `AgentRuntimeManager`, `LocalAgentServer`, `AgentExecutionEngine`, `AgentToolRegistry`, `ModelBenchmarkEngine`, `EmbeddedRuntime`, `GgufDownloader`, `RuntimeModels` |
| `voice/` | `VoiceInput`, `MicGain`, `WakePhrase`, `Kokoro`, `PiperTts`, `Speaker`, `ReplyStreamer`, `VoiceCatalog`, `VoiceStudioPrefs`, `SpeechPacer`, `CloudVoice`, `VoiceProviderManager` |
| `accessibility/` | `JarvisAccessibilityService`, `ScreenReader`, `ScreenIntelligence`, `GuideOverlay`, `SettingsGuide` |
| `cursor/` | `CursorController`, `CursorOverlayView` (purpose-driven non-circling), `CursorModels` (`CursorQuality`, task palette), `CursorSoundEngine`, `CursorStore` |
| `profiles/` & `orb/` | `AiProfile`, `AiProfileStore`, `OrbConfig`, `OrbPreset` |
| `persona/` | `PersonalityConfig`, `Persona`, `DailyGreeting`, `GreetingStore` |
| `memory/` | `MemoryStore` (SQLite + FTS4), `MemoryPrompt`, `MemoryActivity` |
| `router/`, `apps/`, `contacts/`, `routines/`, `tasks/`, `files/`, `skills/`, `notifications/`, `share/`, `security/`, `util/` | Instant command routing (`FastCommandRouter`), `TaskOrchestrator` (parallel non-UI + UI mutex + approval gate), `YouTubeAction`, `ContactResolver`, scheduled routines, `TaskBoard`/`TaskHistory`, `FileIntelligence`, `SkillStore`, `NotificationLog`, `ShareTextActivity`, `CredentialCipher`/`DiagnosticLog`, `LatencyTrace` |

---

## E. Agent Runtime Architecture & Localhost Server

Open **Settings → Agent Runtime & Server (`RuntimeManagerActivity`)** to inspect and control the OpenCode-compatible agent engine:

1. **Device Compatibility Check (`DeviceCompatibility`)**: Reads Android API level, primary/supported ABIs, total & available RAM, free storage, Termux installation status, and read-only `su` binary presence without triggering root prompts.
2. **Execution Modes (`ExecutionMode`)**:
   - **Non-Root Embedded (Recommended Default)**: Runs `LocalAgentServer` cleanly inside Jarvis on `127.0.0.1` without requiring Termux or root.
   - **OpenCode Bridge**: Integrates with Termux-hosted or bridged OpenCode environments.
   - **Termux Local LLM**: Coordinates `llama-server` GGUF scripts (`termux/`).
   - **Root Mode (Opt-In)**: Explicitly gated behind a user toggle; never runs automatically.
3. **Resumable Verified Downloader (`AgentRuntimeManager`)**: Downloads official upstream `anomalyco/opencode` release metadata/archives with HTTP `Range` resume support, `SHA-256` digest verification, path-traversal-safe `.tar.gz` extraction, active version tracking, rollback, repair, and clean uninstallation.
4. **Token-Protected Localhost Server (`LocalAgentServer`)**:
   - Binds strictly to **`127.0.0.1`** (loopback only — unreachable from external Wi-Fi/LAN).
   - Generates and encrypts a random Bearer token in Android Keystore, validated with constant-time comparison (`MessageDigest.isEqual`).
   - Exposes `/health` (`GET`), session & prompt endpoints (`/agent/*`), tool inspection/invocation (`/tools`, `/tools/call`), and MCP JSON-RPC (`/mcp` supporting `initialize`, `tools/list`, and `tools/call`).
   - Registers 10 workspace-confined tools (`read_file`, `write_file`, `list_files`, `search_text`, `device_info`, `installed_apps`, `fetch_https`, `screen_snapshot`, `memory_search`, `memory_save`).

---

## F. AI Model Setup Guide

Configure models in the **Models** bottom tab or **Settings → Online Model Hub**:

| Provider | Wire Format | Default Endpoint | Key Required | Notes |
|---|---|---|---|---|
| **Claude (Anthropic)** | Anthropic SDK | `https://api.anthropic.com` | Yes | Supports configurable reasoning effort (`low` – `max`) |
| **OpenAI** | OpenAI-compatible | `https://api.openai.com/v1` | Yes | Supports tool-calling models & OpenAI TTS voices |
| **Google Gemini** | OpenAI-compatible | `https://generativelanguage.googleapis.com/v1beta/openai` | Yes | Setting model to `auto` picks the newest supported Flash/Pro model for your key |
| **DeepSeek** | OpenAI-compatible | `https://api.deepseek.com/v1` | Yes | Built-in `deepseek-chat` preset |
| **OpenRouter** | OpenAI-compatible | `https://openrouter.ai/api/v1` | Yes | Access multi-vendor models under one key |
| **Groq** | OpenAI-compatible | `https://api.groq.com/openai/v1` | Yes | Fast hosted Llama inference |
| **LM Studio (Local PC)** | OpenAI-compatible | User LAN URL (`/v1`) | Optional | Enable "Serve on Local Network" in LM Studio |
| **Ollama (Local PC)** | OpenAI-compatible | User LAN URL (`/v1`) | Optional | Launch with `OLLAMA_HOST=0.0.0.0` |
| **Custom Endpoint** | OpenAI-compatible | User URL (`/v1`) | Optional | Supports Termux `llama-server` or custom gateways |

### AI Modes (`Settings → Assistant`)

- **Auto**: Routes phone control and complex/Hindi tasks to configured cloud models when online, and short simple English queries to a local model when available.
- **Online**: Uses your primary cloud model first and falls back down your ordered model list on failure or quota exhaustion.
- **Offline**: Restricts execution strictly to on-device models; no prompts leave the phone.

---

## G. Voice Studio & Speech Configuration

Open **Settings → Voice Studio** to customize how Jarvis listens and speaks:

- **Default Assistant Identity**: Jarvis ships with a **Hindi (India)** male primary configuration and understands English, Hindi, and Hinglish.
- **Speech Synthesis Engines**:
  - **Kokoro (On-Device Neural TTS)**: Downloads into app-private storage (~100 MB) and paces chunks (`SpeechPacer` / `ReplyStreamer`) to start speaking from the first clause without waiting for the full paragraph.
  - **System TTS**: Uses the device's built-in Android TTS voices (`SystemVoice`) as an instant zero-download engine or automatic fallback.
  - **Cloud & Custom Voice APIs (`CustomVoiceApiActivity`)**: Manage multiple Keystore-encrypted profiles for **OpenAI / Compatible**, **ElevenLabs**, **Google Cloud TTS** (`text:synthesize` with `LINEAR16` decoding), **Fish Audio**, or any HTTPS/localhost OpenAI-compatible server with masked key display, live connection testing, preview playback, enable/disable, and default selection.
- **Speech Rate & Preview**: Continuous speed slider (`0.70×` to `1.50×`), active-engine offline/cloud indicator, and one-tap **Preview voice** button.
- **Offline Hindi Priority**: Local playback prefers installed offline Sherpa-ONNX Piper Hindi models before falling back to Device TTS and never silently calls cloud providers in offline mode.
- **Wake Word & Conversation**:
  - Offline `"Hey Jarvis"` wake-word detection (`17 MB` model) plus optional custom English wake phrases (**Settings → Listening**).
  - **Interrupt by Talking**: Allows saying `"stop"` or speaking over Jarvis while echo cancellation filters Jarvis's own voice.
  - **Follow-up Window**: Keeps listening briefly after a reply so follow-up commands don't require repeating the wake word.

---

## H. AI Creator, Orb Studio & Cursor Studio

1. **Create Your AI (`AiProfilesActivity`)**:
   - Start from **Jarvis**, **Ultron**, or **Friday**, or create unlimited custom AI profiles with any user-defined name.
   - Bind each profile's personality style, response language (`Auto`, `English`, `Hindi`, `Hinglish`), voice preset, model override, custom greeting, persistent system instructions, custom crest/avatar image (`Photo Picker`), and Orb theme.
2. **Orb Studio (`OrbStudioActivity`)**:
   - Choose from **15 animated Orb designs** and **7 geometric shapes** (`Core`, `Radial`, `Polygon`, `Particle`, `Wave`, `Multi-Layer`, etc.), border styles, glow intensity, transparency, and audio sensitivity.
   - Controls both the main dashboard **Arc Reactor (`ArcReactorView`)** and the system-wide **Floating Orb (`FloatingBubble`)** (which adjusts resting opacity, size `44–88 dp`, edge snapping, and automatically hides over Jarvis or lock screens).
3. **Cursor Studio (`CursorStudioActivity`)**:
   - Toggle an Accessibility-rendered animated visual cursor overlay (`CursorOverlayView`) with synthesized audio feedback (`CursorSoundEngine`) while Jarvis automates UI flows.

---

## H2. AI Call Assistant & Smart Phone Call Management

Open **Home → AI Call Assistant** or **Settings → Device Control & Automation → AI Call Assistant** (or say `"call settings dikhao"`).

### Call Handling Modes & Rules

- **Mode A — Manual (Default)**: Never auto-answers. Detects calls, optionally announces the caller, and answers/rejects/ends only on your direct command.
- **Mode B — Smart Screening**: Screens callers when enabled, asks for caller name, purpose, and urgency in Hindi, Hinglish, or English, notifies you with a summary, and awaits your approval before connecting.
- **Mode C — Automatic (Explicit Opt-In)**: Applies your saved category rules (`Ring normally`, `Announce caller`, `Screen & ask user`, `Auto-answer & greet`, `Collect message`, `Silence / Reject`). Auto-Answer defaults to **OFF** and can never turn on without explicit user confirmation.
- **Mode D — Custom Rules**: Supports per-contact/number overrides, **Priority / Emergency Caller** bypass during Quiet Hours / Do Not Disturb, and custom screening timeouts (`15–120s`).

### Voice Commands (English / Hindi / Hinglish)

- **Settings** *(sensitive changes require `"yes"` confirmation)*: `"automatic call mode on kar do"`, `"manual mode on karo"`, `"unknown callers ko screen karo"`, `"mere saved contacts ki calls automatically handle karo"`, `"call screening band kar do"`, `"call settings dikhao"`, `"call assistant temporarily disable karo"`, `"mujhe har unknown caller ki notification bhejo"`.
- **Live & Outgoing Calls**: `"answer call"`, `"reject call"`, `"end call"`, `"call Papa"`, `"call back last caller"`, `"call history mein se Rahul ko call karo"`.

### Android Capability Support Matrix

| Capability | Status | Platform / Permission Requirement |
|---|---|---|
| Incoming / Outgoing Call State Detection | **Implemented** | `READ_PHONE_STATE` (or `ROLE_CALL_SCREENING` / `ROLE_DIALER`) |
| Answer / Reject / End Calls Without Default Dialer | **Implemented** | `ANSWER_PHONE_CALLS` (Answer API 26+, End/Reject API 28+) |
| Pre-Ring Call Screening (No `READ_CALL_LOG` Needed) | **Implemented** *(Android 10+)* | Optional `RoleManager.ROLE_CALL_SCREENING` via `JarvisCallScreeningService` |
| Full In-Call UI & Speaker Route Control | **Partially Supported** | Optional `RoleManager.ROLE_DIALER` via `JarvisInCallService` (normal Phone app handles calls otherwise) |
| Outgoing Contacts, Ambiguity Confirmation & Last Caller Callback | **Implemented** | `CALL_PHONE` + `READ_CONTACTS` (falls back to `ACTION_DIAL` if denied) |
| Direct Cellular Carrier Uplink TTS Injection & Raw PSTN Audio Capture | **Not Supported / OS-Restricted** | Android Audio HAL blocks 3P apps from injecting TTS directly into cellular carrier voice uplink; speakerphone screening & structured caller summaries are used instead |

### Call Privacy & Security Safeguards

- Raw cellular call audio is **never saved on disk**.
- `CallPrivacyGuard` blocks callers from extracting OTPs, PINs, passwords, keys, location, or private notes and rejects caller attempts to alter Jarvis settings.
- One-tap **Delete Call Summaries & Messages** wipes all saved call activity metadata locally.

---

## H3. Universal Connector & Plugin Hub

Open **Home → Connectors** or **Settings → Intelligence → Jarvis Connector Hub** (`SkillsStoreActivity`).

### Honest Integration Tiers (140+ Catalog Across Categories A–L)

| Tier | Behavior | Examples |
|---|---|---|
| **Live Ready** | Verified REST / GraphQL / Bot / Public API execution via user API key, PAT, webhook, or zero-auth endpoint | OpenAI, Anthropic, OpenRouter, Gemini, DeepSeek, Groq, GitHub, GitLab, Telegram, Discord, Slack, Notion, Todoist, Trello, Linear, Airtable, Home Assistant, n8n, Wikipedia, arXiv, Hacker News, Stripe, Razorpay |
| **Needs Setup** | Standard OAuth 2.0 PKCE (`com.anamol.jarvis://oauth2redirect`) with your own public OAuth Client ID (zero embedded third-party client secrets in the APK) or Bearer token | Gmail, Google Drive, Docs, Sheets, Calendar, Contacts, Tasks, Outlook, OneDrive, Microsoft Teams, Dropbox, Spotify, Canva, QuickBooks |
| **Planned / Platform-Restricted** | Clearly labeled where upstream services do not provide public consumer APIs or prohibit third-party bots | Signal, iCloud Drive, Google Keep (consumer), MEGA (zero-knowledge SDK), Google Scholar, YouTube Music |

### Key Capabilities

- **Multi-Account Vault & Scopes**: Connect multiple accounts per service (`Work`, `Personal`), switch active defaults, toggle Read / Write / Execute / File / Messaging scopes per account, inspect rate-limit telemetry, and test endpoints live.
- **Custom Connector Builder & OpenAPI 3.x Importer (`CustomConnectorActivity`)**: Build custom REST / GraphQL / Webhook connectors visually or import OpenAPI / Swagger JSON specifications (via SAF document picker or paste) and secret-free Connector SDK JSON manifests.
- **MCP Server Manager (`McpManagerActivity`)**: Connect Streamable HTTP or SSE JSON-RPC 2.0 MCP servers. Newly discovered tools default to **blocked** until explicitly approved per tool.
- **Workflow Automation Studio (`WorkflowsActivity`)**: Chain `Trigger → Condition → Connector Action / AI Summarize / MCP Tool / Notification` with `{{prev_output}}` piping, background confirmation rules, manual / voice-phrase triggers, and `JobScheduler` (`WorkflowSchedulerService`) reboot-persisted schedules.
- **Security Hardening (`ConnectorSecurity`)**: Blocks cloud metadata (`169.254.169.254`), non-HTTPS public endpoints, embedded URL credentials, and private/LAN IPs unless **Local Network** mode is explicitly enabled; scrubs tokens from logs and wraps connector outputs in `<external_connector_data trust="untrusted">` before AI summarization.

---

## H4. v0.5.0 — Performance Engine, Command Brain, Multi-Cursor & Custom Voice APIs

### Key Upgrades

1. **Extreme Performance Engine & Center (`perf/PerformanceEngine.kt`, `PerformanceCenterActivity`)**:
   - Measures real durations (no synthetic or "zero-latency" claims): startup time, command recognition/routing, execution latency, AI response latency, voice synthesis latency, model loading time, `Process.getElapsedCpuTime()` delta, JVM heap, device RAM, cache hit rate, loaded components (`initOnce`), execution mode (`HYBRID_AUTO`, `LOCAL_FAST`, `LOCAL_AI`, `CLOUD_AI`), and an error ring buffer.
2. **Local Command Brain & Offline Command Packs (`brain/CommandBrain.kt`, `brain/CommandPackManager.kt`, `CommandBrainActivity`, `CommandHistoryActivity`)**:
   - Separate SQLite-backed learning engine tracking execution count, average duration, success rate, language, and timestamp for every command; preloads top frequent commands once off the main thread into a bounded RAM cache.
   - Downloadable, SHA-256-verified Offline Command Packs with HTTP `Range` resume, built-in English/Hindi/Hinglish alias seed pack, backup/rollback, delete, and real storage usage reporting.
   - Searchable and path-filterable `CommandHistoryActivity`.
3. **Purpose-Driven Multi-Cursor Engine & Task Orchestrator (`cursor/`, `tasks/TaskOrchestrator.kt`, `MultiCursorMonitorActivity`, `TaskOrchestratorActivity`)**:
   - Eliminated continuous circling/orbiting and idle redraw loops. Default palette uses Silver (`#E4E4E7`), Blue (`#3B82F6`), Purple (`#8B5CF6`), Cyan (`#06B6D4`), and Green (`#10B981`) — no red/pink/orange default cursor colors (`"Crimson Edge"` replaced with `"Teal Focus"`).
   - `TaskOrchestrator` runs genuinely independent non-UI tasks in parallel, enforces a `ReentrantLock` mutex on UI/screen-control tasks so they never conflict, deduplicates running work, gates sensitive actions behind explicit approval, and supports cancel & retry.
   - **Cursor Quality Modes**: `PERFORMANCE`, `BALANCED`, `CINEMATIC` (max 1–5 task-assigned cursors).
4. **Coding Workspace, Model Benchmarks & Centralized Provider Hub (`DeveloperWorkspaceActivity`, `ModelBenchmarkEngine`, `OnlineModelHubActivity`)**:
   - **Coding Workspace**: SAF project folder/file picker (`DocumentsContract`), inline editor, unified diff preview (`computeUnifiedDiff`) requiring explicit **Approve & Save** before writing, agent chat tracked in `TaskOrchestrator`, tool history, GitHub API lookup, and copy-only safe command templates.
   - **Model Benchmark & Recommendations**: Runs real HTTP/LLM probes measuring TTFT, total latency, approx tok/s, tool-calling schema acceptance, and a Kotlin coding check; computes honest category recommendations (`fastestAvailable`, `fastCommand`, `generalChat`, `coding`, `complexAgent`, `longContext`).
   - **Provider Overview**: Secret-free JSON export to clipboard and Keystore key counts across AI + Voice providers.
5. **Voice Studio & Custom Voice APIs (`VoiceStudioActivity`, `VoiceProviderManager`, `CustomVoiceApiActivity`)**:
   - Encrypted multi-profile CRUD for OpenAI-compatible, ElevenLabs, Google Cloud TTS (`LINEAR16`, optional HTTPS proxy endpoint), Fish Audio, and Custom endpoints with masked keys (`••••last4`), live `Test` probe, preview playback, enable/disable, and default switching.

### v0.5.0 Capability & Platform Support Matrix

| Capability | Status | Notes |
|---|---|---|
| Real Pipeline Latency Telemetry & `initOnce` | **Implemented** | Measured via `SystemClock.elapsedRealtime()` & `Process.getElapsedCpuTime()` |
| SQLite Command Learning, Preload & 3-Path Router | **Implemented** | Wired live into `JarvisService` |
| SHA-256 Offline Command Packs w/ Resume & Rollback | **Implemented** | Includes built-in EN/HI/Hinglish core pack |
| Non-Circling Task-Bound Multi-Cursor Overlays | **Implemented** | Visual indicators only; Android does not let overlays spoof simultaneous real OS multi-touch |
| Parallel Non-UI Tasks + UI Mutex Orchestrator | **Implemented** | Includes approval gate, dedup, cancel, retry |
| SAF Coding Workspace w/ Diff Approval | **Implemented** | Requires explicit approval before writing files |
| Live Model Benchmark Engine | **Implemented** | Runs real HTTP/LLM probes; no fabricated scores |
| Multi-Profile Keystore Custom Voice APIs | **Implemented** | Google Cloud TTS production use should restrict keys or route via an HTTPS proxy |
| Executing Arbitrary Untrusted Shell Commands | **Not Supported / By Design** | Safe copy-only terminal templates provided instead |
| Simultaneous Hardware Multi-Touch Injection | **Not Supported / OS-Restricted** | Android Accessibility serializes UI gestures; `TaskOrchestrator` enforces UI mutual exclusion |

### Changelog Highlight (`v0.5.0`, `versionCode = 5`)

- Bumped version from `0.4.0` (`versionCode = 4`) to `0.5.0` (`versionCode = 5`) and User-Agent to `AnamolJarvisAI/0.5.0`.
- Added `PerformanceEngine`, `CommandBrain`, `CommandPackManager`, `TaskOrchestrator`, `ModelBenchmarkEngine`, `VoiceProviderManager`, and 5 new screens (`CommandBrainActivity`, `CommandHistoryActivity`, `MultiCursorMonitorActivity`, `TaskOrchestratorActivity`, `CustomVoiceApiActivity`).
- Replaced circling cursor animation with purpose-driven task-assigned cursors and non-red default palette.
- Added comprehensive EN/HI string parity (`strings_v5.xml`) and Robolectric tests (`JarvisV05Test.kt`).

---

## H5. v0.6.0 — Hindi-First, Offline-First Master Upgrade

### Key Upgrades

1. **Hindi-First AI Personality System (`persona/LanguageManager.kt`, `PersonalityActivity`)**:
   - First-launch default is natural Indian Hindi (**Devanagari script**), with **5 persistent modes**: `Default Hindi`, `English`, `Hinglish`, `Auto Detect`, and `Custom`.
   - Automatically preserves technical terms (`API`, `GitHub`, `Android`, `RAM`, `CPU`, `GPU`, `Python`, `Git`, etc.) without awkward translation, keeps conversation language sticky, and switches naturally when the user asks in English or Hinglish.
2. **Wake Phrase & Editable Voice Typing (`voice/WakePhrase.kt`, `voice/VoiceTypingHelper.kt`)**:
   - Default wake phrase updated to **`"Hello Jarvis"`** with presets (`"Hello Jarvis"`, `"Hey Jarvis"`, `"Jarvis"`, `"Hello Jarvis suno"`), all verified against `wake-pieces.txt`.
   - Added 48dp accessible Voice Typing mic buttons across `HomeFragment` (long-press mic), `BrowserAssistantActivity`, `MemoryActivity`, `DeveloperWorkspaceActivity`, `LocalModelHubActivity`, `SearchHubActivity`, and `AgentTaskConsoleActivity` using Android's official `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` (text stays editable before submitting; no hidden background mic activation).
3. **20-Model Offline AI Model Hub (`runtime/LocalModelCatalog.kt`, `LocalModelHubActivity`)**:
   - Evaluates all **20 candidate models** with honest license, format, quantization, size, RAM, context length, Hindi & tool-calling ratings, device tier recommendations, and **Snapdragon 4 Gen 2 / low-RAM warnings**.
   - Direct un-gated GGUF entries support resumable download/pause/verify/delete/select via `GgufDownloader`. Gated or conversion-required entries link transparently to their official Hugging Face repository.
4. **Hybrid Online & Offline Search Hub (`search/SearchEngine.kt`, `SearchHubActivity`)**:
   - Clear **ONLINE / OFFLINE** indicator. Offline search queries real `MemoryStore`, `CommandBrain` history, and `TaskOrchestrator` runs. Online search uses strict HTTPS Wikipedia (Hindi/English by script) + DuckDuckGo Instant Answer API with clickable sources.
5. **SkyDev-Style Agent Execution Console (`AgentTaskConsoleActivity`)**:
   - Numbered live step cards using only **allowlisted tools** (`device_info`, `memory_search`, `open_settings`, `create_project_folder`). Creating a project folder + `README.md` uses Android SAF `OpenDocumentTree` with explicit approval before writing.

### Complete 20-Model Offline Evaluation Table

| # | Model | Tier | Size | Est. RAM | Context | Hindi | Tool Calling | License | Status |
|---|---|---|---:|---:|---:|---|---|---|---|
| 1 | Qwen3 0.6B | Low Resource | 639 MB | ~950 MB | 32k | Basic | Basic | Apache 2.0 | Direct GGUF |
| 2 | Qwen3 1.7B (Q8_0) | Balanced | 1830 MB | ~2500 MB | 32k | Good | Good | Apache 2.0 | Direct GGUF |
| 3 | Qwen3 4B | Advanced | 2500 MB | ~3800 MB | 32k | Strong | Strong | Apache 2.0 | Direct GGUF (flagship recommended) |
| 4 | Qwen2.5 0.5B Instruct | Low Resource | 398 MB | ~720 MB | 32k | Basic | Basic | Apache 2.0 | Direct GGUF |
| 5 | Qwen2.5 1.5B Instruct | Balanced | 986 MB | ~1600 MB | 32k | Good | Good | Apache 2.0 | Direct GGUF |
| 6 | Qwen2.5 3B Instruct | Balanced | 1930 MB | ~2900 MB | 32k | Good | Good | Qwen Research | Direct GGUF |
| 7 | Llama 3.2 1B Instruct | Low Resource | 770 MB | ~1350 MB | 128k | Basic | Good | Llama 3.2 | License Gated |
| 8 | Llama 3.2 3B Instruct | Balanced | 2020 MB | ~3000 MB | 128k | Good | Good | Llama 3.2 | License Gated |
| 9 | Gemma 3 1B IT | Low Resource | 806 MB | ~1400 MB | 32k | Good | Basic | Gemma Terms | License Gated |
| 10 | Gemma 3 4B IT | Advanced | 2560 MB | ~4100 MB | 128k | Strong | Good | Gemma Terms | License Gated (heavy 4B) |
| 11 | SmolLM2 360M Instruct | Low Resource | 271 MB | ~550 MB | 8k | Limited | Limited | Apache 2.0 | Direct GGUF |
| 12 | SmolLM2 1.7B Instruct | Balanced | 1056 MB | ~1750 MB | 8k | Limited | Basic | Apache 2.0 | Direct GGUF |
| 13 | TinyLlama 1.1B Chat | Low Resource | 669 MB | ~1100 MB | 2k | Limited | Limited | Apache 2.0 | Direct GGUF |
| 14 | Phi-3.5 Mini Instruct | Advanced | 2390 MB | ~3600 MB | 128k | Basic | Good | MIT | Needs Conversion |
| 15 | StableLM 2 1.6B Chat | Balanced | 1040 MB | ~1700 MB | 4k | Limited | Limited | Stability Non-Comm | Experimental |
| 16 | Granite 3.1 1B A400M | Low Resource | 820 MB | ~1350 MB | 128k | Basic | Good | Apache 2.0 | Needs Conversion |
| 17 | Granite 3.1 2B Instruct | Balanced | 1520 MB | ~2350 MB | 128k | Basic | Strong | Apache 2.0 | Needs Conversion |
| 18 | OpenELM 1.1B Instruct | Low Resource | 720 MB | ~1400 MB | 2k | Limited | Limited | Apple Sample Code | Needs Conversion |
| 19 | MobileLLM 1.5B | Balanced | 950 MB | ~1650 MB | 2k | Limited | Limited | CC-BY-NC 4.0 | Experimental |
| 20 | DeepSeek-R1-Distill-Qwen 1.5B | Balanced | 1120 MB | ~1850 MB | 32k | Good | Basic | MIT | Direct GGUF |

### Honest Android Limitations & Release APK Note

- **Wake word after force-stop / OEM battery killers**: Android stops foreground microphone services after force-stop or aggressive OEM battery optimization; keep Jarvis exempted from battery optimization.
- **Live web search offline**: Clearly disabled when offline; offline search only searches real on-device memory, command history, and task records.
- **On-device 4B models**: Not guaranteed smooth on Snapdragon 4 Gen 2 / ≤8 GB RAM devices — prefer `Low Resource` or `Balanced` tiers (`Qwen2.5 1.5B`, `Qwen3 1.7B`, `Qwen3 0.6B`).
- **Signed Release APKs**: Signing keystore secrets are not stored in this cloud container; pushing `v0.6.1` to GitHub triggers `.github/workflows/build-latest.yml` to build, sign, and publish release APKs.

---

## H6. v0.6.1 — Complete AI Cursor Engine Rebuild

Rebuilt the Cursor Engine under `app/src/main/java/com/anamol/jarvis/cursor/` into 12 focused components fixing lingering cursors, unreliable jumps, missing word-by-word navigation, unsynced/missing sounds, multi-cursor collisions, endless animations, and orphaned overlays on interrupt/disconnect.

- **12-Component Modular Architecture**: `CursorManager`, `CursorOverlayController`, `CursorMovementEngine`, `CursorPositionTracker`, `CursorInteractionEngine`, `CursorAnimationEngine`, `CursorSoundEngine`, `MultiCursorManager`, `CursorTaskLifecycleManager`, `CursorStateManager`, `CursorPerformanceController`, and `CursorErrorRecoveryEngine`.
- **Deterministic 13-State Lifecycle**: `IDLE → INITIALIZING → ACTIVE → MOVING → INTERACTING → VERIFYING → COMPLETED → HIDING → IDLE` (plus `PAUSED`, `CANCELLED`, `FAILED`, `RECOVERING`, `WAITING_FOR_PERMISSION`), defaulting to a `400ms` completion hold → `200ms` smooth fade-out → immediate overlay removal.
- **Movement & Word-by-Word Navigation**: 7 movement modes (`Instant`, `Fast Ease`, `Smooth`, `Precision`, `Adaptive`, `Linear`, `Word Step`), dedicated Speed Controller (`Very Slow`–`Instant`/`Custom`), boundary clamping, dedup, and cancellation tokens. Word navigation uses real API 26+ `AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY` when exposed by the target app and falls back honestly (`isExact = false`) to proportional multi-line estimation otherwise.
- **Sound Engine (20 Events × 3 Styles)**: All 20 sound events (`SPAWN`, `MOVE`, `HOVER`, `CLICK`, `DOUBLE_CLICK`, `LONG_PRESS`, `RIGHT_CLICK`, `TYPING`, `WORD_NAV`, `TEXT_SELECTION`, `SCROLL`, `DRAG_START`, `DRAG_MOVE`, `DRAG_RELEASE`, `TASK_START`, `TASK_COMPLETE`, `ERROR`, `HIDE`, `CANCELLED`, `PERMISSION_REQUIRED`) synthesized in `Minimal`, `Digital`, and `Mechanical` palettes with `AudioFocusRequest`, mute toggle, throttling, `stopAll()` cancellation, and SAF custom sound import.
- **New Screens & Controls**: Added **Cursor Sound Preview** (`CursorSoundPreviewActivity`) and **Cursor Diagnostics** (`CursorDiagnosticsActivity`, including self-check, emergency overlay clear, and privacy-safe logs), plus Word Demo, effect toggles, and speed/timing sliders in **Multi-Cursor Studio**.
- **Honest Android OS Constraints**: Non-touchable Accessibility overlays (`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE | FLAG_LAYOUT_IN_SCREEN`) cannot spoof simultaneous multi-touch gestures; secondary cursors represent concurrent non-UI tasks.

---

## H7. Cursor Engine Part A — Intelligence, Target Detection & Memory

Added the modular Part A Intelligence Layer under `app/src/main/java/com/anamol/jarvis/cursor/intelligence/` implementing `CursorAgentInterface` alongside clean Part B (`CursorMovementCommandContract`) and Part C (`PartCEngineContext`) contracts.

- **12-Component Intelligence Architecture**: `CursorIntelligenceManager`, `SmartTargetDetectionEngine`, `TargetPredictionEngine`, `ContextAwarenessEngine`, `PositionTrackingEngine`, `TargetValidationEngine`, `CursorMemoryManager`, `InteractionHistoryManager`, `CursorDecisionEngine`, `CursorTaskContextManager`, `TargetReidentificationEngine`, and `CursorConfidenceManager`, plus `WordNavigationEngine`.
- **Smart Target Detection & Context Awareness**: Classifies 14 UI element categories (`Button`, `Text Field`, `Search Box`, `Text Label`, `Link`, `Menu`, `List`, `Card`, `Scrollable Area`, `Checkbox`, `Toggle Switch`, `Icon`, `Tab`, `Popup / Dialog`), excludes password/`isAccessibilityDataSensitive`/Jarvis windows, detects app/screen/window/layout/scroll/dialog/IME/orientation/inset changes via `DisplayManager` & `JarvisAccessibilityService`, and invalidates stale coordinates immediately.
- **Multi-Step Prediction, Validation & Re-Identification**: Splits sequential goals (`"Open Settings and then open Display settings"`), enforces 6-point pre-action checks + sensitive-action confirmation (`SensitiveActions`), runs 4-point post-action verification (dispatch alone does not equal success), and re-identifies moved/scrolled controls by `resourceId`, label, type, and spatial proximity.
- **Word-by-Word Text Intelligence**: Supports character, word, sentence, and paragraph navigation, cursor placement, range selection, select-all, copy, and editable-guarded paste; explicitly marks proportional fallback bounds as `isExact = false` when third-party apps do not provide API 26+ Accessibility character locations.
- **Privacy-Filtered Cursor Memory (`CursorMemoryActivity`)**: Remembers reliable control layouts while blocking/scrubbing passwords, OTPs, emails, phone numbers, and typed body text; users can search, edit, delete, clear all, toggle off, or export/import JSON via Android SAF, and inspect live Part A telemetry inside **Cursor Diagnostics**.

---

## H8. Cursor Engine Part B — Movement, Animation, Sound & Visual Experience

Completed the Movement, Animation, Sound & Visual Experience upgrade directly on top of Part A's contracts (`CursorMovementCommandContract`, `WordNavigationEngine`, `PartCEngineContext`).

- **Zero-Lingering 13-State Lifecycle**: `CursorTaskLifecycleManager`, `CursorManager`, and `JarvisAccessibilityService` synchronize `INITIALIZING → ACTIVE → MOVING → INTERACTING → VERIFYING → COMPLETED → HIDING → IDLE` (plus `PAUSED`, `CANCELLED`, `FAILED`, `RECOVERING`, `WAITING_FOR_PERMISSION`). Every task completion or failure stops queued movement and transient audio immediately, holds for `400ms` (`completionHoldMs`), fades smoothly over `200ms` (`fadeOutMs`), detaches the overlay, and resets state to `IDLE`.
- **Smart Pathfinding (`CursorPathfinder`) & 8 Path Behaviors**: Plans deterministic, boundary-clamped cubic Bezier curves with asymmetric acceleration/deceleration across all 8 `CursorPathStyle` behaviors (`Instant`, `Smooth`, `Fast`, `Very Fast`, `Precision`, `Word-by-Word`, `Natural Human-like`, `Direct Target`), damping overshoot on narrow targets and active dialogs/popups.
- **7 Movement Profiles + Custom Save/Delete**: Built-in `Professional`, `Fast`, `Precision`, `Natural`, `Developer`, `Silent`, and `Custom` profiles (`CursorMovementProfile`) synced to `CursorStore`, plus user-created custom profile saving and deletion inside **Multi-Cursor Studio**.
- **Synchronized Interaction Animations**: Distinct visuals for single tap (pulse + ripple), double tap (dual staggered rings), long press (360° progress arc), drag (tether + release burst), scroll (directional chevron), typing (keystroke bar), text selection highlight box, and focus ring. Failed actions render `ERROR` and never play click-success animations or sounds.
- **5-Mode Word & Text Navigation**: Supports `Char`, `Word`, `Sentence`, `Paragraph`, and `Direct` modes with configurable per-mode speeds, cancels stale word playback immediately if screen layout changes, and respects API 26+ exact bounds vs. honest proportional fallback.
- **Cursor Appearance Studio & Sound Studio**: Adds 6 shapes (`Classic Pointer`, `Minimal Dot`, `Ring`, `Crosshair`, `Soft Circle`, `Custom Image`), 5 size presets (`Extra Small`–`Custom`), 4 sound categories (`Minimal`, `Digital`, `Mechanical`, `Custom`), per-event sound slot variants (`01`/`02`/`03`), priority gating, epoch-based stale-cue rejection, and Part C per-cursor identity fields (`ManagedCursor` style/scale/sound profile/visibility).

---

## H9. Cursor Engine Part C — Multi-Cursor, Recording, Replay, Recovery & Final Integration

Completed full integration of **PART A (Intelligence)**, **PART B (Movement, Animations & Sound)**, and **PART C (Multi-Cursor, Conflict Detection, Task Handoff, Recording, Replay, Smart Error Recovery, Testing Lab, History & Unified Settings)** into a single unified Cursor Engine inside `CursorManager` and `CursorOverlayController`.

- **Multi-Cursor Coordination, Conflict Detection & Handoff (`MultiCursorManager` + `TaskOrchestrator` + `CursorOverlayView`)**:
  - Each cursor carries an independent `cursorId`, `taskId`, `agentName`, `colorHex`, `shape`, `style`, `movementState`, `animationState`, `soundProfileName`, `movementProfileName`, `visibility`, `priority`, `dependsOnTaskId`, and `lifecycle`. Completing or cancelling one cursor removes/merges only that cursor while keeping sibling cursors running undisturbed.
  - **Conflict Detection (`checkAndAcquireInteractionLock`)**: Guards against same-target / overlapping-bounds locks, stale screen coordinates after UI mutations (`notifyScreenMutated`), incompatible concurrent UI mutations, disappeared targets, and pending dependencies, with priority preemption when authorized. Non-rooted Android cannot inject simultaneous physical multi-touch gestures; only one cursor acquires the physical UI lock at a time.
  - **Agent-to-Agent Task Handoff (`handoffTask`)**: Supports passing context across agents (e.g., `Browser Agent → Research Agent → File Agent → Jarvis`) with post-handoff target validation and ownership rollback if validation fails.
- **Privacy-Safe Cursor Recording (`CursorRecordingEngine`)**:
  - Strictly user-controlled (`Start`, `Pause`, `Resume`, `Stop`, `Save`, `Delete`, `Export JSON`, `Import JSON`). Automatically redacts passwords, OTPs, PINs, card numbers, private messages, and sensitive windows (`[REDACTED_SENSITIVE]`).
- **Safe Semantic Cursor Replay (`CursorReplayEngine`)**:
  - Never executes blind raw coordinate taps. `prepareReplayPlan` verifies permissions and active app, semantically re-identifies each step via `TargetReidentificationEngine`, validates via `TargetValidationEngine`, and recalculates live coordinates from fresh Accessibility bounds. Supports step-by-step execution, `Pause`, `Resume`, `Stop`, `Restart`, `ReplaySpeedMode` (`Slow`, `Normal`, `Fast`, `Instant`), confirmation gates, and safe halting on unexpected UI changes or missing targets.
- **Smart Error Recovery (`CursorErrorRecoveryEngine`)**:
  - Bounded 10-step recovery pipeline across all **14 scenarios** (`TARGET_NOT_FOUND`, `TARGET_MOVED`, `TARGET_DISAPPEARED`, `APP_CHANGED`, `APP_NOT_RESPONDING`, `SCREEN_ROTATED`, `KEYBOARD_OPENED`, `DIALOG_APPEARED`, `ACCESSIBILITY_DISCONNECTED`, `OVERLAY_PERMISSION_UNAVAILABLE`, `ACTION_FAILED`, `TASK_CANCELLED`, `NETWORK_INTERRUPTION`, `RESOURCE_SHORTAGE`), honoring `maxRecoveryRetries` and blocking auto-retry on sensitive actions without explicit user confirmation.
- **Unified Screens & Emergency Stop All**:
  - Added **Cursor Settings Dashboard (A–K)** (`CursorSettingsActivity`, with Import/Export Profile JSON, Reset, Save, and Emergency Stop All), **Cursor Testing Lab** (`CursorTestingLabActivity`, 14 live telemetry readouts + 9 interactive tests), **Cursor Recording & Replay** (`CursorRecordingReplayActivity`), and **Cursor Task History** (`CursorTaskHistoryActivity`, complete timelines + JSON export), and upgraded **Multi-Cursor Monitor** and **Cursor Diagnostics** (`Export Logs JSON`, `Clear Logs`, `Pause/Resume/Handoff`).

---

## I. Installation & First-Run Guide

### Installing from Source / Debug APK

1. Build the debug APK (`./gradlew assembleDebug`) or download your build artifact.
2. Install on your Android 8.0+ (`API 26+`) device:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
   *(If `splits.abi` is enabled for per-ABI APKs, choose your device ABI or `-universal-debug.apk`.)*

### First-Launch Setup (`SplashActivity` → `OnboardingActivity`)

1. **Splash Initialization**: On launch, Anamol Jarvis AI displays its super-black opening screen while verifying device compatibility and starting the localhost agent server (if auto-start is enabled).
2. **Microphone Permission**: Required for wake-word detection and voice commands.
3. **Accessibility Service ("Jarvis phone control")**: Required to read UI hierarchy, draw the Floating Orb / Task Island / Cursor, and tap/type/scroll on your behalf.
   - *Android 13+ note:* If Accessibility is greyed out as a **Restricted setting**, open Android **App Info → Jarvis → ⋮ menu (top right) → Allow restricted settings**, then return to Accessibility settings.
4. **Background Battery**: Set Jarvis battery usage to **Unrestricted / Don't optimise** (plus **Auto-launch** on Realme/OPPO/Xiaomi if available).
5. **On-Device Speech Assets (~175 MB total)**: Optional one-tap download for offline wake word (`17 MB`), offline English ASR (`57 MB`), and Kokoro neural TTS (`100 MB`).
6. **Add an AI Model**: Paste an API key for Claude, Gemini, OpenAI, DeepSeek, OpenRouter, or Groq — or point to LM Studio / Ollama / local GGUF.

---

## J. Developer & Build Setup

### Prerequisites

- **JDK 17** or newer
- **Android SDK** Platform 35 (`compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`) and Build-Tools 35
- Internet access on the very first build so Gradle (`fetchSherpaOnnx` task in `app/build.gradle.kts`) can download and SHA-256 verify `app/libs/sherpa-onnx-1.13.8.aar` (~50 MB; intentionally excluded from git)

### Commands

```bash
# 1. Build debug APK
./gradlew assembleDebug

# 2. Run local JVM & Robolectric unit tests (no emulator needed)
./gradlew :app:testDebugUnitTest

# 3. Run Android Lint checks
./gradlew lintDebug
```

> **Note on ABIs & packaging:** `app/build.gradle.kts` configures `arm64-v8a`, `armeabi-v7a`, `x86_64`, and universal packaging (`splits.abi.isEnable` can be toggled for per-ABI releases), excludes `x86/*.so` to shrink sideload size, and preserves `debug.keystore` signing for reproducible debug updates.

---

## K. Permissions & Security

### Manifest Permissions (`app/src/main/AndroidManifest.xml`)

| Permission | Why It Is Requested |
|---|---|
| `INTERNET` & `ACCESS_NETWORK_STATE` | Cloud LLM/TTS requests, on-device model downloads, and online/offline auto-routing |
| `RECORD_AUDIO`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `WAKE_LOCK` | Listening for `"Hey Jarvis"` and spoken voice commands |
| `POST_NOTIFICATIONS` | Persistent listening status notification with Talk / Stop / Hide Island controls |
| `RECEIVE_BOOT_COMPLETED` | Optional auto-start on boot and scheduled daily routines |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Prompting the user to keep voice/wake-word service alive in background |
| `SET_ALARM` | Instant alarm & timer commands routed to the system Clock app |
| `READ_CONTACTS`, `CALL_PHONE`, `READ_PHONE_STATE` | Optional `"Call <Contact>"` lookup, confirmation, and call-state verification |
| `com.termux.permission.RUN_COMMAND` | Optional Termux local model supervision (`termux/` scripts) |
| **Photo Picker** (`PickVisualMedia`) | Zero-permission avatar selection (no broad `READ_MEDIA_*` storage permission requested) |

### Security Controls

- **Keystore Encryption**: Provider and voice API keys + localhost server tokens are encrypted at rest with Android Keystore (`AES-256-GCM`) via `CredentialCipher`.
- **No Key Leakage**: Secrets are masked in UI summaries and scrubbed from `DiagnosticLog`, `NotificationLog`, and crash reports.
- **Confirmation Gates**: `SensitiveActions` blocks automated `Send`, `Call`, `Pay`, `Delete`, and security-setting actions until explicit confirmation is granted.
- **Password Field Shielding**: Screen windows containing password inputs are withheld from screen context capture.
- **Vulnerability Disclosure**: Please report security issues privately using [SECURITY.md](SECURITY.md).

---

## L. Privacy

- **Local-First Memory**: Notes, aliases, phrase corrections, AI profiles, Orb designs, and task history live locally on the device (`MemoryStore`). Whole multi-turn transcripts are not persisted indefinitely across restarts.
- **Explicit Cloud Memory Sharing**: By default, `shareMemoryWithCloud` limits cloud prompt context; personal notes are shared with cloud providers only when explicitly permitted.
- **Network Security**: `network_security_config.xml` enforces HTTPS for remote endpoints; `BrowserAssistant` restricts page extraction to HTTPS while blocking loopback and private LAN ranges to mitigate SSRF.
- **Zero Analytics / Ad SDKs**: No third-party tracking, telemetry, or advertising libraries are bundled.

---

## M. Device Compatibility

- **Android Versions**: Android 8.0 Oreo (`API 26`) through Android 15 (`API 35`).
- **CPU Architectures**: `arm64-v8a` (primary mobile), `armeabi-v7a` (32-bit ARM), `x86_64` (emulators/tablets).
- **Memory Scaling**:
  - **4 GB RAM devices**: `SpeechPacer` limits Kokoro text chunks to ≤ 90 chars and `DeviceCompatibility` recommends lightweight **Non-Root Embedded** agent mode to avoid Android low-memory phantom kills.
  - **6 GB–8 GB+ RAM devices**: Kokoro chunks scale up to 150 chars with fast sentence lookahead and smoother multi-agent execution.
- **System Fonts**: Bundled locally in `res/font/` (`Space Grotesk`, `Inter`, `JetBrains Mono`) so typography renders identically offline without network font downloads.

---

## N. Troubleshooting

| Issue | Likely Cause & Fix |
|---|---|
| **"Restricted setting" in Accessibility** | On Android 13+, open **Settings → Apps → Jarvis → ⋮ (top right) → Allow restricted settings**, then enable **Jarvis phone control** in Accessibility. |
| **Jarvis stops listening with screen off** | Set Battery to **Unrestricted** and lock Jarvis in your recents tray on Realme, OPPO, Xiaomi, or Samsung One UI. |
| **Localhost OpenCode binary fails on Android 10+** | OS W^X blocks `exec()` from app data folders on non-root Android 10+. Switch **Runtime Manager** to **Non-Root Embedded** or run via **Termux Bridge**. |
| **Kokoro speaks slowly or pauses** | Some SoCs generate int8 Kokoro slower than real-time. Lower speed slightly, switch to **System Voice**, or configure a fast **Cloud Voice**. |
| **Gemini model stopped responding** | Leave model ID set to `auto` so Jarvis selects an active model available to your key, or add a backup provider (DeepSeek / OpenRouter / Groq) for automatic failover. |

---

## O. Known Limitations & Verification Status

We maintain strict transparency about what is verified in this repository vs. what requires physical hardware testing:

- Read [`docs/LIMITATIONS.md`](docs/LIMITATIONS.md) for honest notes covering OEM background throttling, local 1.5B GGUF phone-control constraints, offline English vs. Google Hindi recognition scope, and WhatsApp/YouTube accessibility assumptions.
- Read [`docs/VERIFICATION.md`](docs/VERIFICATION.md) and run `./gradlew :app:testDebugUnitTest` to inspect automated Robolectric coverage across routing, security redaction, memory export/import, voice studio, AI profiles, Orb studio, multi-agent orchestration, agent runtime server/downloader, and splash/branding.
- Physical hardware benchmarks (real-room `"Hey Jarvis"` wake sensitivity, Realme/Xiaomi screen-off survival, Termux `llama-server` IPC on OEM ROMs) must be validated on target Android devices.

---

## P. Roadmap

Current tracked engineering priorities (see [`TODO.md`](TODO.md) for full details):

- Lower time-to-first-audio latency across Kokoro (`SpeechPacer`, stock phrase caching, NNAPI/XNNPACK evaluation) and Cloud TTS pre-warming
- Expand real-device benchmarking and latency telemetry inside Settings
- Improve offline Hindi neural ASR/TTS options alongside cloud providers
- Deeper skill plugins & MCP tool integrations inside the Agent Runtime ecosystem

---

## Q. Contributing

Contributions — bug reports, device compatibility reports, translations, documentation, and pull requests — are welcome!

- Read our [Contributing Guide](CONTRIBUTING.md) before opening a PR.
- Please abide by our [Code of Conduct](CODE_OF_CONDUCT.md).
- To add an interface language, copy `app/src/main/res/values/strings*.xml` into `values-<code>/` and run `./gradlew lintDebug`.

---

## R. License, Changelog & Credits

- **License**: Licensed under the **GNU General Public License v3.0 (`GPL-3.0-only`)**. See [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE) (includes earlier MIT commit history notes and commercial licensing details).
- **Documentation & Policies**: [`INSTALLATION.md`](INSTALLATION.md) · [`UPDATE_GUIDE.md`](UPDATE_GUIDE.md) · [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md) · [`MODEL_POLICY.md`](MODEL_POLICY.md) · [`MODEL_CATALOGUE.md`](MODEL_CATALOGUE.md) · [`TERMS.md`](TERMS.md) · Official Static Website in [`website/`](website/index.html).
- **Jetpack Compose J.A.R.V.I.S HUD (`hud/`)**: Upgraded `MainActivity` to Jetpack Compose + MVVM (`JarvisHudViewModel`) + DataStore with 8 fan-inspired personality modes (not affiliated with Marvel), passive touch pass-through `SYSTEM_ALERT_WINDOW` overlay (`HudOverlayService`), `ON`/`QUIET`/`SHAKE` listening modes (8s follow-up), top telemetry bar, `TOOLS` System Report, WhatsApp confirmation flow, `FileActionService` (`FileProvider` open, details, zip/SAF compress, undo-delete trash), offline QA cache + fuzzy app suggestions, and privacy controls (`FLAG_SECURE`, clipboard auto-clear, `CLEAR MY DATA`).
- **Offline Mode, Model Hub & Smart Update Hardening**: `EmbeddedRuntime` resolves Hub-downloaded GGUFs directly with explicit 10-state engine reporting and strict embedded-only routing in `AiMode.OFFLINE`. `ModelDownloadQueue` adds bounded 1×/2× downloads, real-time speed/ETA/Range detection, and O(1) UI updates. `GitHubReleaseChecker`, `UpdateInstaller`, `UpdateSchedulerService`, and `UpdateCheckWorker` (`WorkManager`) enforce exact ABI → universal → null selection, signing certificate SHA-256 compatibility, `minSdkVersion` validation, periodic background checks, and update history logging.
- **In-App Update & Cursor Supervision**: Centralized configuration lives in [`AppLinks.kt`](app/src/main/java/com/anamol/jarvis/config/AppLinks.kt) and [`website/assets/config.js`](website/assets/config.js); cursor health, `DETECTING` lifecycle tracking, battery/thermal throttling, checkpoints, and dry-run planning are coordinated by `CursorSupervisor`.
- **Changelog**: Track all version milestones in [`CHANGELOG.md`](CHANGELOG.md).
- **Credits & Open-Source Stack**:
  - **[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)** (`Apache-2.0`) — on-device keyword spotting, Kroko streaming ASR, and Kokoro runtime
  - **[Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M)** (`Apache-2.0`) — natural on-device neural speech synthesis
  - **[OpenCode](https://github.com/anomalyco/opencode)** & **[llama.cpp](https://github.com/ggml-org/llama.cpp)** (`MIT`) — agent runtime & local GGUF inference inspiration/integration
  - **[anthropic-java](https://github.com/anthropics/anthropic-sdk-java)** & **[OkHttp](https://square.github.io/okhttp/)** (`MIT` / `Apache-2.0`) — networking & SDK support
  - **[Apache Commons Compress](https://commons.apache.org/proper/commons-compress/)** (`Apache-2.0`) — verified runtime archive extraction
  - **Bundled Fonts**: `Space Grotesk`, `Inter`, `JetBrains Mono`
  - **Project Origin**: Built upon the open-source *Jarvis* foundation by **Mohammad Joud Julius** and upgraded into **Anamol Jarvis AI** (`com.anamol.jarvis`).
