package com.jarvis.assistant.hud.ui

import android.app.Application
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.hud.FileActionService
import com.jarvis.assistant.hud.FileDetailsReport
import com.jarvis.assistant.hud.HudOverlayService
import com.jarvis.assistant.hud.HudPreferences
import com.jarvis.assistant.hud.HudPrefsSnapshot
import com.jarvis.assistant.hud.HudTelemetry
import com.jarvis.assistant.hud.ListeningMode
import com.jarvis.assistant.hud.LocalQaCache
import com.jarvis.assistant.hud.ManagedFileInfo
import com.jarvis.assistant.hud.OfflineCommandEngine
import com.jarvis.assistant.hud.OfflineResult
import com.jarvis.assistant.hud.PersonalityMode
import com.jarvis.assistant.hud.PrivacyGuard
import com.jarvis.assistant.hud.ShakeDetector
import com.jarvis.assistant.hud.TelemetryMonitor
import com.jarvis.assistant.hud.TrashedFileMeta
import com.jarvis.assistant.hud.WhatsAppCommand
import com.jarvis.assistant.hud.WhatsAppFlow
import com.jarvis.assistant.hud.WhatsAppFlowState
import com.jarvis.assistant.hud.WhatsAppStep
import com.jarvis.assistant.persona.LanguageManager
import com.jarvis.assistant.persona.LanguagePreference
import com.jarvis.assistant.router.AppEntry
import com.jarvis.assistant.voice.SystemVoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class HudChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val tag: String = "",
    val fromCache: Boolean = false,
    val suggestionApp: AppEntry? = null,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class HudUiState(
    val prefs: HudPrefsSnapshot = HudPrefsSnapshot(),
    val responseLanguage: LanguagePreference = LanguagePreference.HINDI,
    val telemetry: HudTelemetry = HudTelemetry(),
    val messages: List<HudChatMessage> = emptyList(),
    val inputText: String = "",
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val followUpRemainingMs: Long = 0L,
    val whatsAppFlow: WhatsAppFlowState? = null,
    val workspaceFiles: List<ManagedFileInfo> = emptyList(),
    val trashFiles: List<TrashedFileMeta> = emptyList(),
    val fileDetails: FileDetailsReport? = null,
    val lastTrashed: TrashedFileMeta? = null,
    val snackMessage: String? = null,
    val qaCacheCount: Int = 0,
    val showModesSheet: Boolean = false,
    val showToolsSheet: Boolean = false,
    val showFilesSheet: Boolean = false,
    val showClearDataDialog: Boolean = false,
    val overlayPermissionMissing: Boolean = false,
)

/**
 * MVVM ViewModel powering the J.A.R.V.I.S Compose HUD:
 * coordinates DataStore preferences, real hardware telemetry, offline-first engine,
 * 8 personality voices (SystemVoice TTS), SHAKE wake detector (8s follow-up window),
 * WhatsApp confirmation flow, FileActionService with Undo Delete, and pass-through overlay.
 */
class JarvisHudViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val prefsRepo = HudPreferences(app)
    private val offlineEngine = OfflineCommandEngine(app)
    private val fileService = FileActionService(app)
    private val qaCache = LocalQaCache.get(app)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var voice: SystemVoice? = null
    private var shakeDetector: ShakeDetector? = null
    private var followUpJob: Job? = null

    private val _uiState = MutableStateFlow(
        HudUiState(
            responseLanguage = LanguageManager.getPreference(application),
            messages = listOf(
                HudChatMessage(
                    isUser = false,
                    text = PersonalityMode.JARVIS.greeting,
                    tag = "READY",
                ),
            ),
        ),
    )
    val uiState: StateFlow<HudUiState> = _uiState.asStateFlow()

    init {
        voice = runCatching { SystemVoice(app) }.getOrNull()
        shakeDetector = ShakeDetector(app) {
            mainHandler.post { onShakeWakeTriggered() }
        }

        // Collect reactive DataStore preferences
        viewModelScope.launch {
            prefsRepo.snapshot.collect { snap ->
                _uiState.update { it.copy(prefs = snap) }
                syncShakeSensor(snap.listeningMode)
            }
        }

        // Periodic lightweight telemetry refresh (no aggressive polling)
        viewModelScope.launch {
            while (true) {
                refreshTelemetryAndCounts()
                delay(5_000L)
            }
        }

        refreshFiles()
    }

    private fun syncShakeSensor(mode: ListeningMode) {
        if (mode == ListeningMode.SHAKE) {
            shakeDetector?.start()
        } else {
            shakeDetector?.stop()
        }
    }

    fun refreshTelemetryAndCounts() {
        viewModelScope.launch(Dispatchers.IO) {
            val lang = _uiState.value.prefs.languageTag
            val tele = TelemetryMonitor.read(app, lang)
            val cacheCount = runCatching { qaCache.qaCount() }.getOrDefault(0)
            _uiState.update { it.copy(telemetry = tele, qaCacheCount = cacheCount) }
        }
    }

    fun onInputChanged(value: String) {
        _uiState.update { it.copy(inputText = value) }
    }

    fun cycleResponseLanguage() {
        val choices = listOf(
            LanguagePreference.HINDI,
            LanguagePreference.ENGLISH,
            LanguagePreference.HINGLISH,
            LanguagePreference.AUTO_DETECT,
        )
        val current = _uiState.value.responseLanguage
        val next = choices[(choices.indexOf(current).coerceAtLeast(0) + 1) % choices.size]
        LanguageManager.setPreference(app, next)
        _uiState.update { it.copy(responseLanguage = next, snackMessage = "Reply language: ${next.nativeLabel}") }
    }

    fun setShowModesSheet(show: Boolean) { _uiState.update { it.copy(showModesSheet = show) } }
    fun setShowToolsSheet(show: Boolean) { _uiState.update { it.copy(showToolsSheet = show) } }
    fun setShowFilesSheet(show: Boolean) {
        if (show) refreshFiles()
        _uiState.update { it.copy(showFilesSheet = show) }
    }
    fun setShowClearDataDialog(show: Boolean) { _uiState.update { it.copy(showClearDataDialog = show) } }
    fun dismissFileDetails() { _uiState.update { it.copy(fileDetails = null) } }
    fun consumeSnack() { _uiState.update { it.copy(snackMessage = null) } }
    fun consumeOverlayPermissionPrompt() { _uiState.update { it.copy(overlayPermissionMissing = false) } }

    fun setListeningState(active: Boolean) {
        _uiState.update { it.copy(isListening = active) }
        val mode = _uiState.value.prefs.personalityMode
        HudOverlayService.pushUpdate(
            context = app,
            mode = mode,
            wakeState = if (active) "Listening..." else "Hey Jarvis",
            transcript = "",
            response = "",
            interactive = active,
        )
    }

    private fun onShakeWakeTriggered() {
        if (_uiState.value.prefs.listeningMode != ListeningMode.SHAKE) return
        val mode = _uiState.value.prefs.personalityMode
        speakLine("Yes, listening.", mode)
        appendMessage(isUser = false, text = "Shake wake detected — 8s follow-up window active.", tag = "SHAKE")
        startFollowUpWindow()
        HudOverlayService.pushUpdate(
            context = app,
            mode = mode,
            wakeState = "Shake wake · 8s window",
            transcript = "",
            response = "Listening without repeating Jarvis...",
            interactive = true,
        )
    }

    private fun startFollowUpWindow() {
        followUpJob?.cancel()
        followUpJob = viewModelScope.launch {
            var remaining = ListeningMode.SHAKE_FOLLOW_UP_WINDOW_MS
            while (remaining > 0L) {
                _uiState.update { it.copy(followUpRemainingMs = remaining, isListening = true) }
                delay(150L)
                remaining -= 150L
            }
            _uiState.update { it.copy(followUpRemainingMs = 0L, isListening = false) }
        }
    }

    // ---- Personality Modes ----

    fun previewModeVoice(mode: PersonalityMode) {
        speakLine(mode.greeting, mode)
    }

    fun activateMode(mode: PersonalityMode, speakGreeting: Boolean = true) {
        viewModelScope.launch {
            prefsRepo.setPersonalityMode(mode)
        }
        appendMessage(isUser = false, text = mode.greeting, tag = mode.displayName)
        if (speakGreeting) speakLine(mode.greeting, mode)
        HudOverlayService.pushUpdate(
            context = app,
            mode = mode,
            wakeState = "Mode switched",
            transcript = "",
            response = mode.greeting,
            interactive = false,
        )
    }

    // ---- Listening & Privacy Settings ----

    fun setListeningMode(mode: ListeningMode) {
        viewModelScope.launch { prefsRepo.setListeningMode(mode) }
        val note = when (mode) {
            ListeningMode.ON -> "ON mode: wake phrase active with battery-aware throttling."
            ListeningMode.QUIET -> "QUIET mode: voice-activity gated listening enabled."
            ListeningMode.SHAKE -> "SHAKE mode: zero mic while idle. Double-shake to wake (8s window)."
        }
        _uiState.update { it.copy(snackMessage = note) }
    }

    fun setHideRecentsSecure(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setHideRecentsSecure(enabled) }
    }

    fun setAutoClearClipboard(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoClearClipboard(enabled) }
    }

    fun setOfflineFirst(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOfflineFirst(enabled) }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        if (enabled && !HudOverlayService.canDraw(app)) {
            _uiState.update { it.copy(overlayPermissionMissing = true) }
            return
        }
        viewModelScope.launch { prefsRepo.setOverlayEnabled(enabled) }
        if (enabled) {
            val started = HudOverlayService.start(app, _uiState.value.prefs.personalityMode)
            _uiState.update {
                it.copy(snackMessage = if (started) "Pass-through HUD overlay started." else "Grant overlay permission to start HUD.")
            }
        } else {
            HudOverlayService.stop(app)
            _uiState.update { it.copy(snackMessage = "HUD overlay stopped.") }
        }
    }

    fun pasteFromClipboard() {
        val autoClear = _uiState.value.prefs.autoClearClipboard
        val pasted = PrivacyGuard.readAndMaybeClearClipboard(app, autoClear)
        if (pasted.isNullOrEmpty()) {
            _uiState.update { it.copy(snackMessage = "Clipboard is empty.") }
            return
        }
        _uiState.update {
            it.copy(
                inputText = pasted,
                snackMessage = if (autoClear) "Pasted — clipboard will auto-clear." else "Pasted from clipboard.",
            )
        }
    }

    fun secureClearAllData() {
        viewModelScope.launch(Dispatchers.IO) {
            PrivacyGuard.secureClearAllData(app, prefsRepo)
            withContext(Dispatchers.Main) {
                HudOverlayService.stop(app)
                _uiState.update {
                    HudUiState(
                        messages = listOf(
                            HudChatMessage(isUser = false, text = "All local data wiped. ${PersonalityMode.JARVIS.greeting}", tag = "CLEAN"),
                        ),
                        snackMessage = "All local data cleared.",
                    )
                }
                refreshTelemetryAndCounts()
                refreshFiles()
            }
        }
    }

    // ---- Command Execution ----

    fun submitCommand(rawOverride: String? = null) {
        val cmd = (rawOverride ?: _uiState.value.inputText).trim()
        if (cmd.isEmpty()) return
        _uiState.update { it.copy(inputText = "") }
        appendMessage(isUser = true, text = cmd)
        val activeMode = _uiState.value.prefs.personalityMode
        val telemetry = _uiState.value.telemetry

        viewModelScope.launch(Dispatchers.IO) {
            val result = offlineEngine.handle(cmd, activeMode, telemetry)
            withContext(Dispatchers.Main) {
                when (result) {
                    is OfflineResult.SwitchMode -> {
                        activateMode(result.mode, speakGreeting = true)
                    }
                    is OfflineResult.StartWhatsApp -> {
                        val flow = WhatsAppFlow.startFlow(result.command)
                        _uiState.update { it.copy(whatsAppFlow = flow) }
                        val msg = "Prepared WhatsApp draft for ${result.command.contactName}. Confirm below to open WhatsApp."
                        appendMessage(isUser = false, text = msg, tag = "WHATSAPP")
                        speakLine("Ready to open ${result.command.contactName}'s WhatsApp chat. Please confirm.", activeMode)
                    }
                    is OfflineResult.OpenFilesPanel -> {
                        appendMessage(isUser = false, text = result.message, tag = "FILES")
                        setShowFilesSheet(true)
                    }
                    is OfflineResult.Reply -> {
                        appendMessage(
                            isUser = false,
                            text = result.text,
                            tag = result.tag,
                            fromCache = result.fromCache,
                            suggestionApp = result.suggestionApp,
                        )
                        speakLine(result.text, activeMode)
                        HudOverlayService.pushUpdate(
                            context = app,
                            mode = activeMode,
                            wakeState = if (telemetry.online) "Online" else "Offline",
                            transcript = cmd,
                            response = result.text,
                            interactive = false,
                        )
                        refreshTelemetryAndCounts()
                    }
                }
                if (_uiState.value.prefs.listeningMode == ListeningMode.SHAKE) {
                    startFollowUpWindow()
                }
            }
        }
    }

    fun acceptAppSuggestion(appEntry: AppEntry) {
        val ok = offlineEngine.launchApp(appEntry)
        val mode = _uiState.value.prefs.personalityMode
        val reply = if (ok) "${mode.acknowledgeOpen} Opening ${appEntry.label}." else "Unable to launch ${appEntry.label}."
        appendMessage(isUser = false, text = reply, tag = "PHONE")
        speakLine(reply, mode)
    }

    // ---- WhatsApp Confirmation Flow ----

    fun confirmWhatsAppSend() {
        val flow = _uiState.value.whatsAppFlow ?: return
        val res = WhatsAppFlow.launchConfirmed(app, flow.command)
        val outcome = res.getOrElse { "Could not open WhatsApp: ${it.message}" }
        _uiState.update {
            it.copy(
                whatsAppFlow = flow.copy(step = WhatsAppStep.OPENED_IN_WHATSAPP),
                snackMessage = outcome,
            )
        }
        appendMessage(isUser = false, text = outcome, tag = "WHATSAPP")
    }

    fun cancelWhatsAppFlow() {
        val flow = _uiState.value.whatsAppFlow ?: return
        _uiState.update {
            it.copy(
                whatsAppFlow = null,
                snackMessage = "WhatsApp draft cancelled — nothing sent.",
            )
        }
        appendMessage(isUser = false, text = "Cancelled message to ${flow.command.contactName}.", tag = "WHATSAPP")
    }

    // ---- File Actions & Undo Delete ----

    fun refreshFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            val files = fileService.listWorkspaceFiles()
            val trash = fileService.listTrash()
            _uiState.update { it.copy(workspaceFiles = files, trashFiles = trash) }
        }
    }

    fun importFileFromSaf(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = fileService.importFromUri(uri)
            val msg = res.fold(
                onSuccess = { "Imported ${it.displayName} (${it.formattedSize})." },
                onFailure = { "Import failed: ${it.message}" },
            )
            _uiState.update { it.copy(snackMessage = msg) }
            refreshFiles()
        }
    }

    fun createQuickNoteFile() {
        viewModelScope.launch(Dispatchers.IO) {
            val notes = qaCache.listNotes(50)
            val body = if (notes.isEmpty()) "J.A.R.V.I.S Offline Note\nCreated on device."
            else notes.joinToString("\n") { "- ${it.text}" }
            val created = fileService.createTextFile("jarvis_notes_${System.currentTimeMillis() % 10000}.txt", body)
            _uiState.update { it.copy(snackMessage = "Created ${created.displayName}.") }
            refreshFiles()
        }
    }

    fun openManagedFile(file: File) {
        val res = fileService.openFile(file)
        if (res.isFailure) {
            _uiState.update { it.copy(snackMessage = "No viewer app found for ${file.name}.") }
        }
    }

    fun inspectFileDetails(file: File) {
        val report = fileService.getDetails(file)
        _uiState.update { it.copy(fileDetails = report) }
    }

    fun compressManagedFile(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = fileService.compressFile(file)
            val msg = res.fold(
                onSuccess = { "Compressed to ${it.displayName} (${it.formattedSize})." },
                onFailure = { "Compression failed: ${it.message}" },
            )
            _uiState.update { it.copy(snackMessage = msg) }
            refreshFiles()
        }
    }

    fun compressSafUri(sourceUri: Uri, targetZipUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = fileService.compressUriToSaf(sourceUri, targetZipUri)
            val msg = res.fold(
                onSuccess = { "Compressed ${FileActionService.formatSize(it)} via SAF." },
                onFailure = { "SAF compress failed: ${it.message}" },
            )
            _uiState.update { it.copy(snackMessage = msg) }
        }
    }

    fun deleteFileToTrash(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = fileService.moveToTrash(file)
            res.onSuccess { meta ->
                _uiState.update { it.copy(lastTrashed = meta, snackMessage = "Moved ${meta.displayName} to trash.") }
            }.onFailure { err ->
                _uiState.update { it.copy(snackMessage = "Delete failed: ${err.message}") }
            }
            refreshFiles()
        }
    }

    fun undoLastDelete() {
        val meta = _uiState.value.lastTrashed ?: return
        restoreFromTrash(meta)
    }

    fun restoreFromTrash(meta: TrashedFileMeta) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = fileService.restoreFromTrash(meta)
            val msg = res.fold(
                onSuccess = { "Restored ${it.displayName}." },
                onFailure = { "Restore failed: ${it.message}" },
            )
            _uiState.update {
                it.copy(
                    lastTrashed = if (it.lastTrashed?.trashName == meta.trashName) null else it.lastTrashed,
                    snackMessage = msg,
                )
            }
            refreshFiles()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch(Dispatchers.IO) {
            val count = fileService.emptyTrash()
            _uiState.update { it.copy(lastTrashed = null, snackMessage = "Permanently removed $count trashed file(s).") }
            refreshFiles()
        }
    }

    private fun appendMessage(
        isUser: Boolean,
        text: String,
        tag: String = "",
        fromCache: Boolean = false,
        suggestionApp: AppEntry? = null,
    ) {
        val msg = HudChatMessage(
            isUser = isUser,
            text = text,
            tag = tag,
            fromCache = fromCache,
            suggestionApp = suggestionApp,
        )
        _uiState.update { it.copy(messages = (it.messages + msg).takeLast(120)) }
    }

    private fun speakLine(text: String, mode: PersonalityMode) {
        val v = voice ?: return
        v.pitch = mode.ttsPitch
        v.speechRate = mode.ttsRate
        val language = _uiState.value.responseLanguage
        val ttsTag = when (language) {
            LanguagePreference.HINDI, LanguagePreference.HINGLISH -> "hi-IN"
            LanguagePreference.ENGLISH -> mode.ttsLocaleTag
            LanguagePreference.AUTO_DETECT -> {
                val lastUserText = _uiState.value.messages.lastOrNull { it.isUser }?.text.orEmpty()
                if (LanguageManager.detectInputLanguage(lastUserText) == LanguagePreference.ENGLISH) mode.ttsLocaleTag else "hi-IN"
            }
            LanguagePreference.CUSTOM -> "hi-IN"
        }
        v.locale = Locale.forLanguageTag(ttsTag)
        _uiState.update { it.copy(isSpeaking = true) }
        v.speak(text) {
            _uiState.update { it.copy(isSpeaking = false) }
        }
    }

    override fun onCleared() {
        followUpJob?.cancel()
        shakeDetector?.stop()
        runCatching { voice?.shutdown() }
        super.onCleared()
    }
}
