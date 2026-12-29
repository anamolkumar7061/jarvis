package com.jarvis.assistant.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import com.jarvis.assistant.R
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.voice.WakePhrase
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import com.jarvis.assistant.ai.Endpoints
import androidx.fragment.app.Fragment
import com.jarvis.assistant.CLOUD_VOICES
import com.jarvis.assistant.CloudVoiceConfig
import com.jarvis.assistant.KOKORO_VOICES
import com.jarvis.assistant.Settings
import com.jarvis.assistant.databinding.FragmentSettingsBinding
import com.jarvis.assistant.voice.Kokoro
import com.jarvis.assistant.voice.ModelDownloader
import com.jarvis.assistant.voice.PIPER_HINDI_VOICES
import com.jarvis.assistant.voice.PiperTts
import com.jarvis.assistant.voice.Speaker
import com.jarvis.assistant.profile.OrbConfig
import com.jarvis.assistant.profile.OrbState
import com.jarvis.assistant.profile.OrbStyle
import com.jarvis.assistant.profile.WakePieces

class SettingsFragment : Fragment() {

    private var _ui: FragmentSettingsBinding? = null
    private val ui get() = _ui!!
    private lateinit var settings: Settings
    private val refreshers = mutableListOf<() -> Unit>()
    private var preview: Speaker? = null
    private val onDownload: () -> Unit = { refreshers.forEach { it() } }
    private val main = Handler(Looper.getMainLooper())
    /** Piper voice being downloaded right now and its progress, or null. */
    private var piperDownload: Pair<String, Int>? = null
    private var piperError: String? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _ui = FragmentSettingsBinding.inflate(inflater, container, false)
        settings = Settings(requireContext())
        val activity = requireActivity()

        setupSections()

        // Profile / display
        ui.openProfilesButton.setOnClickListener {
            startActivity(Intent(requireContext(), ProfilesActivity::class.java))
        }
        ui.uiThemeChips.addChoice(getString(R.string.ui_theme_dark), "dark")
        ui.uiThemeChips.addChoice(getString(R.string.ui_theme_light), "light")
        ui.uiThemeChips.addChoice(getString(R.string.ui_theme_system), "system")
        ui.uiThemeChips.select(settings.uiTheme)
        ui.uiThemeChips.setOnCheckedStateChangeListener { _, _ ->
            settings.uiTheme = ui.uiThemeChips.selectedTag ?: "dark"
            (activity as? MainActivity)?.applyDisplaySettings()
        }
        ui.uiLanguageChips.addChoice(getString(R.string.ui_lang_system), "system")
        ui.uiLanguageChips.addChoice(getString(R.string.ui_lang_hi), "hi")
        ui.uiLanguageChips.addChoice(getString(R.string.ui_lang_en), "en")
        ui.uiLanguageChips.select(settings.uiLanguage)
        ui.uiLanguageChips.setOnCheckedStateChangeListener { _, _ ->
            val chosen = ui.uiLanguageChips.selectedTag ?: "system"
            settings.uiLanguage = chosen
            (activity as? MainActivity)?.applyDisplaySettings()
        }
        ui.largeFontSwitch.isChecked = settings.largeFont
        ui.largeFontSwitch.setOnCheckedChangeListener { _, v ->
            settings.largeFont = v
            (activity as? MainActivity)?.applyDisplaySettings()
        }
        ui.openModelsButton.setOnClickListener { (activity as? MainActivity)?.goTo(R.id.nav_models) }

        // Voice
        ui.engineChips.addChoice(getString(R.string.engine_piper), PiperTts.ENGINE)
        ui.engineChips.addChoice(getString(R.string.engine_kokoro), "kokoro")
        ui.engineChips.addChoice(getString(R.string.engine_system), "system")
        CLOUD_VOICES.forEach { ui.engineChips.addChoice(it.name, it.id) }
        ui.engineChips.select(settings.voiceEngine)
        ui.engineChips.setOnCheckedStateChangeListener { _, _ ->
            saveCloudFields()
            settings.voiceEngine = ui.engineChips.selectedTag ?: "kokoro"
            showVoiceSection()
        }
        refreshers += Setup.bindRows(activity, ui.kokoroRow, listOf(Setup.Item.VOICE))
        KOKORO_VOICES.forEach { ui.voiceChips.addChoice("${it.name} · ${if (it.accent.startsWith("British")) "UK" else "US"}", it.sid.toString()) }
        ui.voiceChips.select(settings.kokoroSpeaker.toString())
        ui.voiceChips.setOnCheckedStateChangeListener { _, _ ->
            ui.voiceChips.selectedTag?.toIntOrNull()?.let {
                settings.kokoroSpeaker = it
                Kokoro.prerender(requireContext(), it, settings.voiceSpeed)
            }
        }
        PIPER_HINDI_VOICES.forEach { ui.piperVoiceChips.addChoice("${it.name} · ${it.description}", it.id) }
        ui.piperVoiceChips.select(settings.piperVoiceId)
        ui.piperVoiceChips.setOnCheckedStateChangeListener { _, _ ->
            ui.piperVoiceChips.selectedTag?.let { id ->
                settings.piperVoiceId = id
                piperError = null
                refreshPiperSection()
                if (PiperTts.isReady(requireContext(), id)) PiperTts.warmUp(requireContext(), id)
            }
        }
        ui.piperDownloadButton.setOnClickListener { downloadPiperVoice() }
        piperError = null
        ui.speed.value = settings.voiceSpeed.coerceIn(0.7f, 1.5f).let { (Math.round(it * 20) / 20f) }
        ui.speedLabel.text = speedText(ui.speed.value)
        ui.speed.addOnChangeListener { _, v, _ ->
            settings.voiceSpeed = v
            ui.speedLabel.text = speedText(v)
        }
        ui.previewButton.setOnClickListener { previewVoice() }
        showVoiceSection()

        var previousVoiceUrl = ui.cloudUrl.text.toString()
        ui.cloudUrl.doAfterTextChanged {
            val next = it.toString()
            if (!Endpoints.sameOrigin(previousVoiceUrl, next)) ui.cloudKey.text?.clear()
            previousVoiceUrl = next
        }

        // Wake word
        refreshers += Setup.bindRows(activity, ui.wakeRow, listOf(Setup.Item.WAKE_WORD, Setup.Item.SPEECH))
        ui.customWake.text = getString(R.string.wake_phrase_value, settings.wakePromptPhrase)
        ui.customWake.setOnClickListener { editWakePhrase() }
        ui.wakeSwitch.isChecked = settings.wakeWordEnabled
        ui.bootSwitch.isChecked = settings.startOnBoot
        ui.wakeSwitch.setOnCheckedChangeListener { _, v -> settings.wakeWordEnabled = v }
        ui.bootSwitch.setOnCheckedChangeListener { _, v -> settings.startOnBoot = v }
        ui.bargeSwitch.isChecked = settings.interruptByTalking
        ui.bargeSwitch.setOnCheckedChangeListener { _, v -> settings.interruptByTalking = v }
        ui.followUpSwitch.isChecked = settings.followUp
        ui.followUpSwitch.setOnCheckedChangeListener { _, v -> settings.followUp = v }


        // Permissions
        refreshers += Setup.bindRows(
            activity, ui.permissionRows,
            listOf(Setup.Item.MICROPHONE, Setup.Item.PHONE_CONTROL, Setup.Item.BACKGROUND, Setup.Item.NOTIFICATIONS),
        )

        // About you
        ui.notes.setText(settings.personalNotes)
        ui.appTips.setText(settings.appTips)
        ui.maxSteps.setText(settings.maxSteps.toString())
        ui.islandSwitch.isChecked = settings.showIsland
        ui.islandSwitch.setOnCheckedChangeListener { _, v -> settings.showIsland = v }
        ui.islandSizeChips.addChoice(getString(R.string.island_size_small), "small")
        ui.islandSizeChips.addChoice(getString(R.string.island_size_large), "large")
        ui.islandSizeChips.select(settings.islandSize)
        ui.islandSizeChips.setOnCheckedStateChangeListener { _, _ ->
            settings.islandSize = ui.islandSizeChips.selectedTag ?: "small"
        }
        ui.bubbleSwitch.isChecked = settings.showBubble
        ui.bubbleSwitch.setOnCheckedChangeListener { _, v -> settings.showBubble = v }
        ui.screenshotSwitch.isChecked = settings.allowScreenshots
        ui.screenshotSwitch.setOnCheckedChangeListener { _, v -> settings.allowScreenshots = v }

        ui.rerunSetup.setOnClickListener {
            startActivity(Intent(requireContext(), OnboardingActivity::class.java))
        }
        ui.confirmSensitiveSwitch.isChecked = settings.confirmSensitive
        ui.confirmSensitiveSwitch.setOnCheckedChangeListener { _, v -> settings.confirmSensitive = v }
        ui.clearCredentialsButton.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setMessage(R.string.confirm_clear_credentials)
                .setPositiveButton(R.string.delete) { _, _ ->
                    settings.clearAllCredentials()
                    refreshSecurity()
                    Toast.makeText(requireContext(), R.string.done, Toast.LENGTH_SHORT).show()
                }.setNegativeButton(R.string.cancel, null).show()
        }
        setupOrbCustomizer()

        // Assistant behaviour: AI mode, voice language, safety and memory switches, on-phone model status.
        runCatching {
            refreshers += AssistantSection.attach(requireContext(), settings, ui.sectionModels)
        }.onFailure { android.util.Log.e("Settings", "could not add the Assistant section", it) }
        return ui.root
    }

    /** Six clean sections, one visible at a time. */
    private fun setupSections() {
        val tabs = listOf(
            R.string.settings_profile to ui.sectionProfile,
            R.string.settings_voice to ui.sectionVoice,
            R.string.settings_orb to ui.sectionOrb,
            R.string.settings_island to ui.sectionIsland,
            R.string.settings_models to ui.sectionModels,
            R.string.settings_permissions to ui.sectionPermissions,
        )
        tabs.forEachIndexed { i, (label, _) -> ui.sectionTabs.addChoice(getString(label), i.toString()) }
        fun show(index: Int) {
            tabs.forEachIndexed { i, (_, container) -> container.visibility = if (i == index) View.VISIBLE else View.GONE }
            if (index == 2) refreshOrbPreview()
        }
        show(0)
        ui.sectionTabs.setOnCheckedStateChangeListener { _, _ ->
            show(ui.sectionTabs.selectedTag?.toIntOrNull() ?: 0)
        }
    }

    private val orbStateLabels = listOf(
        OrbState.IDLE to R.string.orb_state_idle,
        OrbState.LISTENING to R.string.orb_state_listening,
        OrbState.THINKING to R.string.orb_state_thinking,
        OrbState.WORKING to R.string.orb_state_working,
        OrbState.SPEAKING to R.string.orb_state_speaking,
    )
    private val orbStyleNames = listOf(
        OrbStyle.GLOW to R.string.orb_style_glow,
        OrbStyle.RINGS to R.string.orb_style_rings,
        OrbStyle.WAVEFORM to R.string.orb_style_waveform,
        OrbStyle.PARTICLES to R.string.orb_style_particles,
        OrbStyle.ARC to R.string.orb_style_arc,
    )
    private val orbColorNames = listOf(
        R.string.orb_color_cyan, R.string.orb_color_amber, R.string.orb_color_mint,
        R.string.orb_color_violet, R.string.orb_color_coral,
    )
    private var chosenOrbState = OrbState.LISTENING

    private fun setupOrbCustomizer() {
        ui.orbPreview.animate = true
        orbStyleNames.forEach { (style, label) -> ui.orbStyleChips.addChoice(getString(label), style.name) }
        OrbConfig.COLORS.forEachIndexed { i, c ->
            ui.orbColorChips.addView(com.google.android.material.chip.Chip(requireContext()).apply {
                text = "●"
                textSize = 20f
                setTextColor(Color.argb(255, Color.red(c), Color.green(c), Color.blue(c)))
                tag = i.toString()
                id = View.generateViewId()
                isCheckable = true
                isCheckedIconVisible = false
            })
        }
        orbStateLabels.forEach { (state, label) -> ui.orbStateChips.addChoice(getString(label), state.name) }
        orbStyleNames.forEach { (style, label) -> ui.orbStateStyleChips.addChoice(getString(label), style.name) }

        val initial = settings.activeOrb
        ui.orbStyleChips.select(initial.style.name)
        val colorIdx = OrbConfig.COLORS.indexOf(initial.colorArgb).takeIf { it >= 0 } ?: 0
        ui.orbColorChips.select(colorIdx.toString())
        ui.orbSize.value = initial.sizeDp.toFloat()
        ui.orbGlow.value = initial.glow
        ui.orbSpeed.value = initial.speed
        ui.orbStateChips.select(chosenOrbState.name)
        ui.orbStateStyleChips.select(initial.styleFor(chosenOrbState).name)
        ui.lowBatterySwitch.isChecked = settings.lowBatteryLightAnimation

        fun saveOrb(update: (OrbConfig) -> OrbConfig) {
            val next = update(settings.activeOrb).sanitized().copy(colorArgb = settings.activeProfile.colorArgb)
            settings.activeOrb = next
            refreshOrbPreview()
        }
        ui.orbStyleChips.setOnCheckedStateChangeListener { _, _ ->
            ui.orbStyleChips.selectedTag?.let { tag ->
                runCatching { OrbStyle.valueOf(tag) }.getOrNull()?.let { style -> saveOrb { it.copy(style = style) } }
            }
        }
        ui.orbColorChips.setOnCheckedStateChangeListener { _, _ ->
            val idx = ui.orbColorChips.selectedTag?.toIntOrNull() ?: return@setOnCheckedStateChangeListener
            val color = OrbConfig.COLORS.getOrElse(idx) { OrbConfig.DEFAULT_COLOR }
            settings.updateActiveProfile { it.copy(colorArgb = color, orb = it.orb.copy(colorArgb = color)) }
            refreshOrbPreview()
        }
        ui.orbSize.addOnChangeListener { _, v, _ -> saveOrb { it.copy(sizeDp = v.toInt()) } }
        ui.orbGlow.addOnChangeListener { _, v, _ -> saveOrb { it.copy(glow = v) } }
        ui.orbSpeed.addOnChangeListener { _, v, _ -> saveOrb { it.copy(speed = v) } }
        ui.orbStateChips.setOnCheckedStateChangeListener { _, _ ->
            chosenOrbState = runCatching { OrbState.valueOf(ui.orbStateChips.selectedTag ?: "") }.getOrDefault(OrbState.LISTENING)
            ui.orbStateStyleChips.select(settings.activeOrb.styleFor(chosenOrbState).name)
            refreshOrbPreview()
        }
        ui.orbStateStyleChips.setOnCheckedStateChangeListener { _, _ ->
            val style = runCatching { OrbStyle.valueOf(ui.orbStateStyleChips.selectedTag ?: "") }.getOrNull() ?: return@setOnCheckedStateChangeListener
            saveOrb { it.copy(stateStyles = it.stateStyles + (chosenOrbState to style)) }
        }
        ui.lowBatterySwitch.setOnCheckedChangeListener { _, v -> settings.lowBatteryLightAnimation = v }
        ui.orbResetButton.setOnClickListener {
            settings.activeOrb = OrbConfig.DEFAULT
            settings.updateActiveProfile { it.copy(colorArgb = OrbConfig.DEFAULT_COLOR) }
            ui.orbStyleChips.select(OrbStyle.GLOW.name)
            ui.orbColorChips.select("0")
            ui.orbSize.value = OrbConfig.DEFAULT.sizeDp.toFloat()
            ui.orbGlow.value = OrbConfig.DEFAULT.glow
            ui.orbSpeed.value = OrbConfig.DEFAULT.speed
            ui.orbStateStyleChips.select(OrbConfig.DEFAULT.styleFor(chosenOrbState).name)
            refreshOrbPreview()
        }
    }

    private fun refreshOrbPreview() {
        if (_ui == null) return
        val profile = settings.activeProfile
        val orb = settings.activeOrb.copy(colorArgb = profile.colorArgb)
        ui.activeProfileName.text = profile.name
        ui.activeProfileInfo.text = "${settings.wakePromptPhrase} · " +
            (com.jarvis.assistant.profile.ProfileStore.TONES.firstOrNull { it.first == profile.tone }?.second ?: profile.tone)
        ui.orbPreview.config = orb
        ui.orbPreview.orbState = chosenOrbState
        ui.orbPreview.level = null
        ui.orbPreviewLabel.text = "${getString(orbStyleNames.first { it.first == orb.style }.second)} · " +
            getString(orbColorNames.getOrElse(OrbConfig.COLORS.indexOf(orb.colorArgb).takeIf { it >= 0 } ?: 0) { R.string.orb_color_cyan })
        ui.orbSizeLabel.text = getString(R.string.orb_size, orb.sizeDp)
        ui.orbGlowLabel.text = getString(R.string.orb_glow, (orb.glow * 100).toInt())
        ui.orbSpeedLabel.text = getString(R.string.orb_speed, orb.speed)
        val size = (orb.sizeDp * resources.displayMetrics.density).toInt().coerceAtMost((220 * resources.displayMetrics.density).toInt())
        ui.orbPreview.layoutParams = ui.orbPreview.layoutParams.apply { width = size; height = size }
    }

    private fun editWakePhrase() {
        val field = EditText(requireContext()).apply {
            setSingleLine()
            hint = "Hey Computer"
            setText(settings.customWakePhrase)
        }
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.custom_wake_title)
            .setMessage(R.string.custom_wake_message)
            .setView(field).setPositiveButton(R.string.save, null).setNegativeButton(R.string.cancel, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val phrase = WakePhrase.normalize(field.text.toString())
            if (phrase.isNotEmpty() && !WakePieces.check(requireContext(), phrase).ok) {
                field.error = getString(R.string.wake_unsupported)
                return@setOnClickListener
            }
            settings.customWakePhrase = phrase.takeUnless { it.equals(WakePhrase.DEFAULT, true) || it.equals("Jarvis", true) }.orEmpty()
            ui.customWake.text = getString(R.string.wake_phrase_value, settings.wakePromptPhrase)
            if (JarvisService.running) {
                requireContext().startService(Intent(requireContext(), JarvisService::class.java).setAction(JarvisService.ACTION_WAKE_SETTINGS))
            }
            dialog.dismiss()
        }
    }

    override fun onResume() {
        super.onResume()
        // so Preview responds quickly
        if (settings.voiceEngine == PiperTts.ENGINE) PiperTts.warmUp(requireContext(), settings.piperVoiceId)
        else Kokoro.warmUp(requireContext())
        Downloads.listen(onDownload)
        refreshers.forEach { it() }
        refreshPiperSection()
        refreshSecurity()
    }

    /** Honest Security Center status: Keystore protection, permissions and screen-capture disclosure. */
    private fun refreshSecurity() {
        if (_ui == null) return
        val ctx = requireContext()
        val secrets = com.jarvis.assistant.security.SecretStore
        val count = secrets.encryptedCount(ctx)
        val legacy = secrets.legacyPlaintextCount(ctx)
        ui.securityStatus.text = when {
            !secrets.available(ctx) -> getString(R.string.credentials_unavailable)
            count == 0 && legacy == 0 -> getString(R.string.credentials_protected, 0)
            else -> getString(R.string.credentials_protected, count) +
                if (legacy > 0) "\n" + getString(R.string.credentials_plaintext, legacy) else ""
        }
        ui.securityStatus.setTextColor(ctx.color(if (secrets.available(ctx) && legacy == 0) R.color.ok else R.color.warn))
        ui.securityDetails.text = getString(
            R.string.security_perms,
            getString(if (Setup.isDone(ctx, Setup.Item.MICROPHONE)) R.string.security_granted else R.string.security_denied),
            getString(if (Setup.isDone(ctx, Setup.Item.PHONE_CONTROL)) R.string.security_on else R.string.security_off),
            getString(if (Setup.isDone(ctx, Setup.Item.NOTIFICATIONS)) R.string.security_on else R.string.security_off),
            getString(if (settings.allowScreenshots) R.string.security_on else R.string.security_off),
        )
        ui.confirmSensitiveSwitch.isChecked = settings.confirmSensitive
    }

    override fun onPause() {
        super.onPause()
        Downloads.unlisten(onDownload)
        if (_ui == null) return
        if (settings.voiceEngine == "kokoro") Kokoro.prerender(requireContext(), settings.kokoroSpeaker, settings.voiceSpeed)
        saveCloudFields()
        settings.personalNotes = ui.notes.text.toString()
        settings.appTips = ui.appTips.text.toString()
        settings.maxSteps = ui.maxSteps.text.toString().toIntOrNull()?.coerceIn(5, 200) ?: 40
    }

    override fun onDestroyView() {
        super.onDestroyView()
        preview?.stop()
        preview = null
        refreshers.clear()
        _ui = null
    }

    /** The cloud voice whose settings are in the fields right now, if any. */
    private var shownCloud: String? = null

    private fun showVoiceSection() {
        val engine = settings.voiceEngine
        ui.kokoroSection.visibility = if (engine == "kokoro") View.VISIBLE else View.GONE
        ui.piperSection.visibility = if (engine == PiperTts.ENGINE) View.VISIBLE else View.GONE
        if (engine == PiperTts.ENGINE) refreshPiperSection()
        val preset = CLOUD_VOICES.firstOrNull { it.id == engine }
        ui.cloudSection.visibility = if (preset != null) View.VISIBLE else View.GONE
        ui.voiceError.visibility = View.GONE
        shownCloud = preset?.id
        if (preset == null) return
        val config = settings.cloudVoice(preset.id)
        ui.cloudHint.setText(preset.keyHint)
        ui.cloudKeyLayout.hint = getString(if (preset.needsKey) R.string.api_key else R.string.api_key_optional)
        ui.cloudVoice.setText(config.voice)
        ui.cloudVoiceHint.setText(preset.voiceHint)
        ui.cloudModel.setText(config.model)
        ui.cloudUrl.setText(config.baseUrl)
        ui.cloudKey.setText(config.apiKey)
        ui.cloudUrlLayout.visibility = if (preset.editableUrl) View.VISIBLE else View.GONE
    }

    private fun saveCloudFields() {
        val id = shownCloud ?: return
        val ui = _ui ?: return
        val preset = CLOUD_VOICES.first { it.id == id }
        settings.saveCloudVoice(CloudVoiceConfig(
            id = id,
            apiKey = ui.cloudKey.text.toString(),
            model = ui.cloudModel.text.toString().ifBlank { preset.defaultModel },
            voice = ui.cloudVoice.text.toString(),
            baseUrl = if (preset.editableUrl) ui.cloudUrl.text.toString().ifBlank { preset.defaultBaseUrl } else preset.defaultBaseUrl,
        ))
    }

    private fun speedText(v: Float) = getString(R.string.voice_speed, v)

    private fun refreshPiperSection() {
        val ctx = context ?: return
        val ui = _ui ?: return
        val voice = PIPER_HINDI_VOICES.first { it.id == settings.piperVoiceId }
        val downloading = piperDownload
        val installed = PiperTts.isInstalled(ctx, voice.id) && downloading?.first != voice.id
        when {
            downloading != null && downloading.first == voice.id -> {
                val text = getString(R.string.piper_downloading, voice.name, downloading.second)
                ui.piperStatus.text = text
                ui.piperDownloadButton.visibility = View.VISIBLE
                ui.piperDownloadButton.isEnabled = false
                ui.piperDownloadButton.text = text
            }
            installed -> {
                ui.piperStatus.text = getString(R.string.piper_installed, voice.name)
                ui.piperDownloadButton.visibility = View.GONE
            }
            else -> {
                ui.piperStatus.text = piperError ?: getString(R.string.piper_not_installed, voice.name, voice.sizeLabel)
                ui.piperDownloadButton.visibility = View.VISIBLE
                ui.piperDownloadButton.isEnabled = true
                ui.piperDownloadButton.text = getString(R.string.piper_download, voice.sizeLabel)
            }
        }
    }

    private fun downloadPiperVoice() {
        val ctx = context?.applicationContext ?: return
        val voice = PIPER_HINDI_VOICES.first { it.id == settings.piperVoiceId }
        if (piperDownload != null || PiperTts.isInstalled(ctx, voice.id)) return
        piperError = null
        piperDownload = voice.id to 0
        refreshPiperSection()
        Thread({
            var error: String? = null
            try {
                ModelDownloader.downloadPiper(ctx, voice) { p ->
                    main.post {
                        if (piperDownload?.first == voice.id) piperDownload = voice.id to p
                        if (_ui != null) refreshPiperSection()
                    }
                }
            } catch (e: Throwable) {
                error = ctx.getString(R.string.download_failed, e.message ?: e.javaClass.simpleName)
            }
            main.post {
                piperDownload = null
                piperError = error
                if (error == null && settings.piperVoiceId == voice.id) PiperTts.warmUp(ctx, voice.id)
                if (_ui != null) {
                    refreshPiperSection()
                    Toast.makeText(ctx, error ?: ctx.getString(R.string.item_installed, voice.name), Toast.LENGTH_SHORT).show()
                }
            }
        }, "piper-download").apply { isDaemon = true }.start()
    }

    private fun previewVoice() {
        saveCloudFields()
        val cloud = CLOUD_VOICES.firstOrNull { it.id == settings.voiceEngine }
        if (cloud != null && cloud.needsKey && settings.cloudVoice(cloud.id).apiKey.isBlank()) {
            Toast.makeText(requireContext(), getString(R.string.add_key_first, cloud.name), Toast.LENGTH_SHORT).show()
            return
        }
        val piper = settings.voiceEngine == PiperTts.ENGINE
        if (piper && !PiperTts.isInstalled(requireContext(), settings.piperVoiceId)) {
            Toast.makeText(requireContext(), getString(R.string.piper_not_downloaded), Toast.LENGTH_SHORT).show()
            return
        }
        if (settings.voiceEngine == "kokoro" && !Kokoro.isInstalled(requireContext())) {
            Toast.makeText(requireContext(), getString(R.string.kokoro_not_downloaded), Toast.LENGTH_SHORT).show()
        }
        val voice = when {
            cloud != null -> "${cloud.name}"
            piper -> PIPER_HINDI_VOICES.first { it.id == settings.piperVoiceId }.name
            else -> KOKORO_VOICES.firstOrNull { it.sid == settings.kokoroSpeaker }?.name ?: "Jarvis"
        }
        ui.previewButton.isEnabled = false
        ui.previewButton.text = getString(R.string.speaking_ellipsis)
        val speaker = preview ?: Speaker(requireContext()).also { preview = it }
        val sample = if (piper) getString(R.string.piper_preview_text)
            else "Good evening. This is the $voice voice. All systems are online and ready when you are."
        speaker.speak(sample) {
            _ui?.let {
                it.previewButton.isEnabled = true
                it.previewButton.setText(R.string.preview_voice)
                // If the voice had a problem, say so here rather than failing silently.
                val error = speaker.lastError
                // A voice that can't keep up with its own speech has to pause; say why.
                val factor = Kokoro.realTimeFactor?.takeIf { cloud == null && error == null && settings.voiceEngine == "kokoro" && it > 1.1f }
                it.voiceError.visibility = if (error != null || factor != null) View.VISIBLE else View.GONE
                it.voiceError.text = when {
                    factor != null -> it.root.context.getString(R.string.kokoro_slow, factor)
                    cloud != null -> it.root.context.getString(R.string.played_backup, error)
                    else -> it.root.context.getString(R.string.kokoro_problem, error)
                }
            }
        }
    }
}
