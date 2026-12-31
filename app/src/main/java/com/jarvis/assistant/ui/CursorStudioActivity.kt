package com.jarvis.assistant.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.jarvis.assistant.R
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorConfig
import com.jarvis.assistant.cursor.CursorMovementMode
import com.jarvis.assistant.cursor.CursorMovementProfile
import com.jarvis.assistant.cursor.CursorMovementProfileType
import com.jarvis.assistant.cursor.CursorOverlayView
import com.jarvis.assistant.cursor.CursorPathStyle
import com.jarvis.assistant.cursor.CursorQuality
import com.jarvis.assistant.cursor.CursorShape
import com.jarvis.assistant.cursor.CursorSizePreset
import com.jarvis.assistant.cursor.CursorSoundEngine
import com.jarvis.assistant.cursor.CursorSoundEvent
import com.jarvis.assistant.cursor.CursorSoundProfile
import com.jarvis.assistant.cursor.CursorSpeedPreset
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.CursorStyle
import com.jarvis.assistant.cursor.CursorTaskDescriptor
import com.jarvis.assistant.cursor.TextNavMode
import com.jarvis.assistant.cursor.intelligence.WordNavigationEngine
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * JARVIS MULTI-CURSOR STUDIO & Cursor Sound Studio (v0.6.1 + Part B).
 * Interactive playground, 6 shapes + 11 cursor styles, 5 size presets, custom uploaded cursor
 * image, 7 movement profiles + custom profile saving, 8 path styles, 5-mode word navigation,
 * visual companion count, custom HEX colors, effect sliders, and synthesized PCM Sound Studio.
 */
class CursorStudioActivity : AppCompatActivity() {

    private lateinit var store: CursorStore
    private lateinit var soundEngine: CursorSoundEngine
    private lateinit var working: CursorConfig
    private lateinit var playground: CursorOverlayView
    private var pendingSoundUpload: CursorSoundEvent? = null
    private val wordNavEngine = WordNavigationEngine()

    private lateinit var primaryHexInput: EditText
    private lateinit var secondaryHexInput: EditText
    private lateinit var glowHexInput: EditText
    private lateinit var trailHexInput: EditText
    private lateinit var soundProfileContainer: LinearLayout
    private lateinit var movementProfileContainer: LinearLayout
    private val styleChips = mutableMapOf<CursorStyle, Chip>()
    private val pathStyleChips = mutableMapOf<CursorPathStyle, Chip>()
    private val modeChips = mutableMapOf<CursorMovementMode, Chip>()
    private val speedPresetChips = mutableMapOf<CursorSpeedPreset, Chip>()
    private var suppressHex = false

    private val cursorImagePicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val saved = store.importCustomCursorImage(uri)
        if (saved != null) {
            working = working.copy(style = CursorStyle.CUSTOM, customImageFile = saved)
            applyPreview()
            toast("Custom cursor image applied")
        } else toast("Could not load cursor image")
    }

    private val soundPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val ev = pendingSoundUpload ?: return@registerForActivityResult
        pendingSoundUpload = null
        if (uri == null) return@registerForActivityResult
        if (soundEngine.importCustomSound(ev, uri)) {
            toast("Custom sound saved for ${ev.label}")
            soundEngine.play(ev, working, forcePreview = true)
        } else {
            toast("Could not load audio file")
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = CursorStore(this)
        soundEngine = CursorSoundEngine(this)
        working = store.load()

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

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Multi-Cursor Studio"
            typeface = display
            textSize = 24f
            setTextColor(color(R.color.text))
        })
        titleCol.addView(TextView(this).apply {
            text = "11 cursor styles, live trails & original sound synth"
            textSize = 12f
            setTextColor(color(R.color.text_dim))
        })
        header.addView(titleCol)
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Live Interactive Playground Card
        val playCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        val playBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        playground = CursorOverlayView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(220))
            setBackgroundColor(0xFF0A0A0C.toInt())
            config = working
            performanceMode = store.performanceMode
            keepAliveInPlayground = true
            setState(CursorActionState.MOVING, "Touch or drag to test")
            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        triggerClick(ev.x, ev.y, label = "Clicking…")
                        soundEngine.play(CursorSoundEvent.CLICK, working)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        moveTo(ev.x, ev.y, CursorActionState.MOVING, "Moving…")
                        soundEngine.play(CursorSoundEvent.MOVE, working)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                        setState(CursorActionState.IDLE, "Ready")
                    }
                }
                true
            }
        }
        playBox.addView(playground)

        // Action State Demo Buttons
        val stateBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }
        listOf(
            "Tap" to {
                playground.triggerClick(playground.width * 0.5f, playground.height * 0.45f, label = "Opening Settings…")
                soundEngine.play(CursorSoundEvent.CLICK, working)
            },
            "2× Tap" to {
                playground.triggerClick(playground.width * 0.65f, playground.height * 0.55f, doubleClick = true, label = "Double-tapping…")
                soundEngine.play(CursorSoundEvent.DOUBLE_CLICK, working)
            },
            "Type" to {
                playground.moveTo(playground.width * 0.35f, playground.height * 0.5f, CursorActionState.TYPING, "Typing…")
                soundEngine.play(CursorSoundEvent.TYPING, working)
            },
            "Done" to {
                playground.setState(CursorActionState.COMPLETED, "Task Completed")
                soundEngine.play(CursorSoundEvent.TASK_COMPLETE, working)
            },
            "Error" to {
                playground.setState(CursorActionState.ERROR, "Action Failed")
                soundEngine.play(CursorSoundEvent.ERROR, working)
            },
        ).forEach { (title, action) ->
            stateBar.addView(tonalBtn(title, action).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(3) }
                textSize = 11f
                setPadding(0, 0, 0, 0)
            })
        }
        stateBar.addView(tonalBtn("Words") {
            val w = playground.width.takeIf { it > 0 }?.toFloat() ?: 640f
            val h = playground.height.takeIf { it > 0 }?.toFloat() ?: 220f
            val mode = working.textNavMode
            val words = wordNavEngine.computeSpans(
                "Hello Jarvis! How are you today? Ready.",
                24f, h * 0.25f, w - 24f, h * 0.78f,
                mode = mode,
                approxCharsPerLine = 22,
            )
            val stepMs = working.effectiveWordNavMs(mode)
            words.forEachIndexed { idx, wb ->
                playground.postDelayed({
                    playground.setHighlightBox(wb)
                    playground.moveTo(
                        wb.centerX,
                        wb.centerY,
                        if (mode == TextNavMode.WORD || mode == TextNavMode.CHARACTER) CursorActionState.WORD_NAV else CursorActionState.SELECTING,
                        wb.word.take(18),
                        durationMs = stepMs,
                        mode = if (mode == TextNavMode.DIRECT) CursorMovementMode.INSTANT else CursorMovementMode.WORD_STEP,
                    )
                    soundEngine.play(CursorSoundEvent.WORD_NAV, working)
                }, idx * stepMs.coerceAtLeast(30L))
            }
            playground.postDelayed({
                playground.setHighlightBox(null)
                playground.setState(CursorActionState.COMPLETED, "Words Done")
                soundEngine.play(CursorSoundEvent.TASK_COMPLETE, working)
            }, words.size * stepMs.coerceAtLeast(30L) + 120L)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
            textSize = 11f
            setPadding(0, 0, 0, 0)
        })
        playBox.addView(stateBar)

        // Second Playground Demo Bar: Long Press, Drag & Scroll + 5 Text Navigation Modes
        val extraBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), 0, dp(10), dp(8))
        }
        listOf(
            "Long Press" to {
                playground.triggerLongPress(playground.width * 0.5f, playground.height * 0.45f, "Long Pressing…")
                soundEngine.play(CursorSoundEvent.LONG_PRESS, working)
            },
            "Drag" to {
                val sx = playground.width * 0.28f
                val sy = playground.height * 0.42f
                val ex = playground.width * 0.74f
                val ey = playground.height * 0.58f
                playground.setDragAnchor(sx, sy)
                playground.moveTo(sx, sy, CursorActionState.DRAGGING, "Drag Start", durationMs = 60L)
                soundEngine.play(CursorSoundEvent.DRAG_START, working)
                playground.postDelayed({
                    playground.moveTo(ex, ey, CursorActionState.DRAGGING, "Dragging…", durationMs = 240L)
                }, 80L)
                playground.postDelayed({
                    playground.releaseDrag(ex, ey)
                    soundEngine.play(CursorSoundEvent.DRAG_RELEASE, working)
                }, 380L)
                Unit
            },
            "Scroll" to {
                playground.triggerScroll(playground.width * 0.5f, playground.height * 0.5f, "down", "Scrolling…")
                soundEngine.play(CursorSoundEvent.SCROLL, working)
            },
        ).forEachIndexed { idx, (title, action) ->
            extraBar.addView(outlinedBtn(title, action).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (idx < 2) marginEnd = dp(4) }
                textSize = 11f
                setPadding(0, 0, 0, 0)
            })
        }
        playBox.addView(extraBar)

        val textNavChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            setPadding(dp(10), 0, dp(10), dp(10))
        }
        TextNavMode.entries.forEach { mode ->
            textNavChips.addView(Chip(this).apply {
                text = mode.label
                isCheckable = true
                isChecked = working.textNavMode == mode
                setOnClickListener {
                    working = working.copy(textNavMode = mode)
                    applyPreview()
                }
            })
        }
        playBox.addView(textNavChips)

        playCard.addView(playBox)
        root.addView(playCard)

        // Transparency disclaimer
        root.addView(TextView(this).apply {
            text = "Purpose-driven mode: cursors only move toward real task targets and never orbit endlessly. Android does not allow arbitrary multi-touch spoofing through overlays; secondary colored cursors represent concurrent non-UI tasks."
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(8), dp(4), dp(4))
        })

        // Live Monitor & Parallel Preview
        val monRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        monRow.addView(tonalBtn("Open Multi-Cursor Monitor") {
            startActivity(Intent(this, MultiCursorMonitorActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.2f).apply { marginEnd = dp(6) }
        })
        monRow.addView(outlinedBtn("Test Task Split") {
            playground.setActiveCursorTasks(listOf(
                CursorTaskDescriptor("cursor-0", "#E4E4E7", "Primary: Tap", "DEMO-1", CursorActionState.CLICKING, 0.50f, 0.45f, 40, isPrimary = true),
                CursorTaskDescriptor("cursor-1", "#3B82F6", "Research", "DEMO-2", CursorActionState.PROCESSING, 0.24f, 0.30f, 65),
                CursorTaskDescriptor("cursor-2", "#8B5CF6", "File Check", "DEMO-3", CursorActionState.PROCESSING, 0.76f, 0.65f, 50),
            ))
            playground.postDelayed({ playground.setActiveCursorTasks(emptyList()) }, 2600L)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f)
        })
        root.addView(monRow)

        // Sound Preview & Diagnostics navigation row
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        toolsRow.addView(tonalBtn("Sound Preview (20)") {
            startActivity(Intent(this, CursorSoundPreviewActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.15f).apply { marginEnd = dp(6) } })
        toolsRow.addView(outlinedBtn("Diagnostics") {
            startActivity(Intent(this, CursorDiagnosticsActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.95f).apply { marginEnd = dp(6) } })
        toolsRow.addView(outlinedBtn("Memory") {
            startActivity(Intent(this, CursorMemoryActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.8f) })
        root.addView(toolsRow)

        val partCRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        partCRow.addView(tonalBtn("Settings A–K") {
            startActivity(Intent(this, CursorSettingsActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        partCRow.addView(outlinedBtn("Testing Lab") {
            startActivity(Intent(this, CursorTestingLabActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        partCRow.addView(outlinedBtn("Rec & Replay") {
            startActivity(Intent(this, CursorRecordingReplayActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        partCRow.addView(outlinedBtn("History") {
            startActivity(Intent(this, CursorTaskHistoryActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f) })
        root.addView(partCRow)

        // Master Controls & Save
        val saveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        saveRow.addView(primaryBtn("Save Cursor Settings") {
            store.save(working)
            soundEngine.play(CursorSoundEvent.TASK_COMPLETE, working)
            toast("Multi-Cursor settings saved")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.4f).apply { marginEnd = dp(6) }
        })
        saveRow.addView(outlinedBtn("Reset") {
            working = CursorConfig()
            syncHexInputs()
            applyPreview()
            toast("Reset to defaults")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.8f)
        })
        root.addView(saveRow)

        val switches = sectionCard(root, "Master & Overlay Controls")
        switches.addView(toggle("Enable cursor effects (master switch)", working.masterEnabled) {
            working = working.copy(masterEnabled = it); applyPreview()
        })
        switches.addView(toggle("Show external cursor during authorized actions", working.externalOverlayEnabled) {
            working = working.copy(externalOverlayEnabled = it); store.save(working)
        })
        switches.addView(toggle("Show action status labels", working.showActionLabels) {
            working = working.copy(showActionLabels = it); applyPreview()
        })
        switches.addView(toggle("Teleport-style jump transitions", working.teleportTransitions) {
            working = working.copy(teleportTransitions = it); applyPreview()
        })
        switches.addView(toggle("Show tap ripple ring", working.showRipple) {
            working = working.copy(showRipple = it); applyPreview()
        })
        switches.addView(toggle("Show click pulse feedback", working.showClickPulse) {
            working = working.copy(showClickPulse = it); applyPreview()
        })
        switches.addView(toggle("Smooth fade-out transition", working.showFadeTransition) {
            working = working.copy(showFadeTransition = it); applyPreview()
        })
        switches.addView(toggle("Show pointer shadow", working.showShadow) {
            working = working.copy(showShadow = it); applyPreview()
        })
        switches.addView(toggle("Show focus ring while active", working.showFocusRing) {
            working = working.copy(showFocusRing = it); applyPreview()
        })
        switches.addView(toggle("Subtle pulse while moving", working.showPulseOnActive) {
            working = working.copy(showPulseOnActive = it); applyPreview()
        })
        switches.addView(outlinedBtn("Manage Phone Control / Overlay Permission") {
            runCatching { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        })

        // 6 Cursor Shapes + 11 Cursor Styles
        val styleCard = sectionCard(root, "Cursor Shape (6) & Style (11)")
        styleCard.addView(TextView(this).apply {
            text = "SHAPE PRESET"
            textSize = 10.5f
            setTextColor(color(R.color.text_dim))
            setPadding(0, 0, 0, dp(4))
        })
        val shapeGroup = ChipGroup(this).apply { isSingleSelection = true }
        CursorShape.entries.forEach { sh ->
            shapeGroup.addView(Chip(this).apply {
                text = sh.label
                isCheckable = true
                isChecked = working.shape == sh
                setOnClickListener {
                    if (sh == CursorShape.CUSTOM_IMAGE && working.customImageFile.isBlank()) {
                        cursorImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } else {
                        working = working.copy(shape = sh, style = sh.defaultStyle)
                        styleChips[sh.defaultStyle]?.isChecked = true
                        applyPreview()
                    }
                }
            })
        }
        styleCard.addView(shapeGroup)

        styleCard.addView(TextView(this).apply {
            text = "VISUAL STYLE (11)"
            textSize = 10.5f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, dp(4))
        })
        val styleGroup = ChipGroup(this).apply { isSingleSelection = true }
        CursorStyle.entries.forEach { st ->
            val chip = Chip(this).apply {
                text = st.displayName
                isCheckable = true
                isChecked = working.style == st
                setOnClickListener {
                    if (st == CursorStyle.CUSTOM && working.customImageFile.isBlank()) {
                        cursorImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } else {
                        working = working.copy(style = st)
                        applyPreview()
                    }
                }
            }
            styleChips[st] = chip
            styleGroup.addView(chip)
        }
        styleCard.addView(styleGroup)

        styleCard.addView(TextView(this).apply {
            text = "SIZE PRESET (5)"
            textSize = 10.5f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, dp(4))
        })
        val sizeGroup = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        CursorSizePreset.entries.forEach { sp ->
            sizeGroup.addView(Chip(this).apply {
                text = sp.label
                isCheckable = true
                isChecked = working.sizePreset == sp
                setOnClickListener {
                    val nextScale = if (sp == CursorSizePreset.CUSTOM) working.sizeScale else sp.scale
                    working = working.copy(sizePreset = sp, sizeScale = nextScale)
                    applyPreview()
                }
            })
        }
        styleCard.addView(sizeGroup)

        styleCard.addView(tonalBtn("Upload Custom Cursor Image") {
            cursorImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        })

        // Colors & HEX
        val colorCard = sectionCard(root, "Cursor Colors & Custom HEX")
        val presetGroup = ChipGroup(this)
        CursorConfig.COLOR_PRESETS.forEach { (title, pHex, sHex) ->
            presetGroup.addView(Chip(this).apply {
                text = title
                setOnClickListener {
                    working = working.copy(primaryHex = pHex, secondaryHex = sHex, glowHex = pHex, trailHex = sHex)
                    syncHexInputs()
                    applyPreview()
                }
            })
        }
        colorCard.addView(presetGroup)
        primaryHexInput = hexField(colorCard, "Primary HEX", working.primaryHex) { working = working.copy(primaryHex = it); applyPreview() }
        secondaryHexInput = hexField(colorCard, "Secondary HEX", working.secondaryHex) { working = working.copy(secondaryHex = it); applyPreview() }
        glowHexInput = hexField(colorCard, "Glow HEX", working.glowHex) { working = working.copy(glowHex = it); applyPreview() }
        trailHexInput = hexField(colorCard, "Trail HEX", working.trailHex) { working = working.copy(trailHex = it); applyPreview() }

        // Behavior, Quality & Appearance Sliders
        val sliderCard = sectionCard(root, "Quality & Multi-Cursor Behavior")
        val qGroup = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        CursorQuality.entries.forEach { q ->
            qGroup.addView(Chip(this).apply {
                text = q.label
                isCheckable = true
                isChecked = working.quality == q
                setOnClickListener {
                    working = working.copy(quality = q)
                    applyPreview()
                }
            })
        }
        sliderCard.addView(qGroup)
        sliderRow(sliderCard, "Max concurrent task cursors (1–5)", working.visualCursorCount.toFloat(), 1f, 5f, integer = true) {
            working = working.copy(visualCursorCount = it.toInt()); applyPreview()
        }
        sliderRow(sliderCard, "Cursor size", working.sizeScale, 0.55f, 1.8f) {
            working = working.copy(sizePreset = CursorSizePreset.CUSTOM, sizeScale = it); applyPreview()
        }
        sliderRow(sliderCard, "Trail length", working.trailLength, 0f, 1f) {
            working = working.copy(trailLength = it); applyPreview()
        }
        sliderRow(sliderCard, "Animation speed", working.animationSpeed, 0.4f, 2.2f) {
            working = working.copy(animationSpeed = it); applyPreview()
        }
        sliderRow(sliderCard, "Effect intensity", working.effectIntensity, 0f, 1.5f) {
            working = working.copy(effectIntensity = it); applyPreview()
        }
        sliderRow(sliderCard, "Particle density", working.particleDensity, 0f, 1f) {
            working = working.copy(particleDensity = it); applyPreview()
        }
        sliderRow(sliderCard, "Glow intensity", working.glowIntensity, 0f, 1.5f) {
            working = working.copy(glowIntensity = it); applyPreview()
        }
        sliderRow(sliderCard, "Transparency", working.transparency, 0.35f, 1f) {
            working = working.copy(transparency = it); applyPreview()
        }

        // Movement Profiles (7+) & 8 Smart Path Styles (PART B)
        val profCard = sectionCard(root, "Movement Profiles (7+) & Smart Pathfinding")
        movementProfileContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        profCard.addView(movementProfileContainer)
        renderMovementProfiles()
        profCard.addView(tonalBtn("Save Current Movement Profile") { promptSaveMovementProfile() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        })
        profCard.addView(TextView(this).apply {
            text = "SMART PATH BEHAVIOR (8)"
            textSize = 10.5f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(10), 0, dp(4))
        })
        val pathGroup = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        CursorPathStyle.entries.forEach { ps ->
            val chip = Chip(this).apply {
                text = ps.label
                isCheckable = true
                isChecked = working.pathStyle == ps
                setOnClickListener {
                    working = working.copy(pathStyle = ps, movementMode = ps.baseMode)
                    modeChips[ps.baseMode]?.isChecked = true
                    applyPreview()
                }
            }
            pathStyleChips[ps] = chip
            pathGroup.addView(chip)
        }
        profCard.addView(pathGroup)

        // Speed Controller & Movement Modes (v0.6.1)
        val speedCard = sectionCard(root, "Speed Controller & Timing")
        val speedPresetGroup = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        CursorSpeedPreset.entries.forEach { preset ->
            val chip = Chip(this).apply {
                text = preset.label
                isCheckable = true
                isChecked = working.speedPreset == preset
                setOnClickListener {
                    working = working.copy(
                        speedPreset = preset,
                        moveDurationMs = if (preset == CursorSpeedPreset.CUSTOM) working.moveDurationMs else preset.moveDurationMs,
                        wordNavDurationMs = if (preset == CursorSpeedPreset.CUSTOM) working.wordNavDurationMs else preset.wordNavMs,
                    )
                    applyPreview()
                }
            }
            speedPresetChips[preset] = chip
            speedPresetGroup.addView(chip)
        }
        speedCard.addView(speedPresetGroup)
        val modeGroup = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        CursorMovementMode.entries.forEach { mode ->
            val chip = Chip(this).apply {
                text = mode.label
                isCheckable = true
                isChecked = working.movementMode == mode
                setOnClickListener {
                    working = working.copy(movementMode = mode)
                    applyPreview()
                }
            }
            modeChips[mode] = chip
            modeGroup.addView(chip)
        }
        speedCard.addView(modeGroup)
        sliderRow(speedCard, "Custom move duration (ms)", working.moveDurationMs.toFloat(), 16f, 1200f, integer = true) {
            working = working.copy(speedPreset = CursorSpeedPreset.CUSTOM, moveDurationMs = it.toLong()); applyPreview()
        }
        sliderRow(speedCard, "Word navigation speed (ms)", working.wordNavDurationMs.toFloat(), 16f, 1000f, integer = true) {
            val updatedSpeeds = working.textModeSpeedsMs.toMutableMap().apply { put(working.textNavMode.id, it.toLong()) }
            working = working.copy(
                speedPreset = CursorSpeedPreset.CUSTOM,
                wordNavDurationMs = it.toLong(),
                textModeSpeedsMs = updatedSpeeds,
            )
            applyPreview()
        }
        sliderRow(speedCard, "Completion hold before hide (ms)", working.completionHoldMs.toFloat(), 0f, 1500f, integer = true) {
            working = working.copy(completionHoldMs = it.toLong()); applyPreview()
        }
        sliderRow(speedCard, "Smooth fade-out duration (ms)", working.fadeOutMs.toFloat(), 50f, 800f, integer = true) {
            working = working.copy(fadeOutMs = it.toLong()); applyPreview()
        }

        // Cursor Sound Studio
        val sfxCard = sectionCard(root, "Cursor Sound Studio (Original Synth)")
        sfxCard.addView(toggle("Enable cursor sound effects", working.soundsEnabled) {
            working = working.copy(soundsEnabled = it); applyPreview()
        })
        sliderRow(sfxCard, "Master sound volume", working.soundMasterVolume, 0f, 1f) {
            working = working.copy(soundMasterVolume = it); applyPreview()
        }
        CursorSoundEvent.entries.forEach { ev ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
            }
            val labelCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            labelCol.addView(TextView(this).apply {
                text = ev.label + if (soundEngine.hasCustomSound(ev)) " (Custom)" else ""
                textSize = 12f
                setTextColor(color(R.color.text))
            })
            labelCol.addView(SeekBar(this).apply {
                max = 100
                progress = ((working.soundVolumes[ev.id] ?: 0.75f) * 100).toInt().coerceIn(0, 100)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) {
                            val updated = working.soundVolumes.toMutableMap().apply { put(ev.id, p / 100f) }
                            working = working.copy(soundVolumes = updated)
                        }
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                    override fun onStopTrackingTouch(sb: SeekBar?) = Unit
                })
            })
            row.addView(labelCol)
            row.addView(outlinedBtn("Play") { soundEngine.play(ev, working, forcePreview = true) }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(58), dp(48)).apply { marginStart = dp(4) }
                setPadding(0, 0, 0, 0)
            })
            row.addView(outlinedBtn("+") {
                pendingSoundUpload = ev
                soundPicker.launch(arrayOf("audio/*"))
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) }
                contentDescription = "Upload custom sound for ${ev.label}"
                setPadding(0, 0, 0, 0)
            })
            sfxCard.addView(row)
        }

        sfxCard.addView(tonalBtn("Save Current Sound Profile") { promptSaveSoundProfile() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) }
        })
        soundProfileContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        sfxCard.addView(soundProfileContainer)
        renderSoundProfiles()

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onDestroy() {
        soundEngine.release()
        super.onDestroy()
    }

    private fun applyPreview() {
        working = working.normalized()
        playground.config = working
        playground.performanceMode = store.performanceMode
    }

    private fun syncHexInputs() {
        suppressHex = true
        primaryHexInput.setText(working.primaryHex)
        secondaryHexInput.setText(working.secondaryHex)
        glowHexInput.setText(working.glowHex)
        trailHexInput.setText(working.trailHex)
        suppressHex = false
    }

    private fun promptSaveMovementProfile() {
        val input = EditText(this).apply { hint = "Movement profile name" }
        AlertDialog.Builder(this)
            .setTitle("Save Movement Profile")
            .setView(input)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val name = input.text.toString().trim().ifBlank { "My Profile" }
                val profile = CursorMovementProfile(
                    name = name,
                    type = CursorMovementProfileType.CUSTOM,
                    pathStyle = working.pathStyle,
                    speedPreset = working.speedPreset,
                    trailLength = working.trailLength,
                    animationIntensity = working.effectIntensity,
                    clickFeedbackEnabled = working.showClickPulse,
                    soundEnabled = working.soundsEnabled,
                    soundStyle = working.soundStyle,
                    hoverEffectsEnabled = working.showFocusRing,
                )
                store.saveMovementProfile(profile)
                working = working.copy(activeMovementProfileName = profile.normalized().name)
                store.save(working)
                renderMovementProfiles()
                toast("Saved movement profile \"$name\"")
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun renderMovementProfiles() {
        movementProfileContainer.removeAllViews()
        val builtInNames = CursorMovementProfile.BUILT_INS.map { it.name.lowercase() }.toSet()
        val chips = ChipGroup(this)
        store.movementProfiles().forEach { prof ->
            val isCustom = prof.name.lowercase() !in builtInNames
            chips.addView(Chip(this).apply {
                text = if (isCustom) "${prof.name} ×" else prof.name
                isCheckable = true
                isChecked = prof.name.equals(working.activeMovementProfileName, ignoreCase = true)
                setOnClickListener {
                    working = store.applyMovementProfile(prof, working)
                    pathStyleChips[working.pathStyle]?.isChecked = true
                    modeChips[working.movementMode]?.isChecked = true
                    speedPresetChips[working.speedPreset]?.isChecked = true
                    applyPreview()
                    renderMovementProfiles()
                    toast("Applied ${prof.name}")
                }
                if (isCustom) {
                    setOnLongClickListener {
                        if (store.deleteMovementProfile(prof.name)) {
                            renderMovementProfiles()
                            toast("Deleted ${prof.name}")
                        }
                        true
                    }
                }
            })
        }
        movementProfileContainer.addView(chips)
    }

    private fun promptSaveSoundProfile() {
        val input = EditText(this).apply { hint = "Profile name (e.g. Cyber Soft)" }
        AlertDialog.Builder(this)
            .setTitle("Save Sound Profile")
            .setView(input)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val name = input.text.toString().trim().ifBlank { "Custom Sound" }
                store.saveSoundProfile(
                    CursorSoundProfile(
                        name = name,
                        masterVolume = working.soundMasterVolume,
                        volumes = working.soundVolumes,
                        style = working.soundStyle,
                        category = working.soundCategory,
                        assignments = working.soundAssignments,
                    ),
                )
                working = working.copy(activeSoundProfileName = name)
                store.save(working)
                renderSoundProfiles()
                toast("Saved \"$name\"")
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun renderSoundProfiles() {
        soundProfileContainer.removeAllViews()
        val chips = ChipGroup(this)
        store.soundProfiles().forEach { prof ->
            chips.addView(Chip(this).apply {
                text = prof.name
                isCheckable = true
                isChecked = prof.name == working.activeSoundProfileName
                setOnClickListener {
                    working = working.copy(
                        soundMasterVolume = prof.masterVolume,
                        soundVolumes = prof.volumes,
                        soundStyle = prof.style,
                        soundCategory = prof.category,
                        soundAssignments = prof.assignments,
                        activeSoundProfileName = prof.name,
                    )
                    store.save(working)
                    toast("Loaded ${prof.name}")
                    renderSoundProfiles()
                }
            })
        }
        soundProfileContainer.addView(chips)
    }

    private fun sectionCard(parent: LinearLayout, title: String): LinearLayout {
        parent.addView(TextView(this).apply {
            text = title.uppercase()
            typeface = ResourcesCompat.getFont(this@CursorStudioActivity, R.font.space_grotesk)
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(2), dp(16), dp(2), dp(6))
        })
        val c = card()
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        c.addView(b)
        parent.addView(c)
        return b
    }

    private fun hexField(parent: LinearLayout, label: String, value: String, onValid: (String) -> Unit): EditText {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            layoutParams = LinearLayout.LayoutParams(dp(120), -2)
        })
        val et = EditText(this).apply {
            setText(value)
            hint = "#RRGGBB"
            setTextColor(color(R.color.text))
            typeface = ResourcesCompat.getFont(this@CursorStudioActivity, R.font.jetbrains_mono)
            textSize = 13f
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            doAfterTextChanged {
                if (suppressHex) return@doAfterTextChanged
                val ok = com.jarvis.assistant.orb.OrbConfig.normalizeHex(it.toString(), "")
                if (ok.isNotEmpty()) onValid(ok)
            }
        }
        row.addView(et)
        parent.addView(row)
        return et
    }

    private fun sliderRow(
        parent: LinearLayout, title: String, value: Float, min: Float, max: Float,
        integer: Boolean = false, onChange: (Float) -> Unit,
    ) {
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val tv = TextView(this).apply {
            text = if (integer) value.toInt().toString() else String.format(java.util.Locale.US, "%.2f", value)
            typeface = ResourcesCompat.getFont(this@CursorStudioActivity, R.font.jetbrains_mono)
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

    private fun toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = MaterialSwitch(this).apply {
        text = label
        isChecked = checked
        setTextColor(color(R.color.text))
        minimumHeight = dp(48)
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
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
        textSize = 12f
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
        textSize = 12f
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
