package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.voice.PiperTts
import com.jarvis.assistant.voice.Speaker
import com.jarvis.assistant.voice.SpeakingMode
import com.jarvis.assistant.voice.VoiceCatalog
import com.jarvis.assistant.voice.VoiceDownloadManager
import com.jarvis.assistant.voice.VoiceEntry
import com.jarvis.assistant.voice.VoiceGender
import com.jarvis.assistant.voice.VoiceProviderManager
import com.jarvis.assistant.voice.VoiceStudioPrefs
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.util.Locale

/**
 * Professional Voice Studio integrating offline Sherpa-ONNX Hindi Piper voices,
 * Kokoro Neural English voices, cloud providers, and Android Device TTS.
 */
class VoiceStudioActivity : AppCompatActivity() {
    private enum class Tab(val label: String) {
        LIBRARY("Library"),
        MY_VOICES("My Voices"),
        DOWNLOADS("Downloads"),
        SETTINGS("Settings"),
    }

    private lateinit var studio: VoiceStudioPrefs
    private lateinit var speaker: Speaker
    private lateinit var tabBar: ChipGroup
    private lateinit var previewStatus: TextView
    private lateinit var previewInput: EditText
    private lateinit var previewVoiceLabel: TextView
    private lateinit var content: LinearLayout

    private var activeTab = Tab.LIBRARY
    private var query = ""
    private var langFilter = "All"
    private var genderFilter: VoiceGender? = null
    private var styleFilter = "All"
    private var recommendedOnly = false
    private var lastPreviewVoice: VoiceEntry = VoiceCatalog.defaultVoice()
    private var compareVoice: VoiceEntry? = null

    private val downloadListener: () -> Unit = {
        if (activeTab == Tab.LIBRARY || activeTab == Tab.DOWNLOADS || activeTab == Tab.MY_VOICES) renderTab()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        studio = VoiceStudioPrefs(this)
        speaker = Speaker(this)
        lastPreviewVoice = VoiceCatalog.findById(studio.defaultVoiceId) ?: VoiceCatalog.defaultVoice()

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        scroll.addView(root)

        // Header
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = "Voice Studio"
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        topBar.addView(outlinedBtn("Custom APIs") {
            startActivity(Intent(this, CustomVoiceApiActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
        })
        topBar.addView(TextView(this).apply {
            text = "HINDI · EN"
            typeface = mono
            textSize = 10f
            setTextColor(color(R.color.accent_silver))
            setBackgroundResource(R.drawable.bg_pill)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        })
        root.addView(topBar)

        // Always-accessible Preview Player Card (Test Before Download)
        root.addView(buildPreviewCard())

        // Studio Navigation Tabs
        tabBar = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            Tab.entries.forEach { addChoice(it.label, it.name) }
            select(activeTab.name)
            setOnCheckedStateChangeListener { _, _ ->
                activeTab = Tab.entries.firstOrNull { it.name == selectedTag } ?: Tab.LIBRARY
                renderTab()
            }
        }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(4), 0, dp(10))
            addView(tabBar)
        })

        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(content)

        setContentView(scroll)
        scroll.padForSystemBars()
        renderTab()
    }

    override fun onResume() {
        super.onResume()
        VoiceDownloadManager.listen(downloadListener)
        renderTab()
    }

    override fun onPause() {
        VoiceDownloadManager.unlisten(downloadListener)
        super.onPause()
    }

    override fun onDestroy() {
        speaker.shutdown()
        super.onDestroy()
    }

    private fun buildPreviewCard(): MaterialCardView {
        val c = card()
        val b = body(c)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val headRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        previewVoiceLabel = TextView(this).apply {
            text = "Preview: ${studio.customNameFor(lastPreviewVoice.id) ?: lastPreviewVoice.displayName}"
            typeface = display
            textSize = 13f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        headRow.addView(previewVoiceLabel)
        headRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = "HI"
            minWidth = dp(48)
            setTextColor(color(R.color.accent_silver))
            setOnClickListener { previewInput.setText(VoiceCatalog.SAMPLE_HINDI) }
        })
        headRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = "EN"
            minWidth = dp(48)
            setTextColor(color(R.color.accent_silver))
            setOnClickListener { previewInput.setText(VoiceCatalog.SAMPLE_ENGLISH) }
        })
        b.addView(headRow)

        previewInput = EditText(this).apply {
            setText(VoiceCatalog.SAMPLE_HINDI)
            hint = "Enter Hindi or English text to test…"
            minLines = 2
            maxLines = 3
            textSize = 13f
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_command)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        b.addView(previewInput, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        val activeEngine = Settings(this).voiceEngine
        val customDef = VoiceProviderManager.get(this).defaultProfile()
        val engineHonesty = when {
            activeEngine == "custom_profile" && customDef != null -> "ACTIVE ENGINE: Custom API (${customDef.name}) · Uses network"
            activeEngine == "kokoro" || activeEngine == "device" -> "ACTIVE ENGINE: ${activeEngine.uppercase()} · Offline (no cloud calls)"
            else -> "ACTIVE ENGINE: Cloud (${activeEngine.uppercase()}) · Falls back offline on failure"
        }
        b.addView(TextView(this).apply {
            text = engineHonesty
            typeface = mono
            textSize = 10f
            setTextColor(color(if (activeEngine == "kokoro" || activeEngine == "device") R.color.ok else R.color.accent_silver))
            setPadding(dp(2), dp(6), dp(2), 0)
        })
        previewStatus = TextView(this).apply {
            text = "Test any voice before downloading. Sample playback uses device TTS until a model is downloaded."
            typeface = mono
            textSize = 10f
            setTextColor(color(R.color.accent_silver))
            setPadding(dp(2), dp(4), dp(2), dp(8))
        }
        b.addView(previewStatus)

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(primaryBtn("Play") { playPreview(lastPreviewVoice) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) }
        })
        controls.addView(outlinedBtn("Stop") {
            speaker.stop()
            previewStatus.text = "Playback stopped."
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 0.8f).apply { marginStart = dp(4); marginEnd = dp(4) }
        })
        controls.addView(outlinedBtn("Compare") { pickCompareVoice() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        b.addView(controls)
        return c
    }

    private fun playPreview(entry: VoiceEntry) {
        lastPreviewVoice = entry
        val shown = studio.customNameFor(entry.id) ?: entry.displayName
        previewVoiceLabel.text = "Preview: $shown"
        previewStatus.text = "Loading preview for $shown…"
        speaker.previewVoice(
            entry = entry,
            rawText = previewInput.text.toString(),
            onStatus = { msg -> runOnUiThread { previewStatus.text = msg } },
            onDone = { runOnUiThread { previewStatus.text = "Finished · $shown (tap Play to replay)" } },
        )
    }

    private fun pickCompareVoice() {
        val options = VoiceCatalog.ALL_VOICES
        val labels = options.map { "${it.displayName} (${it.languageLabel})" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Compare with voice")
            .setItems(labels) { _, which ->
                val second = options[which]
                compareVoice = second
                playPreview(second)
            }
            .show()
    }

    private fun renderTab() {
        content.removeAllViews()
        when (activeTab) {
            Tab.LIBRARY -> renderLibrary()
            Tab.MY_VOICES -> renderMyVoices()
            Tab.DOWNLOADS -> renderDownloads()
            Tab.SETTINGS -> renderSettings()
        }
    }

    private fun renderLibrary() {
        // Search box
        val search = EditText(this).apply {
            hint = "Search voices by name, Hindi, UK, calm, news…"
            setSingleLine()
            setText(query)
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_command)
            textSize = 13f
            setPadding(dp(14), dp(11), dp(14), dp(11))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty()
                    renderVoiceCards()
                }
            })
        }
        content.addView(search, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        // Filters row: Language
        val langChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            listOf("All" to "All", "Hindi (IN)" to "hi-IN", "English (IN)" to "en-IN", "English (UK)" to "en-GB", "English (US)" to "en-US")
                .forEach { (l, tag) -> addChoice(l, tag) }
            select(langFilter)
            setOnCheckedStateChangeListener { _, _ ->
                langFilter = selectedTag ?: "All"
                renderVoiceCards()
            }
        }
        content.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(langChips) })

        // Filters row: Gender + Style
        val filterChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            addChoice("All genders", "ALL")
            addChoice("Male", "MALE")
            addChoice("Female", "FEMALE")
            addChoice("Recommended", "REC")
            select(when {
                recommendedOnly -> "REC"
                genderFilter == VoiceGender.MALE -> "MALE"
                genderFilter == VoiceGender.FEMALE -> "FEMALE"
                else -> "ALL"
            })
            setOnCheckedStateChangeListener { _, _ ->
                when (selectedTag) {
                    "MALE" -> { genderFilter = VoiceGender.MALE; recommendedOnly = false }
                    "FEMALE" -> { genderFilter = VoiceGender.FEMALE; recommendedOnly = false }
                    "REC" -> { genderFilter = null; recommendedOnly = true }
                    else -> { genderFilter = null; recommendedOnly = false }
                }
                renderVoiceCards()
            }
        }
        content.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(filterChips) })

        val styleChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            listOf("All", "Command", "Authority", "Professional", "Conversational", "Calm", "News", "Narrator", "Friendly")
                .forEach { addChoice(it, it) }
            select(styleFilter)
            setOnCheckedStateChangeListener { _, _ ->
                styleFilter = selectedTag ?: "All"
                renderVoiceCards()
            }
        }
        content.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(styleChips) })

        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = "voice_list" }
        content.addView(listBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        renderVoiceCards()
    }

    private fun renderVoiceCards() {
        val listBox = content.findViewWithTag<LinearLayout>("voice_list") ?: return
        listBox.removeAllViews()
        val matches = VoiceCatalog.filter(query, langFilter, genderFilter, styleFilter, recommendedOnly)
        if (matches.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "No voices match those filters."
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(color(R.color.text_dim))
                setPadding(dp(12), dp(28), dp(12), dp(24))
            })
            return
        }
        matches.forEach { listBox.addView(buildVoiceCard(it)) }
    }

    private fun buildVoiceCard(entry: VoiceEntry): MaterialCardView {
        val c = card()
        val b = body(c)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        val isDefault = studio.defaultVoiceId == entry.id
        val isBackup = studio.backupVoiceId == entry.id
        val installed = !entry.isDownloadable || PiperTts.isInstalled(this, entry.modelId)
        val job = VoiceDownloadManager.state(entry.modelId)
        val customName = studio.customNameFor(entry.id)

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = customName ?: entry.displayName
            typeface = display
            textSize = 15f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        val badgeText = when {
            isDefault -> "DEFAULT"
            isBackup -> "BACKUP"
            entry.isCloud -> "CLOUD"
            installed -> "OFFLINE"
            else -> "${entry.estimatedSizeMb} MB"
        }
        head.addView(TextView(this).apply {
            text = badgeText
            typeface = mono
            textSize = 10f
            setTextColor(color(if (isDefault || installed) R.color.ok else R.color.accent_silver))
            setBackgroundResource(R.drawable.bg_pill)
            setPadding(dp(8), dp(4), dp(8), dp(4))
        })
        b.addView(head)

        b.addView(TextView(this).apply {
            text = "${entry.styleTitle} · ${entry.gender.label} · ${entry.languageLabel} (${entry.accent}) · ${entry.engine.label}"
            typeface = mono
            textSize = 10f
            setTextColor(color(R.color.accent_silver))
            setPadding(0, dp(4), 0, dp(4))
        })
        b.addView(TextView(this).apply {
            text = entry.description
            textSize = 12f
            setTextColor(color(R.color.text_dim))
        })
        b.addView(TextView(this).apply {
            text = entry.compatibilityNote
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(3), 0, dp(8))
        })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(outlinedBtn("Preview") { playPreview(entry) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) }
        })

        if (entry.isDownloadable && !installed) {
            val dlLabel = when (job?.status) {
                VoiceDownloadManager.Status.DOWNLOADING -> "${job.progressPct}%"
                VoiceDownloadManager.Status.UNPACKING -> "Unpacking…"
                VoiceDownloadManager.Status.PAUSED -> "Resume"
                else -> "Download"
            }
            actions.addView(primaryBtn(dlLabel) {
                when (job?.status) {
                    VoiceDownloadManager.Status.DOWNLOADING -> {
                        activeTab = Tab.DOWNLOADS
                        tabBar.select(Tab.DOWNLOADS.name)
                        renderTab()
                    }
                    else -> {
                        VoiceDownloadManager.start(this@VoiceStudioActivity, entry)
                        Toast.makeText(this@VoiceStudioActivity, "Downloading ${entry.displayName} (${entry.estimatedSizeMb} MB)", Toast.LENGTH_SHORT).show()
                    }
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4); marginEnd = dp(4) }
            })
        }

        actions.addView(outlinedBtn(if (isDefault) "Active" else "Set default") {
            studio.defaultVoiceId = entry.id
            Toast.makeText(this@VoiceStudioActivity, "Default voice set to ${customName ?: entry.displayName}", Toast.LENGTH_SHORT).show()
            renderTab()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        b.addView(actions)

        if (!isBackup && !isDefault) {
            b.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = "Set as backup voice"
                isAllCaps = false
                setTextColor(color(R.color.accent_silver))
                setOnClickListener {
                    studio.backupVoiceId = entry.id
                    Toast.makeText(context, "Backup voice set", Toast.LENGTH_SHORT).show()
                    renderTab()
                }
            })
        }
        return c
    }

    private fun renderMyVoices() {
        val downloadable = VoiceCatalog.downloadableModels()
        val totalBytes = downloadable.sumOf { PiperTts.storageBytes(this, it.modelId) }
        val freeMb = VoiceDownloadManager.availableStorageBytes(this) / (1024L * 1024L)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        content.addView(TextView(this).apply {
            text = String.format(Locale.US, "Voice storage used: %.1f MB · Free space: %d MB", totalBytes / (1024.0 * 1024.0), freeMb)
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
            setPadding(dp(4), 0, dp(4), dp(10))
        })

        val installed = VoiceCatalog.ALL_VOICES.filter { !it.isDownloadable || PiperTts.isInstalled(this, it.modelId) }
        installed.forEach { entry ->
            val c = card()
            val b = body(c)
            val customName = studio.customNameFor(entry.id)
            b.addView(TextView(this).apply {
                text = (customName ?: entry.displayName) + if (studio.defaultVoiceId == entry.id) "  ★ Default" else if (studio.backupVoiceId == entry.id) "  · Backup" else ""
                typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            val sizeText = if (entry.isDownloadable) String.format(Locale.US, "%.1f MB on device", PiperTts.storageBytes(this, entry.modelId) / (1024.0 * 1024.0)) else entry.engine.label
            b.addView(TextView(this).apply {
                text = "${entry.languageLabel} · $sizeText"
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(3), 0, dp(8))
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(outlinedBtn("Play") { playPreview(entry) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) } })
            row.addView(outlinedBtn("Rename") { renameDialog(entry) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4); marginEnd = dp(4) } })
            if (entry.isDownloadable) {
                row.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                    text = "Delete"
                    setTextColor(color(R.color.danger))
                    setOnClickListener { confirmDeleteModel(entry) }
                })
            }
            b.addView(row)
            content.addView(c)
        }
    }

    private fun renderDownloads() {
        val jobs = VoiceDownloadManager.allJobs()
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        if (jobs.isNotEmpty()) {
            content.addView(sectionLabel("ACTIVE & RECENT DOWNLOADS"))
            jobs.forEach { job ->
                val c = card()
                val b = body(c)
                b.addView(TextView(this).apply {
                    text = job.displayName
                    typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
                    textSize = 14f
                    setTextColor(color(R.color.text))
                })
                val speedMb = job.speedBytesPerSec / (1024.0 * 1024.0)
                val remMb = job.remainingBytes / (1024.0 * 1024.0)
                val detail = when (job.status) {
                    VoiceDownloadManager.Status.DOWNLOADING -> String.format(Locale.US, "%d%% · %.2f MB/s · %.1f MB left", job.progressPct, speedMb, remMb)
                    VoiceDownloadManager.Status.PAUSED -> "Paused at ${job.progressPct}% · tap Resume"
                    VoiceDownloadManager.Status.UNPACKING -> "Unpacking & verifying model…"
                    VoiceDownloadManager.Status.VERIFIED -> "✓ Downloaded & verified for offline use"
                    VoiceDownloadManager.Status.FAILED -> "Failed: ${job.error ?: "Error"}"
                    VoiceDownloadManager.Status.CANCELLED -> "Cancelled"
                    else -> "Idle"
                }
                b.addView(TextView(this).apply {
                    text = detail
                    typeface = mono
                    textSize = 10f
                    setTextColor(color(if (job.status == VoiceDownloadManager.Status.VERIFIED) R.color.ok else R.color.accent_silver))
                    setPadding(0, dp(4), 0, dp(6))
                })
                b.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = job.progressPct
                    layoutParams = LinearLayout.LayoutParams(-1, dp(6)).apply { bottomMargin = dp(8) }
                })
                val entry = VoiceCatalog.downloadableModels().firstOrNull { it.modelId == job.modelId }
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                if (job.status == VoiceDownloadManager.Status.DOWNLOADING) {
                    row.addView(outlinedBtn("Pause") { VoiceDownloadManager.pause(job.modelId) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) } })
                    row.addView(outlinedBtn("Cancel") { VoiceDownloadManager.cancel(this@VoiceStudioActivity, job.modelId) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) } })
                } else if (entry != null && (job.status == VoiceDownloadManager.Status.PAUSED || job.status == VoiceDownloadManager.Status.FAILED || job.status == VoiceDownloadManager.Status.CANCELLED)) {
                    row.addView(primaryBtn(if (job.status == VoiceDownloadManager.Status.PAUSED) "Resume" else "Retry") {
                        VoiceDownloadManager.start(this@VoiceStudioActivity, entry)
                    }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
                }
                b.addView(row)
                content.addView(c)
            }
        }

        content.addView(sectionLabel("AVAILABLE OFFLINE MODELS"))
        VoiceCatalog.downloadableModels().forEach { model ->
            val installed = PiperTts.isInstalled(this, model.modelId)
            val c = card()
            val b = body(c)
            b.addView(TextView(this).apply {
                text = "${model.displayName} (${model.estimatedSizeMb} MB)"
                typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            b.addView(TextView(this).apply {
                text = "${model.engine.label} · ${model.languageLabel}"
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(2), 0, dp(8))
            })
            val btn = if (installed) outlinedBtn("Re-download") { VoiceDownloadManager.start(this, model) }
            else primaryBtn("Download (${model.estimatedSizeMb} MB)") { VoiceDownloadManager.start(this, model) }
            b.addView(btn)
            content.addView(c)
        }
    }

    private fun renderSettings() {
        val active = VoiceCatalog.findById(studio.defaultVoiceId) ?: VoiceCatalog.defaultVoice()
        val backup = VoiceCatalog.findById(studio.backupVoiceId)

        val c = card()
        val b = body(c)
        b.addView(sectionLabel("ACTIVE VOICE & BACKUP"))
        b.addView(TextView(this).apply {
            text = "Default: ${active.displayName}\nBackup: ${backup?.displayName ?: "Device TTS"}"
            textSize = 13f
            setTextColor(color(R.color.text))
            setPadding(0, 0, 0, dp(8))
        })

        b.addView(sectionLabel("SPEAKING MODE"))
        val modeChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            SpeakingMode.entries.forEach { addChoice(it.label, it.id) }
            select(studio.speakingMode.id)
            setOnCheckedStateChangeListener { _, _ ->
                studio.speakingMode = SpeakingMode.fromId(selectedTag)
            }
        }
        b.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(modeChips) })

        // Speed
        val speedLbl = sectionLabel(String.format(Locale.US, "SPEAKING SPEED · %.2f×", studio.speed))
        b.addView(speedLbl)
        b.addView(Slider(this).apply {
            valueFrom = 0.65f; valueTo = 1.6f; stepSize = 0.05f; value = studio.speed
            addOnChangeListener { _, v, _ ->
                studio.speed = v
                speedLbl.text = String.format(Locale.US, "SPEAKING SPEED · %.2f×", v)
            }
        })

        // Pitch (shown only when supported by the active voice engine)
        if (active.supportsPitch) {
            val pitchLbl = sectionLabel(String.format(Locale.US, "PITCH · %.2f×", studio.pitch))
            b.addView(pitchLbl)
            b.addView(Slider(this).apply {
                valueFrom = 0.75f; valueTo = 1.25f; stepSize = 0.02f; value = studio.pitch
                addOnChangeListener { _, v, _ ->
                    studio.pitch = v
                    pitchLbl.text = String.format(Locale.US, "PITCH · %.2f×", v)
                }
            })
        }

        // Volume
        val volLbl = sectionLabel("VOLUME · ${(studio.volume * 100).toInt()}%")
        b.addView(volLbl)
        b.addView(Slider(this).apply {
            valueFrom = 0.2f; valueTo = 1.0f; stepSize = 0.05f; value = studio.volume
            addOnChangeListener { _, v, _ ->
                studio.volume = v
                volLbl.text = "VOLUME · ${(v * 100).toInt()}%"
            }
        })

        // Pause duration
        val pauseLbl = sectionLabel("SENTENCE PAUSE · ${studio.pauseDurationMs} ms")
        b.addView(pauseLbl)
        b.addView(Slider(this).apply {
            valueFrom = 100f; valueTo = 900f; stepSize = 20f; value = studio.pauseDurationMs.toFloat()
            addOnChangeListener { _, v, _ ->
                studio.pauseDurationMs = v.toInt()
                pauseLbl.text = "SENTENCE PAUSE · ${v.toInt()} ms"
            }
        })

        // Default language & auto detect
        b.addView(sectionLabel("DEFAULT LANGUAGE"))
        val langChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            listOf("Hindi (IN)" to "hi-IN", "English (IN)" to "en-IN", "English (US)" to "en-US", "English (UK)" to "en-GB")
                .forEach { (l, code) -> addChoice(l, code) }
            select(studio.defaultLanguage)
            setOnCheckedStateChangeListener { _, _ -> studio.defaultLanguage = selectedTag ?: "hi-IN" }
        }
        b.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(langChips) })

        b.addView(MaterialSwitch(this).apply {
            text = "Auto-detect Hindi Devanagari text"
            isChecked = studio.autoLanguage
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, v -> studio.autoLanguage = v }
        })

        b.addView(sectionLabel("PRONUNCIATION PREFERENCES (word=spoken)"))
        b.addView(EditText(this).apply {
            minLines = 3
            textSize = 12f
            setText(studio.pronunciationRules)
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_command)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            doAfterTextChanged { studio.pronunciationRules = it.toString() }
        })

        b.addView(outlinedBtn("Manage Custom Voice APIs") {
            startActivity(Intent(this@VoiceStudioActivity, CustomVoiceApiActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        })
        b.addView(outlinedBtn("Reset Voice Studio to Default") {
            studio.resetToDefaults()
            Toast.makeText(this@VoiceStudioActivity, "Voice Studio reset to Hindi deep command default", Toast.LENGTH_SHORT).show()
            renderTab()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        })
        content.addView(c)
    }

    private fun renameDialog(entry: VoiceEntry) {
        val input = EditText(this).apply {
            setSingleLine()
            setText(studio.customNameFor(entry.id) ?: entry.displayName)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Rename voice profile")
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                studio.setCustomName(entry.id, input.text.toString())
                renderTab()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteModel(entry: VoiceEntry) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete ${entry.displayName}?")
            .setMessage("This removes the downloaded offline model files from device storage. You can re-download it any time.")
            .setPositiveButton(R.string.delete) { _, _ ->
                PiperTts.deleteModel(this, entry.modelId)
                Toast.makeText(this, "Model deleted", Toast.LENGTH_SHORT).show()
                renderTab()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun body(card: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        card.addView(this)
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.09f
        setTextColor(color(R.color.text_dim))
        setPadding(0, dp(10), 0, dp(4))
    }

    private fun primaryBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        cornerRadius = dp(10)
        backgroundTintList = ColorStateList.valueOf(color(R.color.accent))
        setTextColor(color(R.color.on_accent))
        setOnClickListener { onClick() }
    }

    private fun outlinedBtn(label: String, onClick: () -> Unit) =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            isAllCaps = false
            cornerRadius = dp(10)
            setOnClickListener { onClick() }
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
