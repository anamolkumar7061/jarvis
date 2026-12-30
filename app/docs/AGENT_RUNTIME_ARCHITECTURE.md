# Jarvis Agent Runtime Architecture (`v0.4.0`)

## Execution Pipeline

```text
User Request
   → Jarvis Brain (`brain/JarvisBrain.kt`)
   → Task Planner (`tasks/TaskPlanner.kt`)
   → Local Agent Server (`runtime/LocalAgentServer.kt`, `127.0.0.1:<port>`)
   → Agent Execution Engine (`runtime/AgentExecutionEngine.kt`)
   → Selected AI Model (per-agent override or primary + fallback chain)
   → Tool Selection (`AgentToolRegistry`, 10 typed tools)
   → Permission & Risk Check (workspace confinement + destructive action confirmation)
   → Task Execution & Verification
   → User Response & Session Metadata
```

## Runtime Execution Modes

1. **Embedded Agent Runtime (Non-Root Default)**
   - Runs directly inside the Jarvis Android process on `127.0.0.1:4096` (ephemeral fallback if occupied).
   - Zero extra downloads, zero root requirement, works across all Android 8.0+ ABIs and 4–8 GB RAM phones.
   - Exposes `/health`, `/status`, `/tools`, `/tools/execute`, `/sessions`, `/logs`, and `/mcp` (JSON-RPC 2.0 `initialize`, `tools/list`, `tools/call`).
2. **OpenCode Bridge (Non-Root / Termux)**
   - Checks official upstream GitHub releases at `https://api.github.com/repos/anomalyco/opencode/releases/latest`.
   - Downloads compatible archive (`opencode-linux-arm64.tar.gz` or `opencode-linux-x64.tar.gz`) using HTTP `Range` resumption.
   - Verifies SHA-256 digest when published in release metadata (rejects and deletes corrupt files on mismatch).
   - Safely extracts `.tar.gz` into app-private storage (`filesDir/agent_runtime/versions/<version>/`) with strict canonical path boundary checks and symlink filtering.
   - Retains previous version pointer for rollback, supports repair and uninstall.
   - Because upstream Linux binaries use GNU/Musl libc and Android 10+ restricts executing binaries from app-private writable storage, live `opencode serve` execution should be bridged via Termux or an isolated Linux environment.
3. **Optional Advanced Root Mode**
   - Read-only filesystem probe checks for common `su` paths without triggering Magisk/KernelSU prompts.
   - Requests root access **only** after explicit user confirmation inside `RuntimeManagerActivity`.
   - Always falls back cleanly to Non-Root mode if denied or unavailable.

## Security Safeguards

- **Localhost Isolation:** `LocalAgentServer` binds strictly to `InetAddress.getByName("127.0.0.1")`.
- **Constant-Time Token Auth:** Every endpoint except minimal `/health` requires `Authorization: Bearer <token>`, validated with `MessageDigest.isEqual`. Tokens are 256-bit `SecureRandom` values stored with Android Keystore (`CredentialCipher`).
- **API Key Protection:** Provider keys are never embedded in the APK, never written to logs, and encrypted at rest using AES-256-GCM in Android Keystore.
- **Archive Safety:** `.tar.gz` extraction verifies every entry stays strictly inside the target version directory and skips symlinks/hardlinks.
- **Tool Confinement:** File tools normalize paths with `canonicalFile` and restrict reads/writes to `filesDir/agent_workspace`. Overwrites, code edits, and potentially destructive commands require explicit confirmation.
