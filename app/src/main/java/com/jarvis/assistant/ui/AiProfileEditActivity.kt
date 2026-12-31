package com.jarvis.assistant.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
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
import com.jarvis.assistant.Settings
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.persona.PersonalityConfig
import com.jarvis.assistant.profiles.AiProfile
import com.jarvis.assistant.profiles.AiProfileStore
import com.jarvis.assistant.profiles.BuiltInLogo
import com.jarvis.assistant.profiles.LogoType
import com.jarvis.assistant.voice.VoiceCatalog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.util.UUID

/**
 * Full "Create Your AI" editor allowing users to configure:
 * - Unrestricted custom name (or quick suggestion chips: Jarvis, Ultron, Friday, Vision, Nova, Atlas)
 * - Tagline, personality style, speaking language (Auto/English/Hindi/Hinglish)
 * - Voice selection linked to [VoiceCatalog]
 * - AI model selection linked to [Settings.profiles]
 * - Complete logo/avatar customizer (built-in icons, zero-permission Photo Picker upload, bg/icon HEX, size slider)
 * - Custom greeting and custom system instructions
 * - Direct link to Orb Studio for the profile's Orb design
 */
class AiProfileEditActivity : AppCompatActivity() {

    private lateinit var store: AiProfileStore
    private lateinit var settings: Settings
    private lateinit var draft: AiProfile
    private var isNew = false

    private lateinit var avatarPreview: FrameLayout
    private lateinit var orbPreview: ArcReactorView
    private lateinit var namePreview: TextView
    private lateinit var voiceButton: MaterialButton
    private lateinit var modelButton: MaterialButton
    private lateinit var logoBgField: EditText
    private lateinit var logoFgField: EditText

    private val photoPicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val savedName = store.importAvatar(uri, draft.id)
        if (savedName != null) {
            draft = draft.copy(logoType = LogoType.IMAGE, logoImagePath = savedName)
            updatePreviews()
            toast(getString(R.string.avatar_updated))
        } else {
            toast("Could not load image")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AiProfileStore(this)
        settings = Settings(this)

        val editId = intent.getStringExtra(EXTRA_PROFILE_ID)
        val existing = editId?.let { store.findById(it) }
        if (existing != null) {
            draft = existing
            isNew = false
        } else {
            draft = AiProfile(
                id = UUID.randomUUID().toString(),
                name = "",
                tagline = "Custom Assistant",
                language = PersonalityConfig.LANG_HI,
                voiceId = VoiceCatalog.DEFAULT_VOICE_ID,
                orbConfig = OrbConfig.SILVER_BLACK,
            )
            isNew = true
        }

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
        header.addView(TextView(this).apply {
            text = getString(if (isNew) R.string.create_ai_button else R.string.edit_ai_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Live preview card (Avatar + Orb)
        val previewCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        val previewRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        avatarPreview = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
        }
        previewRow.addView(avatarPreview)
        namePreview = TextView(this).apply {
            typeface = display
            textSize = 18f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14); marginEnd = dp(10) }
        }
        previewRow.addView(namePreview)
        orbPreview = ArcReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
            compact = true
            mode = ArcReactorView.Mode.IDLE
            contentDescription = getString(R.string.orb_studio_title)
            setOnClickListener { openOrbStudio() }
        }
        previewRow.addView(orbPreview)
        previewCard.addView(previewRow)
        root.addView(previewCard)

        // Identity Card
        val idCard = sectionCard(root, getString(R.string.section_identity))
        idCard.addView(label(getString(R.string.ai_name_label)))
        val nameInput = inputField(getString(R.string.ai_name_hint), draft.name).apply {
            doAfterTextChanged {
                draft = draft.copy(name = it.toString())
                namePreview.text = draft.name.ifBlank { "New AI" }
            }
        }
        idCard.addView(nameInput)

        // Quick name inspiration chips (unrestricted — user can type anything)
        val chipScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val nameChips = ChipGroup(this).apply { isSingleSelection = false }
        AiProfile.SUGGESTED_NAMES.forEach { sample ->
            nameChips.addView(Chip(this).apply {
                text = sample
                setOnClickListener { nameInput.setText(sample) }
            })
        }
        chipScroll.addView(nameChips)
        idCard.addView(chipScroll)

        idCard.addView(label(getString(R.string.ai_tagline_label)))
        idCard.addView(inputField("e.g. Personal Strategist", draft.tagline).apply {
            doAfterTextChanged { draft = draft.copy(tagline = it.toString()) }
        })

        // Personality & Language
        val personaCard = sectionCard(root, getString(R.string.personality_title))
        personaCard.addView(label(getString(R.string.speaking_language_label)))
        val langGroup = ChipGroup(this).apply { isSingleSelection = true }
        val langs = listOf(
            PersonalityConfig.LANG_AUTO to "Auto",
            PersonalityConfig.LANG_HI to "Hindi",
            PersonalityConfig.LANG_EN to "English",
            PersonalityConfig.LANG_HINGLISH to "Hinglish",
        )
        langs.forEach { (code, title) ->
            langGroup.addView(Chip(this).apply {
                text = title
                isCheckable = true
                isChecked = draft.language == code
                setOnClickListener { draft = draft.copy(language = code) }
            })
        }
        personaCard.addView(langGroup)

        personaCard.addView(label(getString(R.string.personality_style_label)))
        val styleGroup = ChipGroup(this).apply { isSingleSelection = true }
        val styles = listOf(
            PersonalityConfig.STYLE_CONCISE to "Concise",
            PersonalityConfig.STYLE_BALANCED to "Balanced",
            PersonalityConfig.STYLE_DETAILED to "Detailed",
            PersonalityConfig.STYLE_FRIENDLY to "Friendly",
        )
        styles.forEach { (code, title) ->
            styleGroup.addView(Chip(this).apply {
                text = title
                isCheckable = true
                isChecked = draft.personalityStyle == code
                setOnClickListener { draft = draft.copy(personalityStyle = code) }
            })
        }
        personaCard.addView(styleGroup)

        // Voice & AI Model
        val engineCard = sectionCard(root, getString(R.string.voice_and_model_label))
        engineCard.addView(label(getString(R.string.voice)))
        voiceButton = outlinedBtn(voiceDisplay(draft.voiceId)) { pickVoice() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(4) }
        }
        engineCard.addView(voiceButton)

        engineCard.addView(label(getString(R.string.model)))
        modelButton = outlinedBtn(modelDisplay(draft.modelId)) { pickModel() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(4) }
        }
        engineCard.addView(modelButton)

        engineCard.addView(tonalBtn(getString(R.string.customize_orb_button)) { openOrbStudio() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) }
        })

        // Logo Customization Card
        val logoCard = sectionCard(root, getString(R.string.logo_customization_title))
        logoCard.addView(label(getString(R.string.builtin_icons_label)))
        val iconGroup = ChipGroup(this).apply { isSingleSelection = true }
        BuiltInLogo.entries.forEach { icon ->
            iconGroup.addView(Chip(this).apply {
                text = icon.displayName
                isCheckable = true
                isChecked = draft.logoType == LogoType.BUILTIN && draft.logoIcon == icon
                setOnClickListener {
                    draft = draft.copy(logoType = LogoType.BUILTIN, logoIcon = icon)
                    updatePreviews()
                }
            })
        }
        logoCard.addView(iconGroup)

        logoCard.addView(tonalBtn(getString(R.string.upload_avatar_button)) {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        })

        val hexRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        val bgCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }
        }
        bgCol.addView(label(getString(R.string.logo_bg_hex_label)))
        logoBgField = inputField("#111111", draft.logoBgHex).apply {
            doAfterTextChanged {
                val parsed = OrbConfig.normalizeHex(it.toString(), "")
                if (parsed.isNotEmpty()) {
                    draft = draft.copy(logoBgHex = parsed)
                    updatePreviews()
                }
            }
        }
        bgCol.addView(logoBgField)

        val fgCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) }
        }
        fgCol.addView(label(getString(R.string.logo_fg_hex_label)))
        logoFgField = inputField("#E4E4E7", draft.logoIconHex).apply {
            doAfterTextChanged {
                val parsed = OrbConfig.normalizeHex(it.toString(), "")
                if (parsed.isNotEmpty()) {
                    draft = draft.copy(logoIconHex = parsed)
                    updatePreviews()
                }
            }
        }
        fgCol.addView(logoFgField)
        hexRow.addView(bgCol)
        hexRow.addView(fgCol)
        logoCard.addView(hexRow)

        logoCard.addView(label(getString(R.string.logo_size_label)))
        logoCard.addView(SeekBar(this).apply {
            max = 45
            progress = ((draft.logoSizeScale - 0.55f) * 100f).toInt().coerceIn(0, 45)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    draft = draft.copy(logoSizeScale = 0.55f + progress / 100f)
                    updatePreviews()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        })

        // Greeting & System Instructions
        val promptCard = sectionCard(root, getString(R.string.greeting_and_instructions_title))
        promptCard.addView(label(getString(R.string.custom_greeting_label)))
        promptCard.addView(inputField("e.g. नमस्ते! मैं तैयार हूँ।", draft.greeting).apply {
            doAfterTextChanged { draft = draft.copy(greeting = it.toString()) }
        })
        promptCard.addView(label(getString(R.string.system_instructions_label)))
        promptCard.addView(inputField("Describe behavior, tone, expertise…", draft.systemInstructions).apply {
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            doAfterTextChanged { draft = draft.copy(systemInstructions = it.toString()) }
        })

        // Save Actions
        val saveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) }
        }
        saveRow.addView(outlinedBtn(getString(R.string.save)) { saveAndClose(activate = false) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(6) }
        })
        saveRow.addView(primaryBtn(getString(R.string.save_and_activate)) { saveAndClose(activate = true) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1.3f).apply { marginStart = dp(6) }
        })
        root.addView(saveRow)

        setContentView(scroll)
        updatePreviews()
    }

    override fun onResume() {
        super.onResume()
        // If user returned from Orb Studio after customizing this profile's orb, pull the updated config.
        if (!isNew) {
            store.findById(draft.id)?.let { updated ->
                draft = draft.copy(orbConfig = updated.orbConfig)
                updatePreviews()
            }
        }
    }

    private fun openOrbStudio() {
        // Persist draft before entering Orb Studio so changes stay attached to this profile.
        val cleanName = draft.name.trim().ifBlank { "Custom AI" }
        draft = draft.copy(name = cleanName)
        store.save(draft, setActive = false)
        isNew = false
        startActivity(OrbStudioActivity.intent(this, draft.id))
    }

    private fun saveAndClose(activate: Boolean) {
        val cleanName = draft.name.trim()
        if (cleanName.isEmpty()) {
            toast(getString(R.string.ai_name_required))
            return
        }
        draft = draft.copy(name = cleanName)
        store.save(draft, setActive = activate)
        if (activate) {
            JarvisAccessibilityService.instance?.bubble?.refresh()
        }
        toast(getString(if (activate) R.string.switched_to_ai else R.string.profile_saved, cleanName))
        finish()
    }

    private fun pickVoice() {
        val voices = VoiceCatalog.ALL_VOICES
        val labels = voices.map { "${it.displayName} · ${it.languageLabel} (${it.gender.label})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.voice))
            .setItems(labels) { _, idx ->
                draft = draft.copy(voiceId = voices[idx].id)
                voiceButton.text = voiceDisplay(draft.voiceId)
            }
            .show()
    }

    private fun pickModel() {
        val savedModels = settings.profiles()
        val labels = mutableListOf(getString(R.string.follow_primary_model))
        val ids = mutableListOf("")
        savedModels.forEach { m ->
            labels.add("${m.name} (${m.model})")
            ids.add(m.id)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.model))
            .setItems(labels.toTypedArray()) { _, idx ->
                draft = draft.copy(modelId = ids[idx])
                modelButton.text = modelDisplay(draft.modelId)
            }
            .show()
    }

    private fun updatePreviews() {
        namePreview.text = draft.name.ifBlank { "New AI" }
        orbPreview.orbConfig = draft.orbConfig
        orbPreview.animate = !settings.lowPowerMode && !draft.orbConfig.disableAnimations
        AvatarRenderer.bindAvatar(this, avatarPreview, draft, store, 58)
    }

    private fun voiceDisplay(id: String): String =
        VoiceCatalog.findById(id)?.let { "${it.displayName} (${it.languageLabel})" } ?: "Default Voice"

    private fun modelDisplay(id: String): String =
        if (id.isBlank()) getString(R.string.follow_primary_model)
        else settings.profiles().firstOrNull { it.id == id }?.name ?: getString(R.string.follow_primary_model)

    private fun sectionCard(parent: LinearLayout, title: String): LinearLayout {
        parent.addView(TextView(this).apply {
            text = title.uppercase()
            typeface = ResourcesCompat.getFont(this@AiProfileEditActivity, R.font.space_grotesk)
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(2), dp(16), dp(2), dp(6))
        })
        val c = card()
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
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

    private fun inputField(hint: String, value: String) = EditText(this).apply {
        this.hint = hint
        setText(value)
        setTextColor(color(R.color.text))
        setHintTextColor(color(R.color.text_dim))
        textSize = 14f
        minimumHeight = dp(48)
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
        textSize = 13f
        setOnClickListener { onClick() }
    }

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        cornerRadius = dp(12)
        textSize = 13f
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
        textSize = 13f
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXTRA_PROFILE_ID = "profile_id"
        fun intent(context: Context, profileId: String?): Intent =
            Intent(context, AiProfileEditActivity::class.java).apply {
                if (profileId != null) putExtra(EXTRA_PROFILE_ID, profileId)
            }
    }
}
