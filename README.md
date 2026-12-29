<div align="center">

<img src="docs/images/icon.png" alt="Jarvis" width="96" />

# Jarvis

**A Hindi-first, offline-first voice assistant for Android that uses your phone for you.**

Say *"Hey Jarvis, YouTube खोलो और टॉर्च जलाओ"* and Jarvis opens YouTube the moment you say *"और"*, switches the torch on, and answers in Hindi. Simple commands run by rules without any AI model, speech recognition and the Hindi voice work offline, and an optional on-device Qwen3.5 model or a cloud API key handles harder requests.

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)

[Download](#install) · [Features](#features) · [Hindi usage](#using-jarvis-in-hindi) · [Offline models](#offline-models-and-downloads) · [Permissions](#permissions) · [Contributing](CONTRIBUTING.md)

<br />

<img src="docs/images/home.png" alt="Home screen" width="200" />&nbsp;
<img src="docs/images/settings.png" alt="Settings with Piper Hindi voices" width="200" />&nbsp;
<img src="docs/images/downloads.png" alt="Hindi-first offline setup downloads" width="200" />&nbsp;
<img src="docs/images/models.png" alt="Models" width="200" />

</div>

---

## Table of contents

- [What's new in 0.2.0](#whats-new-in-020)
- [Why Jarvis?](#why-jarvis)
- [Features](#features)
- [Install](#install)
- [First-time setup](#first-time-setup)
- [Permissions](#permissions)
- [Using Jarvis in Hindi](#using-jarvis-in-hindi)
- [Offline models and downloads](#offline-models-and-downloads)
- [AI providers (optional cloud)](#ai-providers-optional-cloud)
- [Instant commands, memory and AI modes](#instant-commands-memory-and-ai-modes)
- [How it works](#how-it-works)
- [Voice speed](#voice-speed)
- [Building from source](#building-from-source)
- [Project structure](#project-structure)
- [Privacy and safety](#privacy-and-safety)
- [Limitations](#limitations)
- [Roadmap](#roadmap)
- [Contributing](#contributing)
- [Acknowledgements](#acknowledgements)
- [License](#license)

## What's new in 0.2.0

- **Streaming voice commands.** With offline speech recognition, safe commands start while you are still speaking. *"YouTube खोलो और टॉर्च जलाओ"* opens YouTube as soon as *"और"* is heard, in spoken order. A single command runs after a short settle pause (~350 ms) so *"open YouTube"* does not fire just before *"Music"* arrives. Say **"रुको" / "ruko" / "stop"** to stop at once; correct yourself mid-sentence with **"नहीं" / "no" / "actually" / "गलत"**. Calls, messages, deletes, payments, typing, tapping and anything for the model never run from a half-heard sentence — they wait for the final text and their normal confirmations.
- **Offline streaming speech recognition with Vosk.** Small Hindi (44 MB) and small English (41 MB) models stream words while you speak. They are downloaded on demand, resumed if interrupted, verified by MD5, and can be deleted again. Hindi is the default; English commands are understood in Hindi mode too.
- **Hindi-first replies and Piper Hindi voices.** Jarvis understands Hindi, Hinglish and English and replies in Hindi (Devanagari) by default. Three Piper Hindi voices — **Priyamvada** (female), **Pratham** (male) and **Rohan** (male), about 21 MB each — can be downloaded, previewed, switched and sped up (0.7×–1.5×) from Settings. If no Piper voice is installed, Android's Hindi voice is used.
- **Offline model manager with Qwen3.5.** Offline models live outside the APK and are managed in **Settings → Assistant**: **Qwen3.5-2B** (Q4_K_M, 1.28 GB) for normal phones and **Qwen3.5-0.8B** (Q4_K_M, 532 MB) for phones with 4 GB RAM or less. Download, pause/resume, switch and delete; size, RAM requirement, licence (Apache-2.0), this phone's RAM and whether the model fits are shown.
- **Read notifications aloud.** Ask *"read my notifications"* or *"मेरे नोटिफिकेशन पढ़ो"* after granting optional notification access. The newest notifications are read first (up to six in full, the rest counted). They are kept in memory only — never on disk, never sent anywhere.
- **Low-battery and low-RAM awareness.** When woken with 15% battery or less and not charging, Jarvis adds a short heads-up (urgent at 5% or less), throttled so it does not nag. If the selected on-device model is too heavy for the phone's RAM, it says so once a day and suggests Qwen3.5-0.8B.
- **Hindi-first first-run setup.** Onboarding now offers the four offline pieces that make Hindi work out of the box: wake word (17 MB), Vosk Hindi (44 MB), Vosk English (41 MB) and a Piper Hindi voice (21 MB), about 124 MB in total.

## Why Jarvis?

Phone assistants can answer questions, but most of them can't use your apps for you. Jarvis can. It reads the screen through Android's accessibility service, decides what to tap and type with the AI model you choose, and keeps going until the job is done.

- **Hindi first.** Hindi/Hinglish commands, Hindi replies, Hindi speech recognition and Hindi neural voices are the default. English mode is one tap away.
- **Offline first.** Without a cloud model or cloud voice, nothing leaves the phone: wake word, Vosk speech recognition, Piper/Kokoro voices, simple commands by rules and the Qwen3.5 model on the phone all work locally.
- **Streaming.** Safe commands run while you are still talking, and *"रुको"* stops them instantly.
- **Your choice of model.** Use the on-device Qwen3.5, or optionally Claude, OpenAI, Gemini, Groq, OpenRouter, LM Studio or Ollama.
- **Works with any app.** Jarvis uses apps the way you do, so it doesn't need special integrations.
- **Open source** under the GNU GPL v3.

## Features

### Voice, language and streaming
- **"Hey Jarvis" wake word.** Offline keyword spotting with [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), so no audio leaves the phone while it waits. Custom English wake phrases, the floating bubble and the notification's *Talk* action also work.
- **Offline streaming speech recognition.** [Vosk](https://alphacephei.com/vosk/) small Hindi and small English models (Settings → Assistant → Offline speech recognition, or the first-run downloads). The Sherpa English recognizer remains as an English fallback. Google's recognizer is used only online when no offline model is installed for the chosen language.
- **Hindi-first replies.** In Hindi mode (the default) every model request is instructed to reply in Hindi in Devanagari while understanding Hindi, Hinglish and English. Greetings, acknowledgements, *"हाँ?"* and fast-command replies follow the same language. Switch to English with *"English mode"* / *"speak in English"* or in Settings.
- **Piper Hindi voices.** Priyamvada, Pratham and Rohan run on the phone through sherpa-onnx's VITS engine, start speaking after the first clause and make the next sentence while the current one plays. Preview, switch and change speed in **Settings → Voice**. Falls back to Android's Hindi voice if a Piper voice is missing.
- **English and cloud voices.** [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M) with 11 British and American voices, or a cloud voice from **Google Gemini**, **OpenAI**, **ElevenLabs**, **Fish Audio** or any OpenAI-compatible server.
- **Talk naturally.** Talk over Jarvis to interrupt it, or just say "stop". After it answers, carry on without the wake word ("...and tell her I'll be late"); it remembers the last few exchanges. Say "Hey Jarvis" during a task to stop or redirect it.
- **One-breath commands.** "Hey Jarvis, turn on the flashlight" works without waiting for a prompt. If you pause after "Hey Jarvis", it asks "हाँ?" (or "Yes?" in English mode).
- **Streaming safe commands.** Open app, torch, volume, media controls, camera and time/date/battery run incrementally as described in [What's new](#whats-new-in-020). Everything sensitive waits for the final sentence and confirmations.
- **Streaming replies.** Jarvis starts speaking after the first clause of a reply and makes each next sentence while the current one plays. It uses the phone's echo cancellation and tells its own voice apart from yours, so it doesn't interrupt itself.

### Phone control (accessibility)
- Taps, long-presses, types, scrolls, swipes, presses Back/Home and opens apps.
- Multi-step flows: reads the screen, performs one step, verifies the result and repeats.
- Confirms before calls, messages, deletes and payments in code, not only in the prompt.
- Can take screenshots for vision models when the screen text isn't enough.
- Asks you a spoken question when it needs to, for example *"Which Sarah, Sarah Jones or Sarah Lee?"*
- Wakes the screen and asks you to unlock when the phone is locked.

### Show me how

With phone control enabled, say or type “Jarvis, show me how to change text size”, “show me how to use dark mode”, or “show me how to change notifications for Clock”. Jarvis opens Android Settings and outlines the control for you to use. For text size, it follows you from Display to the font slider. You can scroll to find a setting or leave Settings to end the guide. The guides run offline.

### Share to Jarvis

Select a passage in another Android app, tap **Share → Jarvis**, and review or edit the text. Choose **Read aloud**, **Summarize**, or **Draft a reply**. You can edit and copy the result back to the original app. A shared URL is treated as text.

Sharing works with the assistant switched off and without microphone or phone-control permissions. It uses your configured voice and AI mode. In **Offline** mode, reading uses the downloaded voice and summaries and drafts use the installed on-device model. Shared passages and results stay out of task history.

**Turn a message into a plan.** Share “Dinner Friday at 7 at Priya’s, bring the charger” and tap **Create event**. Review the title, place and packing list, confirm which Friday, and choose a local time. **Open event in calendar** opens a draft to save. **Draft packing reminder** opens a separate calendar entry 30 minutes earlier. Choose the alert and save each entry in your calendar. Planning works offline without a model. Automatic extraction recognizes common English dates and times. You can fill in every field yourself.

### Listening, routines and awareness
- **Follow-ups without the wake word**, custom routines (Home → Routines), alarms, timers, torch, volume, music controls, battery and time questions.
- **Read notifications aloud** (optional notification access). *"read my notifications"* / *"मेरे नोटिफिकेशन पढ़ो"*. Clearable notifications only; Jarvis's own, group summaries and ongoing items like music players are skipped; nothing is stored on disk.
- **Low battery:** when woken at 15% or less and not charging, Jarvis mentions it once (urgent at 5% or less; repeats after 10 minutes or a 5% drop).
- **Low RAM:** if the chosen on-device model doesn't fit the phone's memory, Jarvis suggests Qwen3.5-0.8B once a day; Settings shows the phone's RAM and whether the model fits.
- **Command history and memories:** task history with step-by-step replay, and memories you can view, edit and delete.
- **Floating bubble and Dynamic Island:** the small orb waits at the screen edge (tap to talk, drag to move, hold to open Jarvis); the black pill shows listening, thinking and speaking, with a card for progress and stop controls.
- Runs as a foreground service, can start at boot, and a setup walkthrough covers permissions, phone control, battery settings and downloads.
- **"About you" notes** and **per-app tips** help phone control. **Crash reports.** If the app crashes, the next launch offers a report you can share.

<div align="center">
<img src="docs/images/island-listening.png" alt="Island while listening" width="260" />&nbsp;&nbsp;
<img src="docs/images/island-speaking.png" alt="Island while speaking" width="260" />
<br /><br />
<img src="docs/images/island-expanded.png" alt="Island expanded" width="420" />
</div>

## Install

### Requirements
- Android 8.0 (API 26) or newer.
- An Android phone or emulator using `arm64-v8a`, `armeabi-v7a` (32-bit ARM), or `x86_64`. Choose the APK for your device, or use the universal APK if you are unsure.
- Free space: about 130 MB for the app and the Hindi-first offline setup (wake word + Vosk Hindi + Vosk English + one Piper voice), plus **532 MB–1.28 GB** if you download an on-device Qwen3.5 model. Cloud-only use needs no offline AI model.
- **No account is required.** Install the on-device model (downloaded in the app) **or** add an API key for a cloud model, or point Jarvis at LM Studio/Ollama on your computer.

### Download
1. Get the latest `Jarvis-v0.2.0*.apk` from [**Releases**](https://github.com/anamolkumar7061/jarvis/releases).
2. Open it on your phone. If asked, allow your browser or file manager to **install unknown apps**.
3. Open Jarvis and follow the setup walkthrough.

> Jarvis is not on the Play Store. Google restricts apps that use the accessibility service the way Jarvis does, so it's distributed for sideloading.

## First-time setup

The walkthrough guides you through each step and ticks it off when it's done. You can run it again from Settings.

| Step | What it's for |
|---|---|
| **Microphone and notifications** | Hearing "Hey Jarvis" and the follow-up, and showing the status notification. |
| **Phone control** (accessibility service) | Reading the screen and tapping and typing for you. On Android 13+ you may see *"Restricted setting"*. Fix it in *Settings → Apps → Jarvis → ⋮ → Allow restricted settings*, then try again. |
| **Background running** (optional) | Stops Android from closing Jarvis. On Samsung, Xiaomi, Huawei and similar phones, also set Jarvis to *Unrestricted* in its battery settings. |
| **Downloads** (124 MB, use Wi-Fi) | Wake word (17 MB), Vosk Hindi speech recognition (44 MB), Vosk English speech recognition (41 MB) and the Piper Hindi voice Priyamvada (21 MB). All four work offline. |
| **A model** | Add a cloud model with a key, **or** let Jarvis download the on-device Qwen3.5 model (it starts by itself in the background when no cloud model is saved). |

You can also grant **Notification access** later in **Settings → Permissions → Notification access** (optional, for reading notifications aloud), and download the other Piper voices, the English Kokoro voice or a different Qwen3.5 model from Settings.

<div align="center">
<img src="docs/images/onboarding.png" alt="Welcome" width="200" />&nbsp;
<img src="docs/images/model-edit.png" alt="Adding a model" width="200" />
</div>

## Permissions

| Permission / access | Why Jarvis asks | Needed for |
|---|---|---|
| **Microphone** (`RECORD_AUDIO`) | Wake word, speech recognition and follow-ups | Voice commands |
| **Notifications** (`POST_NOTIFICATIONS`, Android 13+) | Status notification with *Talk* / *Stop task* / *Hide island* | Running in the background |
| **Phone control** (accessibility service) | Read the screen, tap, type, scroll, swipe, Back/Home; draws the floating bubble and task island | Phone control, bubble, island. Simple device commands and chat work without it. |
| **Notification access** (notification listener) | Read current notifications aloud when you ask | *"read my notifications"* only. Optional; contents stay in memory, are never stored or uploaded, and you can revoke it anytime. |
| **Contacts, Phone, Phone state** | Find a contact and place/confirm a call | *"call Mum"*. Android asks the first time you use a contact. |
| **Battery optimisation** (ignore) | Keep listening with the screen off | Optional background reliability |
| **Internet + network state** | Download models and talk to cloud models/voices | Optional; offline features work without it |
| **Wake lock, start at boot** | Keep the microphone service alive, start when the phone boots (if enabled) | Background reliability |
| **Set alarm** (`SET_ALARM`) | Set an alarm/timer without opening the clock app | Alarms and timers |
| **Termux "run commands"** (`com.termux.permission.RUN_COMMAND`) | Optional: ask Termux to start an external `llama-server` | Only the optional Termux profile; the built-in on-device runtime needs no Termux. |

Jarvis never asks for your GitHub/Google password, and API keys are stored only in the app's private storage and sent only to the provider they belong to.

## Using Jarvis in Hindi

Hindi is the default language. Jarvis understands **Devanagari Hindi**, **Hinglish (Roman Hindi)** and **English**, and replies in **Hindi (Devanagari)**. You can speak or type.

| You say (any of these) | What happens |
|---|---|
| *"Hey Jarvis, YouTube खोलो"* / *"YouTube kholo"* | Opens YouTube (runs after a short settle pause if that's the whole sentence). |
| *"YouTube खोलो और टॉर्च जलाओ"* | Opens YouTube the moment *"और"* is heard, then turns the torch on — without waiting for you to finish. |
| *"रुको"* / *"ruko"* / *"stop"* | Stops the current task, reply and any queued actions immediately. Text after it is treated as a new command. |
| *"YouTube kholo nahi Chrome kholo"* / *"यूट्यूब खोलो नहीं क्रोम खोलो"* | Correction: runs the corrected command (Chrome). A trailing *"नहीं"* retracts the request. |
| *"म्यूजिक बजाओ"* / *"गाना बंद करो"* | Plays/pauses music. *"बंद करो"* inside a real command pauses/turns off; alone it stops Jarvis. |
| *"आवाज़ बढ़ाओ"* / *"टॉर्च जलाओ"* / *"टॉर्च बुझाओ"* | Volume and torch. |
| *"5 मिनट का टाइमर लगाओ"* / *"सुबह 7 बजे का अलार्म लगाओ"* | Timer and alarm. |
| *"क्या समय हुआ है"* / *"बैटरी कितनी है"* / *"आज की तारीख"* | Time, battery, date — answered by rules, no model. |
| *"मेरे नोटिफिकेशन पढ़ो"* / *"meri notifications sunao"* | Reads notifications aloud (needs notification access; Jarvis tells you where to turn it on). |
| *"WhatsApp खोलो और मम्मी को मैसेज भेजो कि मैं आ रहा हूँ"* | Opens WhatsApp, then phone control drafts the message; sending still needs your confirmation. |
| *"ऑफलाइन मोड"* / *"इंग्लिश मोड"* / *"हिंदी मोड"* | Switches AI mode or language. *"speak in English"* / *"English mode"* switches replies and recognition to English. |

- **Reply language follows the mode.** In Hindi mode the model is told to always answer in Hindi (Devanagari) even when you speak English or Hinglish. In English mode it answers in English.
- **Change language in Settings → Assistant → Language:** *हिंदी / Hinglish · offline* (default) or *English · offline*. The hint under the chips shows which models are installed and what is used otherwise.
- **Voices:** in Hindi mode Piper Hindi (Priyamvada/Pratham/Rohan) is preferred when installed, otherwise Android's Hindi TTS. Pick the voice and speed in **Settings → Voice** (engine *Piper Hindi*). Use *Preview voice* to hear it before choosing.
- **Safety in Hindi:** calls, messages, deletes, payments and anything that changes things outside the phone wait for the complete sentence and the normal confirmation. Partial words like *"मैसेज"*, *"भेजो"*, *"हटाओ"*, *"पैसे"* block incremental execution.

## Offline models and downloads

Everything below is stored outside the APK, in Jarvis's private files folder, and can be deleted from Settings. Downloads resume after a pause (HTTP Range), are checked for size, and are verified with MD5 (Vosk) or SHA-256 (Qwen3.5) where a digest is known.

### Speech recognition and wake word

| Download | Where | Size | Notes |
|---|---|---|---|
| **Hey Jarvis wake word** (sherpa-onnx KWS) | Settings → Listening | 17 MB | Offline keyword spotting |
| **Vosk small Hindi** (`vosk-model-small-hi-0.22`) | Onboarding; Settings → Assistant → Offline speech recognition | 44 MB | Streaming words in Hindi/Hinglish; MD5 verified; Apache-2.0 |
| **Vosk small English** (`vosk-model-small-en-us-0.15`) | Onboarding; Settings → Assistant → Offline speech recognition | 41 MB | Streaming words for English mode; MD5 verified; Apache-2.0 |
| **Sherpa English** (Kokoro streaming Zipformer) | Settings → Listening | 57 MB | English fallback if Vosk English isn't installed |

With Vosk Hindi installed, Hindi mode needs no internet for listening. Without it, Hindi mode uses Google's recognizer (online) when allowed.

### Hindi voices (Piper)

| Voice | Style | Size | Source |
|---|---|---|---|
| **Priyamvada** (default) | Hindi female | 21 MB | `vits-piper-hi_IN-priyamvada-medium-int8` |
| **Pratham** | Hindi male | 21 MB | `vits-piper-hi_IN-pratham-medium-int8` |
| **Rohan** | Hindi male | 21 MB | `vits-piper-hi_IN-rohan-medium-int8` |

Download the selected voice in **Settings → Voice** (engine *Piper Hindi*), preview it, switch voices and set **Speed** (0.7×–1.5×). Piper Hindi voices are from [rhasspy/piper-voices](https://huggingface.co/rhasspy/piper-voices) (MIT), bundled for sherpa-onnx in the `k2-fsa/sherpa-onnx` `tts-models` release (Apache-2.0).

### On-device AI models (Qwen3.5, GGUF Q4_K_M)

| Model | Parameters | Size | RAM requirement | Context | Licence | For |
|---|---|---|---|---|---|---|
| **Qwen3.5-2B** (default on normal phones) | 2B | 1.28 GB | 6 GB minimum, 8 GB recommended | 4096 | Apache-2.0 | Best understanding for chat and multi-step commands |
| **Qwen3.5-0.8B** (default on weak phones) | 0.8B | 532 MB | 3 GB minimum, 4 GB recommended | 2048 | Apache-2.0 | Phones with 4 GB RAM or less; faster and lighter |

Manage them in **Settings → Assistant → On-device model**:

- Pick a model chip (Qwen3.5-2B / Qwen3.5-0.8B). The info line shows its size, RAM requirement, licence, **this phone's RAM** and whether it fits.
- **Download / Pause** — downloads resume where they stopped; the first source is from `unsloth/Qwen3.5-*-GGUF` on Hugging Face, with an `lmstudio-community` mirror as backup, verified by SHA-256.
- **Delete** removes the model file from the phone (with a confirmation) so you can free the space or switch models.
- On a weak phone (Android low-RAM flag, or less than about 6.5 GB total memory) Jarvis defaults to Qwen3.5-0.8B from the start.
- If a selected model doesn't fit the phone's RAM, Jarvis warns you when woken (once a day) and suggests Qwen3.5-0.8B.

The on-device runtime (`libllama_server.so`, built from [llama.cpp](https://github.com/ggml-org/llama.cpp), MIT) ships in the APK; the weights do not. When there is no cloud model saved, Jarvis downloads the selected model in the background (on Wi-Fi unless *Allow the model download on mobile data* is on).

### English and cloud voices

- **Kokoro-82M** (Apache-2.0, ~100 MB): 11 natural English voices, downloadable in Settings → Voice (engine *Kokoro*). Used in English mode when installed. Its full name and description are in *Voice* settings with a *Preview voice* button.
- **Cloud voices**: Google Gemini, OpenAI, ElevenLabs, Fish Audio or any OpenAI-compatible HTTPS server. Configured under Settings → Voice; keys stay on the phone and are sent only to that provider.

## AI providers (optional cloud)

Jarvis works without any cloud provider. Add one only if you want stronger reasoning than a small on-device model can give.

| Provider | Default model | Notes |
|---|---|---|
| **On-device Qwen3.5** | Qwen3.5-2B or 0.8B (GGUF Q4_K_M) | Built-in `llama-server` runtime; downloaded model outside the APK; works in Offline mode |
| **Claude** (Anthropic) | `claude-opus-5-5` | Official Anthropic Java SDK. *Effort* trades speed for care. |
| **OpenAI** | `gpt-5` | Any model on your account that supports tool calling. |
| **LM Studio** | `local-model` | Use an HTTPS reverse proxy with a trusted certificate and enter its `/v1` URL. |
| **Ollama** | `qwen2.5:14b` | Expose Ollama through a trusted HTTPS reverse proxy and enter its `/v1` URL. |
| **OpenRouter, Gemini, Groq, Custom** | editable | Any OpenAI-compatible `/chat/completions` endpoint with tool calling. |

Small local models struggle with long, multi-step phone tasks. If results are unreliable, use bigger cloud models, or use the instant commands.

## Instant commands, memory and AI modes

Simple commands run without any AI model, so they are fast and work offline: "open YouTube", "go back", "scroll down", "volume up", "turn on the flashlight", "pause the music", "set a timer for 5 minutes", "what time is it", "read my notifications", "search for pizza near me". Hinglish ("YouTube kholo", "awaaz kam karo") and Devanagari Hindi work too. Each direct action checks its result (app in front, volume level, torch state, music playing) before Jarvis says it worked. Anything else goes to the AI.

- **AI mode** (Settings → Assistant, or say "offline mode" / "online mode" / "automatic mode"): *Auto* (default) uses the on-device model for short simple questions and cloud models when configured and reachable; *Online* prefers the cloud; *Offline* never leaves the phone.
- **Offline by default.** With no cloud model saved, Jarvis uses rules and the on-device Qwen3.5 model only; no API key is needed. Add a cloud model optionally for harder requests.
- **Memory**: "when I say yt, open YouTube", "remember that I prefer short answers", "forget my wifi name", "what do you remember". Manage everything in Settings → Assistant → Memories. It stays on the phone.
- **Task history** with replay: Home → Task history; view, delete individual entries or clear all.
- For the optional Termux profile in Auto/Online mode, see [docs/INSTALL.md](docs/INSTALL.md). Design notes and honest limits: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/LIMITATIONS.md](docs/LIMITATIONS.md).

## How it works

```mermaid
flowchart LR
    A["Microphone"] --> B["Wake word<br/>(on device)"]
    B --> C["Vosk streaming speech<br/>(Hindi / English, on device)"]
    C --> D{"Streaming planner"}
    D -- "safe & complete" --> E["Fast actions<br/>(open app, torch, volume…)"]
    D -- "rest / sensitive" --> F{"Agent loop"}
    F -- "read screen" --> G["Accessibility<br/>service"]
    G -- "numbered list of<br/>on-screen elements" --> F
    F -- "screen + task" --> H["AI model<br/>(Qwen3.5 on phone or cloud)"]
    H -- "next action:<br/>tap 12, type, scroll…" --> F
    F -- "perform action" --> G
    F -- "finished" --> I["Piper Hindi / Kokoro voice<br/>(on device)"]
```

1. **Listen.** One microphone stream feeds the wake word detector. After "Hey Jarvis", the same audio goes to Vosk (or the fallback recognizer), which emits partial words in real time.
2. **Stream safe steps.** The pure-Kotlin planner splits partial text at connectors (*"और"*, *"aur"*, *"and"*, *"then"*), applies corrections and stop words, and runs only allow-listed commands (open app, torch, volume, media, camera, time/date/battery) that are not followed by sensitive words. A single trailing command waits ~350 ms for the text to settle. Anything else stays for the final sentence.
3. **Look.** The accessibility service turns the current screen into a compact numbered list, like `[12] Button "Send"`.
4. **Think.** The model gets the task, the screen and tools (`tap`, `type_text`, `scroll`, `swipe`, `open_app`, `press_key`, `look_at_screen`, `ask_user`, `finish`…). It picks one action.
5. **Act.** Jarvis performs the action, verifies the result, reads the screen again and repeats until the model calls `finish`.
6. **Reply.** The result is spoken aloud in Hindi (Piper) or English (Kokoro) and shown on the task island.

## Voice speed

Kokoro is a large model, and on many phones it makes speech only about as fast as it plays. Jarvis is built around that, so a reply sounds continuous instead of stopping and starting.

| | Before | Now |
|---|---|---|
| Wait before the second sentence of a streamed answer | 2.7 s | 0.2 s |
| First sound, for a reply that opens with a long sentence | 9.2 s | 2.0 s |
| Total silence inside that reply | 5.4 s | 2.1 s |

Measured with the real Kokoro model (int8, 4 threads) on a desktop CPU where it makes speech about as fast as it plays, which is roughly a phone that only just keeps up. Times on a phone will differ.

How it gets there:

- **The next sentence is made while this one plays.** Speech is made on one thread and played on another; Piper uses the same streaming queue as Kokoro.
- **Speech starts after the first clause.** A reply is cut into pieces; the first is at most 40 characters, cut at a comma where there is one.
- **Pieces fit the phone.** The voice times itself as it speaks, so each piece is only as long as can be made before the speech already waiting runs out.
- **Lighter on modest phones.** The models run on the phone's fast cores only (2 to 4 threads). On phones with 4 GB of memory or less they make shorter pieces, which need less memory.

Piper Hindi voices are much smaller (~21 MB), so on most phones they speak faster than real time and start almost immediately. After a voice preview, Settings tells you if the selected voice takes longer to make speech than to play it.

## Building from source

You need **JDK 17+** and the **Android SDK** (API 35). Android Studio provides both.

```bash
git clone https://github.com/anamolkumar7061/jarvis.git
cd jarvis
git checkout v0.2.0        # or: git checkout feature/v0.2.0
./gradlew assembleDebug    # first build downloads sherpa-onnx and vosk-android
adb install -r app/build/outputs/apk/debug/app-universal-debug.apk
```

The APK variants are built per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`) plus a universal APK. `versionName` is `0.2.0` and `versionCode` is `2`.

Run the tests:

```bash
./gradlew testDebugUnitTest    # UI flows, crash safety, layout checks, streaming planner, Vosk/Piper/model tests
./gradlew lintDebug
```

Screenshots of every page are written to `app/build/screenshots` by `ScreenshotTest`; CI uploads them as an artifact. You can also run the voice pipeline against the real speech engine and models on your computer — see [CONTRIBUTING.md](CONTRIBUTING.md#real-engine-tests).

Releases are built by GitHub Actions (`.github/workflows/release.yml`) when a `v*` tag is pushed: it runs the tests, builds signed release APKs for all ABIs plus a universal APK, checks every APK's signer SHA-256 against the `RELEASE_SIGNER_SHA256` repository variable, checks that they are not debuggable, and publishes them to [Releases](https://github.com/anamolkumar7061/jarvis/releases).

## Project structure

```
app/src/main/java/com/jarvis/assistant/
├── agent/
│   ├── PhoneAgent.kt              # the agent loop, system prompt and tools
│   ├── Llm.kt                     # ChatSession interface and connection test
│   ├── AnthropicSession.kt        # Claude via the official SDK
│   └── OpenAiCompatibleSession.kt # OpenAI, LM Studio, Ollama, OpenRouter, Gemini, Groq
├── accessibility/
│   ├── JarvisAccessibilityService.kt  # taps, typing, gestures, screenshots, island, bubble
│   └── ScreenReader.kt                # screen → numbered element list
├── router/
│   ├── FastCommandRouter.kt   # rules: English, Hinglish and Devanagari → FastCommand
│   ├── FastActionExecutor.kt  # runs fast commands with Android APIs and verifies results
│   ├── IncrementalCommandPlanner.kt # streaming safety gate, connectors, corrections, stop words
│   ├── Lexicon.kt             # Devanagari/Hinglish normalisation
│   └── Commands.kt, MultiStep.kt, TaskRouting.kt
├── runtime/
│   ├── EmbeddedRuntime.kt     # on-device llama-server lifecycle, download/resume/delete/switch
│   ├── OfflineModels.kt       # Qwen3.5-2B / 0.8B catalogue, sizes, SHA-256, RAM fit
│   └── DeviceHealth.kt        # low-battery and low-RAM heads-ups
├── notifications/
│   ├── JarvisNotificationListener.kt # notification access listener (memory only)
│   └── NotificationReader.kt   # NotificationStore + read-aloud formatting
├── voice/
│   ├── VoiceInput.kt          # microphone, wake word, Vosk streaming sessions, stop/continuation words
│   ├── VoskModels.kt, VoskSpeech.kt # Vosk Hindi/English models and recognizer
│   ├── Piper.kt               # Piper Hindi voices (Priyamvada, Pratham, Rohan), streaming TTS
│   ├── Kokoro.kt              # Kokoro English voice
│   ├── SpeechChunks.kt, SpeechPacer.kt, Cpu.kt # fast, paced speech
│   ├── CloudVoice.kt          # Gemini, OpenAI, ElevenLabs, Fish Audio and OpenAI-compatible voices
│   ├── AudioOut.kt, Voice.kt, SystemVoice.kt
│   ├── CommandListener.kt     # Google speech recognizer fallback (online)
│   └── ModelDownloader.kt     # resumable downloads, MD5/SHA-256 verification, safe unpack
├── persona/
│   ├── ReplyLanguage.kt       # Hindi/English reply rules and recognizer/voice locales
│   └── Persona.kt             # greetings, acknowledgements
├── service/
│   ├── JarvisService.kt       # foreground service: wake → stream/listen → act → reply
│   └── BootReceiver.kt
├── ui/                        # Home, Models, Settings, onboarding, routines, memory, task island
├── Settings.kt                # preferences (Hindi + Piper defaults), providers, model profiles
└── CrashReporter.kt
```

## Privacy and safety

- **Offline by default.** Without a saved cloud model or cloud voice, speech recognition (Vosk), the voice (Piper/Kokoro) and the on-device Qwen3.5 model keep audio, text and replies on the phone. Simple commands never use a model or the network. In Auto/Online modes the system speech recognizer (Google) is only used when no offline model is installed for the chosen language, and it may use its provider's servers.
- **What gets sent (only if you configure it):** while a task runs, the active application's accessible text (and its window image on Android 14+ if screenshots are enabled) goes to the model provider you chose. If you pick a cloud voice, the sentences Jarvis speaks go to that voice provider. Select Offline to keep assistant processing on-device.
- **Streaming safety gate.** Only harmless, reversible commands (`OpenApp` without sensitive words, `OpenInstalledApp`, `Flashlight`, `Volume`, `Media`, `OpenCamera`, time/date/battery questions) can run from a partial sentence. Words for calls, messages, sending, deleting, removing, paying, transferring, ordering, booking, buying, recording and resetting block streaming; those commands and everything for the model/screen controller wait for the complete sentence and their normal confirmations. An action that already ran (for example an app that was opened) cannot be undone by *"रुको"*, but queued and running tasks are stopped immediately.
- **Notifications.** Notification access is optional and off until you grant it. The listener keeps only the current, clearable notifications in memory (never on disk), skips Jarvis's own notifications, group summaries, ongoing items (music, downloads) and anything without text; they are read only when you ask and are never sent to a model or voice provider. Revoking access clears them.
- **Task history** stores action descriptions locally when **Remember what tasks I have done** is enabled. Related task titles can be shared with a cloud model only if you enable cloud memory sharing. Replay steps stay on the device. Memories stay on the phone; cloud models see only answer-style notes unless you allow more.
- **API keys** are stored in the app's private storage and only sent to the provider they belong to. Never commit keys or secrets to this repository.
- **Confirming actions.** Calls, messages, deletes and payments are confirmed in code as well as in the prompt; Jarvis asks you to complete ambiguous controls, sends and purchases on the phone. Safety rules live in the prompt and **models can still make mistakes** — watch what it does until you trust it. Stop a task at any time from the task island, the notification or by saying *"रुको"* / *"stop"*.

Found a security problem? Please see [SECURITY.md](SECURITY.md).

## Limitations

- **Android only.** iOS doesn't allow one app to control others.
- **The phone must be unlocked** for Jarvis to act (except simple lock-screen-safe actions such as time, volume, torch and media keys). Android doesn't allow accessibility actions behind the lock screen.
- **Small on-device models are small.** Qwen3.5-2B/0.8B are much lighter than cloud models: they are fine for short chat and simple Hindi commands, but long multi-step phone control is slower and less reliable. Use instant commands or a cloud model for hard tasks, and prefer Qwen3.5-0.8B on phones with 4 GB RAM or less.
- **Piper Hindi voices are Hindi.** They read Devanagari/Hinglish well; for all-English replies switch to English mode and use Kokoro, the phone's English voice or a cloud voice. Without a Piper voice installed, Android's Hindi TTS quality depends on your phone's TTS engine.
- **Streaming has limits.** An early safe action runs before the sentence ends (that's the point) and cannot be undone if you then say *"रुको"* or correct yourself; use *"रुको"* to stop queued/running work. A partial step that is not allow-listed never runs early. In Hindi mode, ask for calls/messages/deletes as complete sentences.
- **Vosk small models** are fast and fully offline, but less accurate than cloud recognition in noisy rooms or with strong accents. The English Sherpa model and Google's online recognizer remain as fallbacks.
- **Notifications read aloud** need notification access and a connected listener; only clearable notifications with text are included, newest first, at most six in full (the rest are counted). Jarvis cannot dismiss them.
- **Wake word accuracy** was measured with synthetic speech (18/18 detected, 0/60 false alarms on sound-alike phrases). Real rooms are noisier. The mic button, floating bubble and notification *Talk* button always work.
- **Android 14+** may block a microphone service from starting at boot. If so, open the app once.
- **Interrupting** works best on phones with good echo cancellation (most recent phones). With the speaker very loud, "stop"/"रुको" may occasionally need repeating; tapping the island always works.
- **Battery:** listening for the wake word uses a little power continuously; low battery is flagged when Jarvis is woken (≤15%, not charging).
- **Native voice engines** (Vosk, Piper, the on-device Qwen3.5 runtime) are validated by unit tests and CI builds here, but were not tested on physical phones by the maintainer of this fork; report device-specific issues on GitHub.

## Roadmap

Ideas we'd love help with:

- [ ] More languages for the wake word, speech recognition and voice
- [x] Custom wake words. In **Settings → Listening → Wake phrase**, add an English phrase or clear it to restore the default. “Hey Jarvis” and “Jarvis” also work with a custom phrase.
- [x] 32-bit ARM and x86_64 builds
- [x] Task history with replay of each step, memories you can view/edit/delete
- [x] Per-app tips that help the model
- [x] Translations of the app interface (English and Hindi)
- [x] Offline streaming Hindi/English speech recognition (Vosk), Hindi neural voices (Piper), on-device Qwen3.5 model manager
- [x] Streaming safe commands during speech, with stop and corrections
- [x] Reading notifications aloud, low-battery/low-RAM awareness

## Contributing

Contributions are welcome: bug reports, testing on more phones, new providers, translations and code. See **[CONTRIBUTING.md](CONTRIBUTING.md)** for how to build, test and send a pull request. Everyone taking part is expected to follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## Acknowledgements

Jarvis is built on these open-source projects and models. Each keeps its own licence.

| Project | Used for | Licence |
|---|---|---|
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | On-device wake word, English speech recognition and text-to-speech engine (Kokoro, Piper VITS) | Apache-2.0 |
| [Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) | English neural voice | Apache-2.0 |
| [Piper voices](https://huggingface.co/rhasspy/piper-voices) (Priyamvada, Pratham, Rohan) | Hindi neural voices (int8 bundles from the sherpa-onnx `tts-models` release) | MIT |
| [Vosk](https://alphacephei.com/vosk/) | Offline streaming speech recognition (Hindi and English) | Apache-2.0 |
| [Vosk small models](https://alphacephei.com/vosk/models) (`vosk-model-small-hi-0.22`, `vosk-model-small-en-us-0.15`) | Hindi/Hinglish and English recognition models | Apache-2.0 |
| [Qwen3.5](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF) (GGUF Q4_K_M, `unsloth` and `lmstudio-community`) | On-device language models (2B and 0.8B) | Apache-2.0 |
| [llama.cpp](https://github.com/ggml-org/llama.cpp) | On-device `llama-server` runtime | MIT |
| [Zipformer keyword spotter](https://k2-fsa.github.io/sherpa/onnx/kws/index.html) (gigaspeech 3.3M) | "Hey Jarvis" detection | See model page |
| [Kroko streaming Zipformer](https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models) | English speech recognition fallback | See model page |
| [Anthropic Java SDK](https://github.com/anthropics/anthropic-sdk-java) | Claude API | MIT |
| [OkHttp](https://github.com/square/okhttp) | OpenAI-compatible APIs | Apache-2.0 |
| [Apache Commons Compress](https://commons.apache.org/proper/commons-compress/) | Unpacking model downloads | Apache-2.0 |
| [Material Components](https://github.com/material-components/material-components-android) | UI | Apache-2.0 |

The voice, speech and language models aren't included in this repository. The app downloads them on demand from the sherpa-onnx releases, `alphacephei.com/vosk/models` and Hugging Face, verifying sizes and (where known) MD5/SHA-256 digests.

*Jarvis is an independent project. It is not affiliated with or endorsed by Marvel, Disney, Anthropic, OpenAI, Google, Alibaba (Qwen) or Alpha Cephei (Vosk).*

## License

Copyright (C) 2026 Mohammad Joud Julius.

Jarvis is free software under the [GNU General Public License v3.0](LICENSE) (GPL-3.0-only). You can use it, study it, change it and share it. If you share a changed version, or an app that includes Jarvis's code, you must release its source code under the same licence. It comes with no warranty.

To use Jarvis in a closed-source product, or anywhere you can't follow the GPL, a separate commercial licence is available from the copyright holder; open an issue to ask.

Versions up to and including commit `746f3a4` (8 December 2026) were released under the MIT License and stay available under it. See [NOTICE](NOTICE).

The v0.2.0 changes in this fork are available under the same GPL-3.0-only licence from <https://github.com/anamolkumar7061/jarvis>; the original project and credits are preserved above.

<div align="center">
<br />
If Jarvis is useful to you, please consider giving it a star.
</div>
