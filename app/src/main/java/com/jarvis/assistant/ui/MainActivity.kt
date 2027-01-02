package com.jarvis.assistant.ui

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.hud.HudPreferences
import com.jarvis.assistant.hud.PrivacyGuard
import com.jarvis.assistant.ui.future.FutureJarvisApp
import com.jarvis.assistant.ui.future.FutureJarvisTheme
import com.jarvis.assistant.ui.future.FutureJarvisViewModel
import com.jarvis.assistant.ui.future.FutureTab

/**
 * Primary Jarvis Future AI Jetpack Compose shell backed by [FutureJarvisViewModel].
 * Features the 5-engine Unified Orb & Neural Brain, 8 AI personas, Hindi-first voice assistant,
 * 35+ AI Provider Hub, and Future AI Lab connecting all existing Jarvis studios.
 */
class MainActivity : AppCompatActivity() {

    private val viewModel: FutureJarvisViewModel by viewModels()

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.setOrbListening(false)
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            viewModel.sendPrompt(overridePrompt = spoken, openChatTab = true)
        }
    }

    private val audioPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchVoicePrompt()
    }

    private val pickDocumentLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.attachDocument(uri, switchToChat = true)
        }
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            viewModel.attachImage(uri, switchToChat = true)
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
            val appCtx = applicationContext
            Thread({
                runCatching {
                    val server = com.jarvis.assistant.runtime.LocalAgentServer.get(appCtx)
                    if (server.runtimeManager.autoStartEnabled && !server.isRunning) {
                        server.start()
                    }
                }
                runCatching { com.jarvis.assistant.update.UpdateSchedulerService.syncSchedule(appCtx) }
                runCatching { com.jarvis.assistant.update.UpdateSchedulerService.maybeRunStartupCheck(appCtx) }
            }, "jarvis-main-startup").apply {
                isDaemon = true
                start()
            }
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                HudPreferences(this@MainActivity).snapshot.collect { snap ->
                    PrivacyGuard.applySecureFlag(this@MainActivity, snap.hideRecentsSecure)
                }
            }

            FutureJarvisTheme(themeMode = state.themeMode) {
                val isLight = !com.jarvis.assistant.ui.future.GlassTheme.colors.isDark
                val view = androidx.compose.ui.platform.LocalView.current
                LaunchedEffect(isLight) {
                    val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = isLight
                    controller.isAppearanceLightNavigationBars = isLight
                }

                FutureJarvisApp(
                    state = state,
                    vm = viewModel,
                    onVoiceClick = ::requestVoiceOrTalk,
                    onPickDocument = {
                        pickDocumentLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "text/*",
                                "application/json",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "*/*",
                            ),
                        )
                    },
                    onPickImage = {
                        pickImageLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAllData()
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
            "tasks" -> viewModel.selectTab(FutureTab.LAB)
            "talk" -> requestVoiceOrTalk()
            "hub" -> viewModel.selectTab(FutureTab.HUB)
            "chat" -> viewModel.selectTab(FutureTab.CHAT)
            "coding" -> {
                if (!viewModel.uiState.value.codingMode) viewModel.toggleCodingMode()
                viewModel.selectTab(FutureTab.CHAT)
            }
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
        val isHi = viewModel.uiState.value.isHindiUi
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (isHi) "hi-IN" else "en-IN")
            putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                if (isHi) "अपना जर्विस कमांड बोलें…" else "Speak your Jarvis command…",
            )
        }
        viewModel.setOrbListening(true)
        runCatching { speechLauncher.launch(intent) }.onFailure {
            viewModel.setOrbListening(false)
        }
    }

    /** Kept for compatibility with fragments referencing MainActivity.goTo(tabId). */
    fun goTo(tabId: Int) {
        when (tabId) {
            R.id.nav_models -> viewModel.selectTab(FutureTab.HUB)
            R.id.nav_settings -> viewModel.selectTab(FutureTab.LAB)
            else -> viewModel.selectTab(FutureTab.CORE)
        }
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}
