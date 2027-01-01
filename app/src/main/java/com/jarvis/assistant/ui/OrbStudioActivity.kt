package com.jarvis.assistant.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.orb.OrbBorderStyle
import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.orb.OrbDesign
import com.jarvis.assistant.orb.OrbShape
import com.jarvis.assistant.profiles.AiProfileStore
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * Advanced Orb Studio providing real-time interactive preview and full control over:
 * - 16 distinct Orb designs (with live miniature previews)
 * - 7 structural shapes & 5 border styles
 * - Color presets + custom HEX inputs (Primary, Secondary, Glow, Gradient, Background)
 * - Appearance sliders (size, transparency, glow, particle density, light, shadow)
 * - Animation sliders (animation speed, rotation speed, pulse, particle drift, waveform response)
 * - Voice-state preview toggles (Idle, Listening, Thinking, Speaking, Executing, Error)
 * - Live amplitude test slider & Disable Animations toggle
 * - Save custom Orb presets, Reset, and Apply to Profile
 */
class OrbStudioActivity : AppCompatActivity() {

    private lateinit var store: AiProfileStore
    private lateinit var settings: Settings
    private lateinit var targetProfileId: String
    private lateinit var workingConfig: OrbConfig

    private lateinit var heroOrb: ArcReactorView
    private lateinit var designLabel: TextView
    private lateinit var savedContainer: LinearLayout
    private lateinit var designCards: MutableList<Pair<OrbDesign, MaterialCardView>>

    private lateinit var primaryHexInput: EditText
    private lateinit var secondaryHexInput: EditText
    private lateinit var glowHexInput: EditText
    private lateinit var gradientHexInput: EditText
    private lateinit var bgHexInput: EditText
    private var suppressHexWatchers = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AiProfileStore(this)
        settings = Settings(this)

        val requestedId = intent.getStringExtra(EXTRA_PROFILE_ID)
        val profile = store.findById(requestedId) ?: store.activeProfile()
        targetProfileId = profile.id
        workingConfig = profile.orbConfig
        designCards = mutableListOf()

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
            text = getString(R.string.orb_studio_title)
            typeface = display
            textSize = 24f
            setTextColor(color(R.color.text))
        })
        titleCol.addView(TextView(this).apply {
            text = "Customizing ${profile.name}"
            textSize = 12f
            setTextColor(color(R.color.text_dim))
        })
        header.addView(titleCol)
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Live Interactive Hero Orb Preview Card
        val heroCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        val heroBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(18), dp(16), dp(14))
        }
        heroOrb = ArcReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(196), dp(196))
            mode = ArcReactorView.Mode.IDLE
            orbConfig = workingConfig
            contentDescription = getString(R.string.orb_studio_title)
        }
        heroBody.addView(heroOrb)

        designLabel = TextView(this).apply {
            typeface = display
            textSize = 15f
            setTextColor(color(R.color.text))
            setPadding(0, dp(8), 0, dp(4))
        }
        heroBody.addView(designLabel)

        // State Preview Chips
        val stateGroup = ChipGroup(this).apply { isSingleSelection = true }
        val states = listOf(
            ArcReactorView.Mode.IDLE to "Idle",
            ArcReactorView.Mode.LISTENING to "Listening",
            ArcReactorView.Mode.THINKING to "Thinking",
            ArcReactorView.Mode.SPEAKING to "Speaking",
            ArcReactorView.Mode.EXECUTING to "Executing",
            ArcReactorView.Mode.ERROR to "Error",
        )
        states.forEach { (m, title) ->
            stateGroup.addView(Chip(this).apply {
                text = title
                isCheckable = true
                isChecked = m == ArcReactorView.Mode.IDLE
                setOnClickListener { heroOrb.mode = m }
            })
        }
        heroBody.addView(stateGroup)

        // Simulated voice/audio response tester
        heroBody.addView(label("Test voice amplitude response"))
        heroBody.addView(SeekBar(this).apply {
            max = 100
            progress = 20
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    heroOrb.amplitude = progress / 100f
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })
        heroCard.addView(heroBody)
        root.addView(heroCard)

        // Primary Save / Preset Actions
        val topActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        topActions.addView(primaryBtn(getString(R.string.apply_orb)) {
            store.updateOrb(workingConfig, targetProfileId)
            JarvisAccessibilityService.instance?.bubble?.refresh()
            toast(getString(R.string.orb_applied))
            finish()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.3f).apply { marginEnd = dp(6) }
        })
        topActions.addView(tonalBtn(getString(R.string.save_preset)) { promptSavePreset() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        })
        topActions.addView(outlinedBtn(getString(R.string.reset)) {
            workingConfig = OrbConfig.SILVER_BLACK
            syncHexInputs()
            refreshPreview()
            toast(getString(R.string.orb_reset))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.8f)
        })
        root.addView(topActions)

        // 15-Style Design Library Grid
        root.addView(sectionHeader(getString(R.string.orb_design_library)))
        val grid = GridLayout(this).apply {
            columnCount = 3
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        OrbDesign.entries.forEach { design ->
            val tile = buildDesignTile(design)
            designCards.add(design to tile)
            grid.addView(tile)
        }
        root.addView(grid)

        // 7 Shapes & 5 Borders
        val shapeCard = sectionCard(root, getString(R.string.orb_shapes_title))
        val shapeGroup = ChipGroup(this).apply { isSingleSelection = true }
        OrbShape.entries.forEach { shape ->
            shapeGroup.addView(Chip(this).apply {
                text = shape.displayName
                isCheckable = true
                isChecked = workingConfig.shape == shape
                setOnClickListener {
                    workingConfig = workingConfig.copy(shape = shape)
                    refreshPreview()
                }
            })
        }
        shapeCard.addView(shapeGroup)

        shapeCard.addView(label(getString(R.string.orb_border_title)))
        val borderGroup = ChipGroup(this).apply { isSingleSelection = true }
        OrbBorderStyle.entries.forEach { border ->
            borderGroup.addView(Chip(this).apply {
                text = border.displayName
                isCheckable = true
                isChecked = workingConfig.borderStyle == border
                setOnClickListener {
                    workingConfig = workingConfig.copy(borderStyle = border)
                    refreshPreview()
                }
            })
        }
        shapeCard.addView(borderGroup)

        // Colors & Custom HEX Inputs
        val colorCard = sectionCard(root, getString(R.string.orb_colors_title))
        val presetGroup = ChipGroup(this).apply { isSingleSelection = false }
        OrbConfig.COLOR_PRESETS.forEach { (title, pHex, sHex) ->
            presetGroup.addView(Chip(this).apply {
                text = title
                setOnClickListener {
                    workingConfig = workingConfig.copy(
                        primaryHex = pHex,
                        secondaryHex = sHex,
                        glowHex = pHex,
                    )
                    syncHexInputs()
                    refreshPreview()
                }
            })
        }
        colorCard.addView(presetGroup)

        primaryHexInput = hexRow(colorCard, "Primary HEX", workingConfig.primaryHex) {
            workingConfig = workingConfig.copy(primaryHex = it)
            refreshPreview()
        }
        secondaryHexInput = hexRow(colorCard, "Secondary HEX", workingConfig.secondaryHex) {
            workingConfig = workingConfig.copy(secondaryHex = it)
            refreshPreview()
        }
        glowHexInput = hexRow(colorCard, "Glow HEX", workingConfig.glowHex) {
            workingConfig = workingConfig.copy(glowHex = it)
            refreshPreview()
        }
        gradientHexInput = hexRow(colorCard, "Gradient HEX", workingConfig.gradientHex) {
            workingConfig = workingConfig.copy(gradientHex = it)
            refreshPreview()
        }
        bgHexInput = hexRow(colorCard, "Background HEX", workingConfig.backgroundHex) {
            workingConfig = workingConfig.copy(backgroundHex = it)
            refreshPreview()
        }

        // Appearance Sliders
        val appearCard = sectionCard(root, getString(R.string.orb_appearance_title))
        sliderRow(appearCard, "Orb size", workingConfig.sizeScale, 0.55f, 1.0f) {
            workingConfig = workingConfig.copy(sizeScale = it); refreshPreview()
        }
        sliderRow(appearCard, "Transparency", workingConfig.transparency, 0.25f, 1.0f) {
            workingConfig = workingConfig.copy(transparency = it); refreshPreview()
        }
        sliderRow(appearCard, "Glow intensity", workingConfig.glowIntensity, 0f, 1.5f) {
            workingConfig = workingConfig.copy(glowIntensity = it); refreshPreview()
        }
        sliderRow(appearCard, "Particle density", workingConfig.particleDensity, 0f, 1f) {
            workingConfig = workingConfig.copy(particleDensity = it); refreshPreview()
        }
        sliderRow(appearCard, "Light intensity", workingConfig.lightIntensity, 0f, 1.5f) {
            workingConfig = workingConfig.copy(lightIntensity = it); refreshPreview()
        }
        sliderRow(appearCard, "Shadow intensity", workingConfig.shadowIntensity, 0f, 1f) {
            workingConfig = workingConfig.copy(shadowIntensity = it); refreshPreview()
        }

        // Animation Sliders
        val animCard = sectionCard(root, getString(R.string.orb_animation_title))
        sliderRow(animCard, "Animation speed", workingConfig.animationSpeed, 0.2f, 2.5f) {
            workingConfig = workingConfig.copy(animationSpeed = it); refreshPreview()
        }
        sliderRow(animCard, "Rotation speed", workingConfig.rotationSpeed, 0f, 2.5f) {
            workingConfig = workingConfig.copy(rotationSpeed = it); refreshPreview()
        }
        sliderRow(animCard, "Pulse intensity", workingConfig.pulseIntensity, 0f, 2.0f) {
            workingConfig = workingConfig.copy(pulseIntensity = it); refreshPreview()
        }
        sliderRow(animCard, "Particle movement", workingConfig.particleMovement, 0f, 2.0f) {
            workingConfig = workingConfig.copy(particleMovement = it); refreshPreview()
        }
        sliderRow(animCard, "Waveform response", workingConfig.waveformResponse, 0f, 2.0f) {
            workingConfig = workingConfig.copy(waveformResponse = it); refreshPreview()
        }
        animCard.addView(MaterialSwitch(this).apply {
            text = getString(R.string.disable_orb_animations)
            isChecked = workingConfig.disableAnimations
            setTextColor(color(R.color.text))
            minimumHeight = dp(48)
            setOnCheckedChangeListener { _, checked ->
                workingConfig = workingConfig.copy(disableAnimations = checked)
                refreshPreview()
            }
        })

        // Saved Custom Orb Designs
        root.addView(sectionHeader(getString(R.string.saved_orbs_title)))
        savedContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(savedContainer)

        setContentView(scroll)
        refreshPreview()
        renderSavedDesigns()
    }

    private fun buildDesignTile(design: OrbDesign): MaterialCardView {
        val c = card().apply {
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            layoutParams = lp
            isClickable = true
            isFocusable = true
            setOnClickListener {
                workingConfig = workingConfig.copy(
                    design = design,
                    primaryHex = design.primaryDefault,
                    secondaryHex = design.secondaryDefault,
                    glowHex = design.glowDefault,
                )
                syncHexInputs()
                refreshPreview()
            }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }
        val thumb = ArcReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
            compact = true
            animate = false
            mode = ArcReactorView.Mode.IDLE
            orbConfig = OrbConfig(
                design = design,
                shape = OrbShape.CIRCLE,
                primaryHex = design.primaryDefault,
                secondaryHex = design.secondaryDefault,
                glowHex = design.glowDefault,
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        box.addView(thumb)
        box.addView(TextView(this).apply {
            text = design.displayName.replace(" Orb", "").replace(" Sphere", "")
            textSize = 11f
            setTextColor(color(R.color.text))
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, dp(4), 0, 0)
        })
        c.addView(box)
        return c
    }

    private fun promptSavePreset() {
        val nameInput = EditText(this).apply {
            hint = "Design name (e.g. Midnight Pulse)"
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.save_preset))
            .setView(nameInput)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val label = nameInput.text.toString().trim().ifBlank { workingConfig.design.displayName }
                store.saveOrbDesign(label, workingConfig)
                renderSavedDesigns()
                toast("Saved \"$label\"")
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun renderSavedDesigns() {
        savedContainer.removeAllViews()
        val list = store.savedOrbDesigns()
        if (list.isEmpty()) {
            savedContainer.addView(TextView(this).apply {
                text = getString(R.string.no_saved_orbs)
                textSize = 12f
                setTextColor(color(R.color.text_dim))
                setPadding(dp(2), dp(4), dp(2), dp(8))
            })
            return
        }
        list.forEach { saved ->
            val c = card().apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            row.addView(ArcReactorView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                compact = true
                animate = false
                mode = ArcReactorView.Mode.IDLE
                orbConfig = saved.config
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            row.addView(TextView(this).apply {
                text = "${saved.name}\n${saved.config.design.displayName} · ${saved.config.shape.displayName}"
                textSize = 12f
                setTextColor(color(R.color.text))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) }
            })
            row.addView(outlinedBtn("Load") {
                workingConfig = saved.config
                syncHexInputs()
                refreshPreview()
            })
            row.addView(outlinedBtn("×") {
                store.deleteOrbDesign(saved.id)
                renderSavedDesigns()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) }
                contentDescription = getString(R.string.delete)
            })
            c.addView(row)
            savedContainer.addView(c)
        }
    }

    private fun refreshPreview() {
        val norm = workingConfig.normalized()
        workingConfig = norm
        heroOrb.orbConfig = norm
        heroOrb.animate = !settings.lowPowerMode && !norm.disableAnimations
        designLabel.text = "${norm.design.displayName} · ${norm.shape.displayName}"
        designCards.forEach { (design, cardView) ->
            val selected = design == norm.design
            cardView.strokeColor = color(if (selected) R.color.accent else R.color.stroke)
            cardView.strokeWidth = dp(if (selected) 2 else 1)
        }
    }

    private fun syncHexInputs() {
        suppressHexWatchers = true
        primaryHexInput.setText(workingConfig.primaryHex)
        secondaryHexInput.setText(workingConfig.secondaryHex)
        glowHexInput.setText(workingConfig.glowHex)
        gradientHexInput.setText(workingConfig.gradientHex)
        bgHexInput.setText(workingConfig.backgroundHex)
        suppressHexWatchers = false
    }

    private fun hexRow(parent: LinearLayout, title: String, initial: String, onValid: (String) -> Unit): EditText {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            layoutParams = LinearLayout.LayoutParams(dp(120), -2)
        })
        val field = EditText(this).apply {
            setText(initial)
            hint = "#RRGGBB"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            typeface = ResourcesCompat.getFont(this@OrbStudioActivity, R.font.jetbrains_mono)
            textSize = 13f
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            doAfterTextChanged {
                if (suppressHexWatchers) return@doAfterTextChanged
                val valid = OrbConfig.normalizeHex(it.toString(), "")
                if (valid.isNotEmpty()) onValid(valid)
            }
        }
        row.addView(field)
        parent.addView(row)
        return field
    }

    private fun sliderRow(parent: LinearLayout, title: String, current: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val valView = TextView(this).apply {
            text = String.format(java.util.Locale.US, "%.2f", current)
            typeface = ResourcesCompat.getFont(this@OrbStudioActivity, R.font.jetbrains_mono)
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
        }
        header.addView(TextView(this).apply {
            text = title
            textSize = 12f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(valView)
        parent.addView(header)
        parent.addView(SeekBar(this).apply {
            this.max = 100
            progress = (((current - min) / (max - min)) * 100f).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = min + (progress / 100f) * (max - min)
                    valView.text = String.format(java.util.Locale.US, "%.2f", v)
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase()
        typeface = ResourcesCompat.getFont(this@OrbStudioActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(2), dp(18), dp(2), dp(6))
    }

    private fun sectionCard(parent: LinearLayout, title: String): LinearLayout {
        parent.addView(sectionHeader(title))
        val c = card()
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        c.addView(b)
        parent.addView(c)
        return b
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(color(R.color.text_dim))
        setPadding(0, dp(8), 0, dp(2))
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
        setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXTRA_PROFILE_ID = "profile_id"
        fun intent(context: Context, profileId: String? = null): Intent =
            Intent(context, OrbStudioActivity::class.java).apply {
                if (profileId != null) putExtra(EXTRA_PROFILE_ID, profileId)
            }
    }
}
