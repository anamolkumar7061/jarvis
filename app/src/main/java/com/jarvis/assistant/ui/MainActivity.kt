package com.jarvis.assistant.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.speech.RecognizerIntent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.Settings
import com.jarvis.assistant.hud.PrivacyGuard
import com.jarvis.assistant.hud.ui.ClearDataConfirmDialog
import com.jarvis.assistant.hud.ui.FileDetailsDialog
import com.jarvis.assistant.hud.ui.FilesBottomSheet
import com.jarvis.assistant.hud.ui.JarvisHudScreen
import com.jarvis.assistant.hud.ui.JarvisHudTheme
import com.jarvis.assistant.hud.ui.ModesBottomSheet
import com.jarvis.assistant.hud.ui.ToolsBottomSheet

/**
 * Primary J.A.R.V.I.S Jetpack Compose HUD shell backed by [JarvisHudViewModel].
 * Preserves access to all existing Jarvis studios (Local Model Hub, Smart Updates,
 * Security Center, Settings, Browser Assistant, Device Intelligence, and Activity).
 */
class MainActivity : AppCompatActivity() {

    private val hudViewModel: com.jarvis.assistant.hud.ui.JarvisHudViewModel by viewModels()
    private var pendingSafSourceUri: Uri? = null

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        hudViewModel.setListeningState(false)
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            hudViewModel.submitCommand(spoken)
        }
    }

    private val audioPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchVoicePrompt()
    }

    private val overlayPermLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (AndroidSettings.canDrawOverlays(this)) {
            hudViewModel.setOverlayEnabled(true)
        }
    }

    private val importFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) hudViewModel.importFileFromSaf(uri)
    }

    private val safZipSourceLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingSafSourceUri = uri
            safZipDestLauncher.launch("jarvis_archive.zip")
        }
    }

    private val safZipDestLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { target ->
        val src = pendingSafSourceUri
        pendingSafSourceUri = null
        if (src != null && target != null) {
            hudViewModel.compressSafUri(src, target)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
        if (!settings.onboarded) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }

        if (savedInstanceState == null) {
            handleShortcut(intent)
            if (!Setup.isDone(this, Setup.Item.MICROPHONE)) {
                requestPermissions(Setup.PERMISSIONS, 1)
            }
            val server = com.jarvis.assistant.runtime.LocalAgentServer.get(this)
            if (server.runtimeManager.autoStartEnabled && !server.isRunning) {
                Thread({ runCatching { server.start() } }, "jarvis-runtime-autostart").apply {
                    isDaemon = true
                    start()
                }
            }
            com.jarvis.assistant.update.UpdateSchedulerService.syncSchedule(this)
            com.jarvis.assistant.update.UpdateSchedulerService.maybeRunStartupCheck(this)
        }

        setContent {
            val state by hudViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(state.prefs.hideRecentsSecure) {
                PrivacyGuard.applySecureFlag(this@MainActivity, state.prefs.hideRecentsSecure)
            }

            LaunchedEffect(state.overlayPermissionMissing) {
                if (state.overlayPermissionMissing) {
                    hudViewModel.consumeOverlayPermissionPrompt()
                    val permIntent = Intent(
                        AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName"),
                    )
                    runCatching { overlayPermLauncher.launch(permIntent) }
                }
            }

            JarvisHudTheme(mode = state.prefs.personalityMode) {
                JarvisHudScreen(
                    state = state,
                    onInputChange = hudViewModel::onInputChanged,
                    onSendCommand = { hudViewModel.submitCommand() },
                    onTalkClick = { requestVoiceOrTalk() },
                    onPasteClick = hudViewModel::pasteFromClipboard,
                    onOpenModes = { hudViewModel.setShowModesSheet(true) },
                    onCycleLanguage = hudViewModel::cycleResponseLanguage,
                    onToggleIdentity = {
                        val next = if (state.prefs.personalityMode == com.jarvis.assistant.hud.PersonalityMode.ULTRON) {
                            com.jarvis.assistant.hud.PersonalityMode.JARVIS
                        } else {
                            com.jarvis.assistant.hud.PersonalityMode.ULTRON
                        }
                        hudViewModel.activateMode(next, speakGreeting = true)
                    },
                    onOpenTools = {
                        hudViewModel.refreshTelemetryAndCounts()
                        hudViewModel.setShowToolsSheet(true)
                    },
                    onAcceptSuggestion = hudViewModel::acceptAppSuggestion,
                    onConfirmWhatsApp = hudViewModel::confirmWhatsAppSend,
                    onCancelWhatsApp = hudViewModel::cancelWhatsAppFlow,
                    onUndoLastDelete = hudViewModel::undoLastDelete,
                    onConsumeSnack = hudViewModel::consumeSnack,
                )

                if (state.showModesSheet) {
                    ModesBottomSheet(
                        activeMode = state.prefs.personalityMode,
                        onHearVoice = hudViewModel::previewModeVoice,
                        onActivate = { mode ->
                            hudViewModel.activateMode(mode, speakGreeting = true)
                            hudViewModel.setShowModesSheet(false)
                        },
                        onDismiss = { hudViewModel.setShowModesSheet(false) },
                    )
                }

                if (state.showToolsSheet) {
                    ToolsBottomSheet(
                        state = state,
                        onSelectListeningMode = hudViewModel::setListeningMode,
                        onToggleOverlay = hudViewModel::setOverlayEnabled,
                        onToggleOfflineFirst = hudViewModel::setOfflineFirst,
                        onToggleHideRecents = hudViewModel::setHideRecentsSecure,
                        onToggleAutoClearClipboard = hudViewModel::setAutoClearClipboard,
                        onOpenFiles = {
                            hudViewModel.setShowToolsSheet(false)
                            hudViewModel.setShowFilesSheet(true)
                        },
                        onRequestClearData = {
                            hudViewModel.setShowToolsSheet(false)
                            hudViewModel.setShowClearDataDialog(true)
                        },
                        onOpenOfflineHub = {
                            hudViewModel.setShowToolsSheet(false)
                            startActivity(Intent(this@MainActivity, LocalModelHubActivity::class.java))
                        },
                        onOpenUpdates = {
                            hudViewModel.setShowToolsSheet(false)
                            startActivity(Intent(this@MainActivity, UpdateActivity::class.java))
                        },
                        onOpenSecurity = {
                            hudViewModel.setShowToolsSheet(false)
                            startActivity(Intent(this@MainActivity, SecurityActivity::class.java))
                        },
                        onOpenSettings = {
                            hudViewModel.setShowToolsSheet(false)
                            startActivity(Intent(this@MainActivity, SettingsCategoryActivity::class.java))
                        },
                        onDismiss = { hudViewModel.setShowToolsSheet(false) },
                    )
                }

                if (state.showFilesSheet) {
                    FilesBottomSheet(
                        files = state.workspaceFiles,
                        trash = state.trashFiles,
                        onImportSaf = { importFileLauncher.launch(arrayOf("*/*")) },
                        onCreateNoteFile = hudViewModel::createQuickNoteFile,
                        onCompressViaSaf = { safZipSourceLauncher.launch(arrayOf("*/*")) },
                        onOpen = { hudViewModel.openManagedFile(it.file) },
                        onDetails = { hudViewModel.inspectFileDetails(it.file) },
                        onCompress = { hudViewModel.compressManagedFile(it.file) },
                        onDeleteToTrash = { hudViewModel.deleteFileToTrash(it.file) },
                        onRestore = hudViewModel::restoreFromTrash,
                        onEmptyTrash = hudViewModel::emptyTrash,
                        onDismiss = { hudViewModel.setShowFilesSheet(false) },
                    )
                }

                state.fileDetails?.let { details ->
                    FileDetailsDialog(report = details, onDismiss = hudViewModel::dismissFileDetails)
                }

                if (state.showClearDataDialog) {
                    ClearDataConfirmDialog(
                        onConfirm = {
                            hudViewModel.setShowClearDataDialog(false)
                            hudViewModel.secureClearAllData()
                        },
                        onDismiss = { hudViewModel.setShowClearDataDialog(false) },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcut(intent)
    }

    private fun handleShortcut(intent: Intent?) {
        when (intent?.getStringExtra("shortcut")) {
            "browser" -> startActivity(Intent(this, BrowserAssistantActivity::class.java))
            "device" -> startActivity(Intent(this, DeviceIntelligenceActivity::class.java))
            "tasks" -> hudViewModel.setShowToolsSheet(true)
            "talk" -> requestVoiceOrTalk()
        }
    }

    private fun requestVoiceOrTalk() {
        if (Setup.isDone(this, Setup.Item.MICROPHONE)) {
            launchVoicePrompt()
        } else {
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun launchVoicePrompt() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, com.jarvis.assistant.persona.ReplyLanguage.recognizerTag(Settings(this@MainActivity).speechLanguage))
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your J.A.R.V.I.S command...")
        }
        hudViewModel.setListeningState(true)
        runCatching { speechLauncher.launch(intent) }.onFailure {
            hudViewModel.setListeningState(false)
        }
    }

    /** Kept for compatibility with fragments referencing MainActivity.goTo(tabId). */
    fun goTo(tabId: Int) {
        when (tabId) {
            com.jarvis.assistant.R.id.nav_models -> startActivity(Intent(this, LocalModelHubActivity::class.java))
            com.jarvis.assistant.R.id.nav_settings -> startActivity(Intent(this, SettingsCategoryActivity::class.java))
            else -> hudViewModel.setShowToolsSheet(true)
        }
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}
