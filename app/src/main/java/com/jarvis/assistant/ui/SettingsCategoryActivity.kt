package com.jarvis.assistant.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.jarvis.assistant.CLOUD_VOICES
import com.jarvis.assistant.CloudVoiceConfig
import com.jarvis.assistant.CrashReporter
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.KOKORO_VOICES
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.Endpoints
import com.jarvis.assistant.memory.MemoryActivity
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.voice.Kokoro
import com.jarvis.assistant.voice.Speaker
import com.jarvis.assistant.voice.WakePhrase

/**
 * Focused detail screen for each Settings Hub category so no screen is ever overcrowded.
 */
class SettingsCategoryActivity : AppCompatActivity() {
    private val category by lazy { intent.getStringExtra(EXTRA_CATEGORY) ?: CAT_ABOUT }
    private lateinit var settings: Settings
    private val refreshers = mutableListOf<() -> Unit>()
    private var preview: Speaker? = null
    private val onDownload: () -> Unit = { refreshers.forEach { it() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }
        scroll.addView(root)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = titleFor(category)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        when (category) {
            CAT_VOICE -> buildVoice(root)
            CAT_WAKE -> buildWake(root)
            CAT_AUTOMATION -> buildAutomation(root)
            CAT_BUBBLE -> buildBubble(root)
            CAT_ISLAND -> buildIsland(root)
            CAT_MEMORY -> buildMemory(root)
            CAT_NOTIFICATIONS -> buildNotifications(root)
            CAT_PERFORMANCE -> buildPerformance(root)
            CAT_APPEARANCE -> buildAppearance(root)
            else -> buildAbout(root)
        }

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        if (category == CAT_VOICE) Kokoro.warmUp(this)
        Downloads.listen(onDownload)
        refreshers.forEach { it() }
    }

    override fun onPause() {
        Downloads.unlisten(onDownload)
        super.onPause()
    }

    override fun onDestroy() {
        preview?.stop()
        preview = null
        refreshers.clear()
        super.onDestroy()
    }

    private fun buildVoice(root: LinearLayout) {
        root.addView(tonalButton("Open Voice Studio (Hindi & 17+ voices)").apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
            setOnClickListener { startActivity(Intent(context, VoiceStudioActivity::class.java)) }
        })
        val downloads = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        refreshers += Setup.bindRows(this, downloads, listOf(Setup.Item.VOICE))
        root.addView(downloads)

        val engineCard = card()
        val eb = body(engineCard)
        eb.addView(label("Voice Engine"))
        val engineChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            addChoice(getString(R.string.engine_kokoro), "kokoro")
            addChoice(getString(R.string.engine_system), "system")
            CLOUD_VOICES.forEach { addChoice(it.name, it.id) }
            select(settings.voiceEngine)
        }
        eb.addView(engineChips)

        val kokoroPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, 0) }
        kokoroPanel.addView(label(getString(R.string.kokoro_voice_tip)))
        val speakerChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            KOKORO_VOICES.forEach { addChoice("${it.name} · ${if (it.accent.startsWith("British")) "UK" else "US"}", it.sid.toString()) }
            select(settings.kokoroSpeaker.toString())
            setOnCheckedStateChangeListener { _, _ ->
                selectedTag?.toIntOrNull()?.let {
                    settings.kokoroSpeaker = it
                    Kokoro.prerender(this@SettingsCategoryActivity, it, settings.voiceSpeed)
                }
            }
        }
        kokoroPanel.addView(speakerChips)
        eb.addView(kokoroPanel)

        val cloudPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, 0) }
        val cloudHint = TextView(this).apply { textSize = 12f; setTextColor(color(R.color.text_dim)) }
        val cloudKey = EditText(this).apply { hint = getString(R.string.api_key); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val cloudVoice = EditText(this).apply { hint = "Voice ID / Name" }
        val cloudModel = EditText(this).apply { hint = getString(R.string.model) }
        val cloudUrl = EditText(this).apply { hint = getString(R.string.server_address) }
        var shownCloud: String? = null
        fun saveCloud() {
            val id = shownCloud ?: return
            val preset = CLOUD_VOICES.first { it.id == id }
            settings.saveCloudVoice(CloudVoiceConfig(
                id = id,
                apiKey = cloudKey.text.toString(),
                model = cloudModel.text.toString().ifBlank { preset.defaultModel },
                voice = cloudVoice.text.toString(),
                baseUrl = if (preset.editableUrl) cloudUrl.text.toString().ifBlank { preset.defaultBaseUrl } else preset.defaultBaseUrl,
            ))
        }
        var lastUrl = ""
        cloudUrl.doAfterTextChanged {
            val next = it.toString()
            if (!Endpoints.sameOrigin(lastUrl, next)) cloudKey.text?.clear()
            lastUrl = next
        }
        fun showEngine() {
            val engine = settings.voiceEngine
            kokoroPanel.visibility = if (engine == "kokoro") View.VISIBLE else View.GONE
            val preset = CLOUD_VOICES.firstOrNull { it.id == engine }
            cloudPanel.visibility = if (preset != null) View.VISIBLE else View.GONE
            shownCloud = preset?.id
            if (preset != null) {
                val cfg = settings.cloudVoice(preset.id)
                cloudHint.setText(preset.keyHint)
                cloudKey.setText(cfg.apiKey)
                cloudVoice.setText(cfg.voice)
                cloudModel.setText(cfg.model)
                lastUrl = cfg.baseUrl
                cloudUrl.setText(cfg.baseUrl)
                cloudUrl.visibility = if (preset.editableUrl) View.VISIBLE else View.GONE
            }
        }
        cloudPanel.addView(cloudHint)
        cloudPanel.addView(cloudKey)
        cloudPanel.addView(cloudVoice)
        cloudPanel.addView(cloudModel)
        cloudPanel.addView(cloudUrl)
        cloudPanel.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.save)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { saveCloud(); Toast.makeText(context, R.string.done, Toast.LENGTH_SHORT).show() }
        })
        eb.addView(cloudPanel)
        engineChips.setOnCheckedStateChangeListener { _, _ ->
            saveCloud()
            settings.voiceEngine = engineChips.selectedTag ?: "kokoro"
            showEngine()
        }
        showEngine()

        // Speed slider
        val speedLabel = label(getString(R.string.voice_speed, settings.voiceSpeed))
        speedLabel.setPadding(0, dp(12), 0, 0)
        eb.addView(speedLabel)
        eb.addView(Slider(this).apply {
            valueFrom = 0.7f
            valueTo = 1.5f
            stepSize = 0.05f
            value = settings.voiceSpeed.coerceIn(0.7f, 1.5f)
            addOnChangeListener { _, v, _ ->
                settings.voiceSpeed = v
                speedLabel.text = getString(R.string.voice_speed, v)
            }
        })
        val previewBtn = tonalButton(getString(R.string.preview_voice)).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
            setOnClickListener {
                saveCloud()
                isEnabled = false
                text = getString(R.string.speaking_ellipsis)
                val speaker = preview ?: Speaker(this@SettingsCategoryActivity).also { preview = it }
                speaker.speak("Good evening. All systems are online and ready when you are.") {
                    runOnUiThread {
                        isEnabled = true
                        text = getString(R.string.preview_voice)
                    }
                }
            }
        }
        eb.addView(previewBtn)
        eb.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.custom_voice_api_title)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { startActivity(Intent(context, CustomVoiceApiActivity::class.java)) }
        })
        root.addView(engineCard)

        // Language & Conversation
        val langCard = card()
        val lb = body(langCard)
        lb.addView(label(getString(R.string.voice_command_language)))
        val langHint = TextView(this).apply { textSize = 12f; setTextColor(color(R.color.text_dim)); setPadding(0, dp(6), 0, dp(6)) }
        val langChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            addChoice(getString(R.string.lang_en), "en")
            addChoice(getString(R.string.lang_hi), "hi")
            select(settings.speechLanguage)
            setOnCheckedStateChangeListener { _, _ ->
                val lang = selectedTag ?: "en"
                settings.speechLanguage = lang
                langHint.setText(if (lang == "hi") R.string.lang_hi_hint else R.string.lang_en_hint)
            }
        }
        langHint.setText(if (settings.speechLanguage == "hi") R.string.lang_hi_hint else R.string.lang_en_hint)
        lb.addView(langChips)
        lb.addView(langHint)
        lb.addView(toggle(getString(R.string.interrupt_by_talking), settings.interruptByTalking) { settings.interruptByTalking = it })
        lb.addView(toggle(getString(R.string.keep_listening), settings.followUp) { settings.followUp = it })
        root.addView(langCard)
    }

    private fun buildWake(root: LinearLayout) {
        val dl = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        refreshers += Setup.bindRows(this, dl, listOf(Setup.Item.WAKE_WORD, Setup.Item.SPEECH))
        root.addView(dl)

        val c = card()
        val b = body(c)
        b.addView(toggle(getString(R.string.listen_wake_word), settings.wakeWordEnabled) { settings.wakeWordEnabled = it })
        b.addView(toggle(getString(R.string.start_on_boot), settings.startOnBoot) { settings.startOnBoot = it })
        val phraseBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.wake_phrase_value, settings.wakePromptPhrase)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener {
                val field = EditText(context).apply { setSingleLine(); hint = "Hey Computer"; setText(settings.customWakePhrase) }
                val dlg = MaterialAlertDialogBuilder(context)
                    .setTitle(R.string.custom_wake_title)
                    .setMessage(R.string.custom_wake_message)
                    .setView(field)
                    .setPositiveButton(R.string.save, null)
                    .setNegativeButton(R.string.cancel, null)
                    .show()
                dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val phrase = WakePhrase.normalize(field.text.toString())
                    if (phrase.isNotEmpty() && !WakePhrase.isValid(phrase)) {
                        field.error = getString(R.string.wake_phrase_invalid)
                        return@setOnClickListener
                    }
                    settings.customWakePhrase = phrase.takeUnless { it.equals(WakePhrase.DEFAULT, true) || it.equals("Jarvis", true) }.orEmpty()
                    text = getString(R.string.wake_phrase_value, settings.wakePromptPhrase)
                    if (JarvisService.running) startService(Intent(context, JarvisService::class.java).setAction(JarvisService.ACTION_WAKE_SETTINGS))
                    dlg.dismiss()
                }
            }
        }
        b.addView(phraseBtn)
        root.addView(c)
    }

    private fun buildAutomation(root: LinearLayout) {
        val perms = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        refreshers += Setup.bindRows(this, perms, listOf(Setup.Item.PHONE_CONTROL, Setup.Item.MICROPHONE))
        root.addView(perms)

        val c = card()
        val b = body(c)
        b.addView(toggle(getString(R.string.confirm_sensitive), settings.confirmSensitive) { settings.confirmSensitive = it })
        b.addView(toggle(getString(R.string.allow_screenshots), settings.allowScreenshots) { settings.allowScreenshots = it })
        b.addView(label(getString(R.string.max_steps)))
        val maxField = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(settings.maxSteps.toString())
            doAfterTextChanged { settings.maxSteps = it.toString().toIntOrNull()?.coerceIn(5, 200) ?: 40 }
        }
        b.addView(maxField)
        b.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.routines)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener { startActivity(Intent(context, RoutinesActivity::class.java)) }
        })
        root.addView(c)
    }

    private fun buildBubble(root: LinearLayout) {
        val c = card()
        val b = body(c)
        b.addView(toggle("Show floating Orb", settings.showBubble) {
            settings.showBubble = it
            com.jarvis.assistant.accessibility.JarvisAccessibilityService.instance?.bubble?.refresh()
        })
        b.addView(hint(getString(R.string.show_bubble)))

        val sizeLabel = label("Floating Orb size · ${settings.bubbleSizeDp} dp")
        b.addView(sizeLabel)
        b.addView(android.widget.SeekBar(this).apply {
            max = 44
            progress = (settings.bubbleSizeDp - 44).coerceIn(0, 44)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                    val dpVal = 44 + progress
                    sizeLabel.text = "Floating Orb size · $dpVal dp"
                    if (fromUser) {
                        settings.bubbleSizeDp = dpVal
                        com.jarvis.assistant.accessibility.JarvisAccessibilityService.instance?.bubble?.refresh()
                    }
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            })
        })

        val alphaLabel = label("Resting opacity · ${(settings.bubbleAlpha * 100).toInt()}%")
        b.addView(alphaLabel)
        b.addView(android.widget.SeekBar(this).apply {
            max = 75
            progress = ((settings.bubbleAlpha - 0.25f) * 100f).toInt().coerceIn(0, 75)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                    val a = 0.25f + progress / 100f
                    alphaLabel.text = "Resting opacity · ${(a * 100).toInt()}%"
                    if (fromUser) {
                        settings.bubbleAlpha = a
                        com.jarvis.assistant.accessibility.JarvisAccessibilityService.instance?.bubble?.refresh()
                    }
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            })
        })

        b.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.orb_studio_title)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener { startActivity(Intent(context, OrbStudioActivity::class.java)) }
        })
        root.addView(c)
    }

    private fun buildIsland(root: LinearLayout) {
        val c = card()
        val b = body(c)
        b.addView(toggle("Show task island", settings.showIsland) { settings.showIsland = it })
        b.addView(hint(getString(R.string.show_island)))
        root.addView(c)
    }

    private fun buildMemory(root: LinearLayout) {
        val c = card()
        val b = body(c)
        b.addView(toggle(getString(R.string.share_memory_cloud), settings.shareMemoryWithCloud) { settings.shareMemoryWithCloud = it })
        b.addView(toggle(getString(R.string.remember_tasks), settings.rememberTasks) { settings.rememberTasks = it })
        b.addView(label(getString(R.string.about_you_hint)))
        b.addView(EditText(this).apply {
            hint = getString(R.string.about_you_example)
            setText(settings.personalNotes)
            doAfterTextChanged { settings.personalNotes = it.toString() }
        })
        b.addView(label(getString(R.string.app_tips_hint)))
        b.addView(EditText(this).apply {
            hint = getString(R.string.app_tips_example)
            setText(settings.appTips)
            doAfterTextChanged { settings.appTips = it.toString() }
        })
        b.addView(tonalButton(getString(R.string.memories)).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener { startActivity(Intent(context, MemoryActivity::class.java)) }
        })
        root.addView(c)
    }

    private fun buildNotifications(root: LinearLayout) {
        val c = card()
        val b = body(c)
        b.addView(hint("Jarvis uses a quiet persistent notification while listening so you can pause, stop tasks, toggle the island, or turn Jarvis off at any time."))
        b.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.open_notif_settings)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener {
                val target = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                runCatching { startActivity(target) }.onFailure {
                    runCatching {
                        startActivity(
                            Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:$packageName")
                            )
                        )
                    }
                }
            }
        })
        root.addView(c)
    }

    private fun buildPerformance(root: LinearLayout) {
        val perms = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        refreshers += Setup.bindRows(this, perms, listOf(Setup.Item.BACKGROUND))
        root.addView(perms)

        val c = card()
        val b = body(c)
        b.addView(toggle(getString(R.string.low_power_mode), settings.lowPowerMode) { settings.lowPowerMode = it })
        b.addView(hint(getString(R.string.low_power_mode_hint)))
        b.addView(toggle(getString(R.string.stream_replies_label), settings.streamReplies) { settings.streamReplies = it })
        b.addView(hint(getString(R.string.stream_replies_hint)))
        b.addView(toggle(getString(R.string.use_embedded_model), settings.embeddedRuntimeEnabled) { settings.embeddedRuntimeEnabled = it })
        b.addView(toggle(getString(R.string.autostart_local_model), settings.localServerAutoStart) { settings.localServerAutoStart = it })
        b.addView(toggle(getString(R.string.allow_mobile_data_download), settings.downloadModelOnMobile) { settings.downloadModelOnMobile = it })
        b.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.perf_center_title)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener { startActivity(Intent(context, PerformanceCenterActivity::class.java)) }
        })
        root.addView(c)
    }

    private fun buildAppearance(root: LinearLayout) {
        val c = card()
        val b = body(c)
        b.addView(label("Theme"))
        b.addView(ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            addChoice(getString(R.string.theme_dark), "dark")
            addChoice(getString(R.string.theme_light), "light")
            addChoice(getString(R.string.theme_system), "system")
            select(settings.themeMode)
            setOnCheckedStateChangeListener { _, _ ->
                val mode = selectedTag ?: "dark"
                if (mode != settings.themeMode) {
                    settings.themeMode = mode
                    JarvisApp.applyTheme(mode)
                }
            }
        })
        b.addView(hint("Default is super-black (#050505) with graphite cards (#111111) and silver accents. Light theme uses soft stone and obsidian."))
        root.addView(c)
    }

    private fun buildAbout(root: LinearLayout) {
        val (version, versionCode) = com.jarvis.assistant.update.GitHubReleaseChecker.installedVersion(this)
        val c = card()
        val b = body(c)
        b.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.jarvis_brand_logo)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.splash_logo_desc)
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(112)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            }
        })
        b.addView(TextView(this).apply {
            text = "Jarvis v$version ($versionCode)"
            typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(color(R.color.text))
        })
        b.addView(TextView(this).apply {
            text = getString(R.string.splash_tagline)
            typeface = ResourcesCompat.getFont(context, R.font.jetbrains_mono)
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(color(R.color.accent_silver))
            setPadding(0, dp(4), 0, dp(10))
        })
        b.addView(hint(getString(R.string.about_v4_summary, packageName)))
        b.addView(tonalButton(getString(R.string.updates_check_btn)).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
            setOnClickListener { startActivity(Intent(context, UpdateActivity::class.java)) }
        })
        CrashReporter.pending(this)?.let { report ->
            b.addView(tonalButton(getString(R.string.crash_share)).apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
                setOnClickListener {
                    startActivity(Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, "Jarvis crash report")
                            .putExtra(Intent.EXTRA_TEXT, report),
                        getString(R.string.crash_share_title),
                    ))
                    CrashReporter.dismiss(context)
                }
            })
        }
        root.addView(c)

        // Grouped tools & setup card
        val toolsCard = card()
        val tb = body(toolsCard).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) }
        addGroupedRow(tb, getString(R.string.offline_center), true) {
            startActivity(Intent(this, OfflineActivity::class.java))
        }
        addGroupedRow(tb, getString(R.string.storage_manage_title), true) {
            startActivity(Intent(this, StorageDownloadsActivity::class.java))
        }
        addGroupedRow(tb, getString(R.string.rerun_setup), false) {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }
        root.addView(toolsCard)

        // Grouped legal & policies card
        val legalCard = card()
        val lb = body(legalCard).apply { setPadding(dp(16), dp(4), dp(16), dp(4)) }
        addGroupedRow(lb, getString(R.string.legal_privacy_title), true) {
            startActivity(LegalInfoActivity.intent(this, LegalInfoActivity.SECTION_PRIVACY))
        }
        addGroupedRow(lb, getString(R.string.legal_model_policy_title), true) {
            startActivity(LegalInfoActivity.intent(this, LegalInfoActivity.SECTION_MODEL_POLICY))
        }
        addGroupedRow(lb, getString(R.string.legal_terms_title), true) {
            startActivity(LegalInfoActivity.intent(this, LegalInfoActivity.SECTION_TERMS))
        }
        addGroupedRow(lb, getString(R.string.legal_licenses_title), true) {
            startActivity(LegalInfoActivity.intent(this, LegalInfoActivity.SECTION_LICENSES))
        }
        addGroupedRow(lb, getString(R.string.legal_permissions_title), true) {
            startActivity(LegalInfoActivity.intent(this, LegalInfoActivity.SECTION_PERMISSIONS))
        }
        addGroupedRow(lb, getString(R.string.legal_support_title), false) {
            startActivity(LegalInfoActivity.intent(this, LegalInfoActivity.SECTION_SUPPORT))
        }
        root.addView(legalCard)
    }

    private fun addGroupedRow(parent: LinearLayout, title: String, showDivider: Boolean, onClick: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(50)
            isClickable = true
            isFocusable = true
            val tv = android.util.TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                setBackgroundResource(tv.resourceId)
            }
            setPadding(dp(2), dp(12), dp(2), dp(12))
            setOnClickListener { onClick() }
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        row.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron)
            imageTintList = ColorStateList.valueOf(color(R.color.text_dim))
            contentDescription = null
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        })
        parent.addView(row)
        if (showDivider) {
            parent.addView(View(this).apply {
                setBackgroundColor(color(R.color.stroke))
                layoutParams = LinearLayout.LayoutParams(-1, 1)
            })
        }
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }

    private fun body(card: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        card.addView(this)
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
        textSize = 12f
        setTextColor(color(R.color.text_dim))
        setPadding(0, dp(8), 0, dp(4))
    }

    private fun hint(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setLineSpacing(dp(2).toFloat(), 1f)
        setTextColor(color(R.color.text_dim))
        setPadding(0, dp(2), 0, dp(6))
    }

    private fun toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = MaterialSwitch(this).apply {
        text = label
        isChecked = checked
        setTextColor(color(R.color.text))
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    private fun tonalButton(label: String) = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        minHeight = dp(48)
        cornerRadius = dp(12)
        strokeWidth = dp(1)
        strokeColor = ColorStateList.valueOf(color(R.color.stroke))
        backgroundTintList = ColorStateList.valueOf(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
    }

    private fun titleFor(cat: String) = getString(
        when (cat) {
            CAT_VOICE -> R.string.cat_voice
            CAT_WAKE -> R.string.cat_wake
            CAT_AUTOMATION -> R.string.cat_automation
            CAT_BUBBLE -> R.string.cat_bubble
            CAT_ISLAND -> R.string.cat_island
            CAT_MEMORY -> R.string.cat_memory
            CAT_NOTIFICATIONS -> R.string.cat_notifications
            CAT_PERFORMANCE -> R.string.cat_performance
            CAT_APPEARANCE -> R.string.cat_appearance
            else -> R.string.cat_about
        }
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)

    companion object {
        const val EXTRA_CATEGORY = "category"
        const val CAT_VOICE = "voice"
        const val CAT_WAKE = "wake"
        const val CAT_AUTOMATION = "automation"
        const val CAT_BUBBLE = "bubble"
        const val CAT_ISLAND = "island"
        const val CAT_MEMORY = "memory"
        const val CAT_NOTIFICATIONS = "notifications"
        const val CAT_PERFORMANCE = "performance"
        const val CAT_APPEARANCE = "appearance"
        const val CAT_ABOUT = "about"

        fun intent(context: Context, category: String): Intent =
            Intent(context, SettingsCategoryActivity::class.java).putExtra(EXTRA_CATEGORY, category)
    }
}
