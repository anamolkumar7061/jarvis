package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorMovementMode
import com.jarvis.assistant.cursor.CursorMovementProfile
import com.jarvis.assistant.cursor.CursorOverlayController
import com.jarvis.assistant.cursor.CursorPathStyle
import com.jarvis.assistant.cursor.CursorQuality
import com.jarvis.assistant.cursor.CursorShape
import com.jarvis.assistant.cursor.CursorSizePreset
import com.jarvis.assistant.cursor.CursorSoundCategory
import com.jarvis.assistant.cursor.CursorSoundEvent
import com.jarvis.assistant.cursor.CursorSoundProfile
import com.jarvis.assistant.cursor.CursorSpeedPreset
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.CursorStyle
import com.jarvis.assistant.cursor.PerformanceMode
import com.jarvis.assistant.cursor.ReplaySpeedMode
import com.jarvis.assistant.cursor.TextNavMode
import com.jarvis.assistant.tasks.TaskOrchestrator
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * PART C — Unified Cursor Settings Dashboard (Sections A–K).
 * Single organized hub for Appearance, Movement, Word Navigation, Sound Effects, Sound Packs,
 * Multi-Cursor, Cursor Memory, Recording & Replay, Error Recovery, Performance, Diagnostics,
 * Import/Export Profile, Reset, Save, and Emergency Stop All.
 */
class CursorSettingsActivity : AppCompatActivity() {

    private lateinit var store: CursorStore
    private lateinit var working: CursorConfig
    private var perfMode: PerformanceMode = PerformanceMode.BALANCED
    private lateinit var sectionsContainer: LinearLayout

    private val exportProfileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val ok = runCatching {
            store.save(working)
            store.performanceMode = perfMode
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(store.exportProfileJson(working).toByteArray(Charsets.UTF_8))
            }
            true
        }.getOrDefault(false)
        toast(if (ok) "Exported cursor profile JSON" else "Could not export profile")
    }

    private val importProfileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val imported = runCatching {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return@runCatching null
            store.importProfileJson(raw)
        }.getOrNull()
        if (imported != null) {
            working = imported
            perfMode = store.performanceMode
            rebuildSections()
            toast("Imported cursor profile")
        } else {
            toast("Invalid cursor profile file")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CursorStore(this)
        working = store.load()
        perfMode = store.performanceMode

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Cursor Engine Settings"
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        root.addView(TextView(this).apply {
            text = "Sections A–K · Appearance, Motion, Sound, Multi-Cursor, Memory, Recording, Replay & Recovery"
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(4), 0, dp(8))
        })

        // Top Control Bar: Save, Reset, Import, Export, Emergency Stop All
        val actionRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow1.addView(primaryBtn("Save Profile") {
            store.save(working)
            store.performanceMode = perfMode
            toast("Cursor settings saved")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        actionRow1.addView(outlinedBtn("Reset Default") {
            working = store.resetToDefaults()
            perfMode = store.performanceMode
            rebuildSections()
            toast("Reset to defaults")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        root.addView(actionRow1)

        val actionRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        actionRow2.addView(tonalBtn("Import Profile") {
            importProfileLauncher.launch(arrayOf("application/json", "text/plain"))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        actionRow2.addView(tonalBtn("Export Profile") {
            exportProfileLauncher.launch("jarvis_cursor_profile.json")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        root.addView(actionRow2)

        root.addView(outlinedBtn("Emergency Stop All Cursors & Tasks") {
            val ctrl = CursorOverlayController.activeController
            val stopped = ctrl?.emergencyStopAll("Emergency Stop from Settings") ?: TaskOrchestrator.emergencyStopAll()
            toast("Emergency stop completed ($stopped stopped)")
        }.apply {
            setTextColor(color(R.color.danger))
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        })

        sectionsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(sectionsContainer)
        rebuildSections()

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    private fun rebuildSections() {
        sectionsContainer.removeAllViews()

        // A. Appearance Settings
        val secA = sectionCard("A. Appearance Settings")
        secA.addView(toggle("Master cursor engine enabled", working.masterEnabled) {
            working = working.copy(masterEnabled = it)
        })
        secA.addView(subLabel("Cursor Shape"))
        secA.addView(singleChoiceChips(CursorShape.entries, working.shape, { it.label }) { sh ->
            working = working.copy(shape = sh, style = sh.defaultStyle)
        })
        secA.addView(subLabel("Visual Style"))
        secA.addView(singleChoiceChips(CursorStyle.entries, working.style, { it.displayName }) { st ->
            working = working.copy(style = st)
        })
        secA.addView(subLabel("Size Preset"))
        secA.addView(singleChoiceChips(CursorSizePreset.entries, working.sizePreset, { it.label }) { sp ->
            working = working.copy(sizePreset = sp, sizeScale = if (sp == CursorSizePreset.CUSTOM) working.sizeScale else sp.scale)
        })
        sliderRow(secA, "Size Scale", working.sizeScale, 0.55f, 1.8f) {
            working = working.copy(sizePreset = CursorSizePreset.CUSTOM, sizeScale = it)
        }
        sliderRow(secA, "Transparency", working.transparency, 0.35f, 1.0f) {
            working = working.copy(transparency = it)
        }
        sliderRow(secA, "Glow Intensity", working.glowIntensity, 0f, 1.5f) {
            working = working.copy(glowIntensity = it)
        }
        sliderRow(secA, "Trail Length", working.trailLength, 0f, 1.0f) {
            working = working.copy(trailLength = it)
        }
        secA.addView(tonalBtn("Open Visual Studio Playground") {
            store.save(working)
            startActivity(Intent(this, CursorStudioActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) } })

        // B. Movement Settings
        val secB = sectionCard("B. Movement Settings")
        secB.addView(subLabel("Movement Profile"))
        secB.addView(singleChoiceChips(
            store.movementProfiles(),
            store.movementProfiles().firstOrNull { it.name.equals(working.activeMovementProfileName, true) } ?: CursorMovementProfile.BUILT_INS.first(),
            { it.name },
        ) { prof ->
            working = store.applyMovementProfile(prof, working)
            rebuildSections()
        })
        secB.addView(subLabel("Smart Path Style"))
        secB.addView(singleChoiceChips(CursorPathStyle.entries, working.pathStyle, { it.label }) { ps ->
            working = working.copy(pathStyle = ps, movementMode = ps.baseMode)
        })
        secB.addView(subLabel("Movement Mode"))
        secB.addView(singleChoiceChips(CursorMovementMode.entries, working.movementMode, { it.label }) { mm ->
            working = working.copy(movementMode = mm)
        })
        secB.addView(subLabel("Speed Preset"))
        secB.addView(singleChoiceChips(CursorSpeedPreset.entries, working.speedPreset, { it.label }) { sp ->
            working = working.copy(
                speedPreset = sp,
                moveDurationMs = if (sp == CursorSpeedPreset.CUSTOM) working.moveDurationMs else sp.moveDurationMs,
                wordNavDurationMs = if (sp == CursorSpeedPreset.CUSTOM) working.wordNavDurationMs else sp.wordNavMs,
            )
        })
        secB.addView(toggle("Teleport jump transitions", working.teleportTransitions) {
            working = working.copy(teleportTransitions = it)
        })

        // C. Word Navigation Settings
        val secC = sectionCard("C. Word Navigation Settings")
        secC.addView(subLabel("Default Granularity"))
        secC.addView(singleChoiceChips(TextNavMode.entries, working.textNavMode, { it.label }) { mode ->
            working = working.copy(textNavMode = mode)
        })
        sliderRow(secC, "Step duration (ms)", working.wordNavDurationMs.toFloat(), 16f, 1000f, integer = true) {
            val map = working.textModeSpeedsMs.toMutableMap().apply { put(working.textNavMode.id, it.toLong()) }
            working = working.copy(speedPreset = CursorSpeedPreset.CUSTOM, wordNavDurationMs = it.toLong(), textModeSpeedsMs = map)
        }

        // D. Sound Effects Settings
        val secD = sectionCard("D. Sound Effects Settings")
        secD.addView(toggle("Enable cursor sound effects", working.soundsEnabled) {
            working = working.copy(soundsEnabled = it)
        })
        secD.addView(toggle("Mute all cursor sounds", working.soundMuted) {
            working = working.copy(soundMuted = it)
        })
        sliderRow(secD, "Master volume", working.soundMasterVolume, 0f, 1.0f) {
            working = working.copy(soundMasterVolume = it)
        }

        // E. Sound Packs
        val secE = sectionCard("E. Sound Packs & Profiles")
        secE.addView(subLabel("Sound Pack Category"))
        secE.addView(singleChoiceChips(CursorSoundCategory.entries, working.soundCategory, { it.label }) { cat ->
            working = working.copy(soundCategory = cat, soundStyle = cat.synthStyle)
        })
        secE.addView(subLabel("Active Sound Profile"))
        secE.addView(singleChoiceChips(
            store.soundProfiles(),
            store.soundProfiles().firstOrNull { it.name == working.activeSoundProfileName } ?: CursorSoundProfile.BUILT_INS.first(),
            { it.name },
        ) { sp ->
            working = working.copy(
                activeSoundProfileName = sp.name,
                soundMasterVolume = sp.masterVolume,
                soundVolumes = sp.volumes,
                soundStyle = sp.style,
                soundCategory = sp.category,
                soundAssignments = sp.assignments,
            )
        })
        secE.addView(tonalBtn("Open Sound Preview & Custom Audio") {
            store.save(working)
            startActivity(Intent(this, CursorSoundPreviewActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) } })

        // F. Multi-Cursor Settings
        val secF = sectionCard("F. Multi-Cursor Settings")
        sliderRow(secF, "Max concurrent task cursors (1–5)", working.visualCursorCount.toFloat(), 1f, 5f, integer = true) {
            working = working.copy(visualCursorCount = it.toInt())
        }
        secF.addView(toggle("Strict target conflict detection & locking", working.conflictDetectionEnabled) {
            working = working.copy(conflictDetectionEnabled = it)
        })
        secF.addView(toggle("Show agent & action pill labels", working.showActionLabels) {
            working = working.copy(showActionLabels = it)
        })
        secF.addView(tonalBtn("Open Multi-Cursor Live Monitor") {
            store.save(working)
            startActivity(Intent(this, MultiCursorMonitorActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) } })

        // G. Cursor Memory Settings
        val secG = sectionCard("G. Cursor Memory Settings")
        val memMgr = JarvisAccessibilityService.instance?.cursorIntelligence?.memory
            ?: com.jarvis.assistant.cursor.intelligence.CursorMemoryManager(this)
        secG.addView(toggle("Remember verified UI target hints", memMgr.memoryEnabled) {
            memMgr.setEnabled(it)
        })
        secG.addView(TextView(this).apply {
            text = "Stored entries: ${memMgr.count()} (never stores passwords, OTPs, or typed message text)"
            textSize = 11.5f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(4), 0, dp(6))
        })
        secG.addView(tonalBtn("Manage Cursor Memory") {
            startActivity(Intent(this, CursorMemoryActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(48)) })

        // H. Recording & Replay Settings
        val secH = sectionCard("H. Recording & Replay Settings")
        secH.addView(toggle("Strict privacy redaction while recording", working.recordingPrivacyStrict) {
            working = working.copy(recordingPrivacyStrict = it)
        })
        secH.addView(subLabel("Default Replay Speed"))
        secH.addView(singleChoiceChips(ReplaySpeedMode.entries, working.replaySpeed, { it.label }) { rs ->
            working = working.copy(replaySpeed = rs)
            CursorOverlayController.activeController?.manager?.replay?.setSpeed(rs)
        })
        secH.addView(tonalBtn("Open Recording & Replay Studio") {
            store.save(working)
            startActivity(Intent(this, CursorRecordingReplayActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) } })

        // I. Error Recovery Settings
        val secI = sectionCard("I. Error Recovery Settings")
        secI.addView(toggle("Smart auto-recovery (14 scenarios)", working.autoRecoveryEnabled) {
            working = working.copy(autoRecoveryEnabled = it)
        })
        sliderRow(secI, "Max recovery retry budget (0–4)", working.maxRecoveryRetries.toFloat(), 0f, 4f, integer = true) {
            working = working.copy(maxRecoveryRetries = it.toInt())
        }
        secI.addView(TextView(this).apply {
            text = "Sensitive actions (payments, calls, sends, deletes) never auto-retry without user confirmation."
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(4), 0, 0)
        })

        // J. Performance Settings
        val secJ = sectionCard("J. Performance Settings")
        secJ.addView(subLabel("Device Budget Mode"))
        secJ.addView(singleChoiceChips(PerformanceMode.entries, perfMode, { it.label }) { pm ->
            perfMode = pm
            store.performanceMode = pm
        })
        secJ.addView(subLabel("Render Quality"))
        secJ.addView(singleChoiceChips(CursorQuality.entries, working.quality, { it.label }) { q ->
            working = working.copy(quality = q)
        })
        sliderRow(secJ, "Completion hold before hide (ms)", working.completionHoldMs.toFloat(), 0f, 1500f, integer = true) {
            working = working.copy(completionHoldMs = it.toLong())
        }
        sliderRow(secJ, "Smooth fade-out (ms)", working.fadeOutMs.toFloat(), 50f, 800f, integer = true) {
            working = working.copy(fadeOutMs = it.toLong())
        }

        // K. Diagnostics
        val secK = sectionCard("K. Diagnostics & Tools")
        secK.addView(toggle("External Accessibility overlay active", working.externalOverlayEnabled) {
            working = working.copy(externalOverlayEnabled = it)
        })
        secK.addView(toggle("Detailed diagnostic logging", working.diagnosticMode) {
            working = working.copy(diagnosticMode = it)
        })
        val diagRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        diagRow.addView(tonalBtn("Diagnostics") {
            store.save(working)
            startActivity(Intent(this, CursorDiagnosticsActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        diagRow.addView(tonalBtn("Testing Lab") {
            store.save(working)
            startActivity(Intent(this, CursorTestingLabActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        diagRow.addView(tonalBtn("Task History") {
            store.save(working)
            startActivity(Intent(this, CursorTaskHistoryActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        secK.addView(diagRow)
    }

    private fun <T> singleChoiceChips(
        items: List<T>,
        selected: T,
        labelOf: (T) -> String,
        onSelected: (T) -> Unit,
    ): ChipGroup {
        val group = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        items.forEach { item ->
            group.addView(Chip(this).apply {
                text = labelOf(item)
                isCheckable = true
                isChecked = item == selected
                setOnClickListener { onSelected(item) }
            })
        }
        return group
    }

    private fun sectionCard(title: String): LinearLayout {
        sectionsContainer.addView(TextView(this).apply {
            text = title.uppercase()
            typeface = ResourcesCompat.getFont(this@CursorSettingsActivity, R.font.space_grotesk)
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(2), dp(16), dp(2), dp(6))
        })
        val c = MaterialCardView(this).apply {
            setCardBackgroundColor(color(R.color.surface))
            strokeColor = color(R.color.stroke)
            strokeWidth = dp(1)
            radius = dp(16).toFloat()
        }
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        c.addView(b)
        sectionsContainer.addView(c)
        return b
    }

    private fun subLabel(text: String) = TextView(this).apply {
        this.text = text
        textSize = 11.5f
        setTextColor(color(R.color.text_dim))
        setPadding(0, dp(8), 0, dp(2))
    }

    private fun toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = MaterialSwitch(this).apply {
        text = label
        isChecked = checked
        setTextColor(color(R.color.text))
        minimumHeight = dp(48)
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    private fun sliderRow(
        parent: LinearLayout,
        title: String,
        value: Float,
        min: Float,
        max: Float,
        integer: Boolean = false,
        onChange: (Float) -> Unit,
    ) {
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        val tv = TextView(this).apply {
            text = if (integer) value.toInt().toString() else String.format(java.util.Locale.US, "%.2f", value)
            typeface = ResourcesCompat.getFont(this@CursorSettingsActivity, R.font.jetbrains_mono)
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
        }
        head.addView(TextView(this).apply {
            text = title
            textSize = 12f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        head.addView(tv)
        parent.addView(head)
        parent.addView(SeekBar(this).apply {
            this.max = if (integer) (max - min).toInt() else 100
            progress = if (integer) (value - min).toInt() else (((value - min) / (max - min)) * 100f).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = if (integer) min + p else min + (p / 100f) * (max - min)
                    tv.text = if (integer) v.toInt().toString() else String.format(java.util.Locale.US, "%.2f", v)
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        })
    }

    private fun primaryBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.accent))
        setTextColor(color(R.color.on_accent))
        cornerRadius = dp(12)
        textSize = 12f
        setOnClickListener { onClick() }
    }

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        cornerRadius = dp(12)
        textSize = 11.5f
        setOnClickListener { onClick() }
    }

    private fun outlinedBtn(label: String, onClick: () -> Unit) = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
    ).apply {
        text = label
        minimumHeight = dp(48)
        setTextColor(color(R.color.text))
        strokeColor = ColorStateList.valueOf(color(R.color.stroke))
        cornerRadius = dp(12)
        textSize = 11.5f
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
