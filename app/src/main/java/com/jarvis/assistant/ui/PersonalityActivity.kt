package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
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
import android.widget.HorizontalScrollView
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.persona.LanguageManager
import com.jarvis.assistant.persona.LanguagePreference
import com.jarvis.assistant.persona.PersonalityConfig
import com.jarvis.assistant.voice.WakePhrase
import java.util.Calendar

/**
 * Configure the assistant's name, language (English / Hindi / Hinglish), tone,
 * custom greeting, and persistent personality instructions shared across every AI model.
 */
class PersonalityActivity : AppCompatActivity() {
    private lateinit var settings: Settings
    private lateinit var previewText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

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
            text = getString(R.string.personality_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = "Applies consistently across cloud and on-device models, supporting English, Hindi, and Hinglish."
            textSize = 13f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), 0, dp(4), dp(14))
        })

        // Preview card
        val previewCard = card()
        val pb = body(previewCard)
        pb.addView(label("Greeting preview"))
        previewText = TextView(this).apply {
            typeface = mono
            textSize = 12f
            setTextColor(color(R.color.accent_silver))
            setPadding(0, dp(4), 0, 0)
        }
        pb.addView(previewText)
        root.addView(previewCard)

        // Identity card
        val idCard = card()
        val ib = body(idCard)
        ib.addView(label("Assistant name"))
        val nameInput = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(32))
            hint = "Jarvis"
            setText(settings.assistantName)
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            doAfterTextChanged {
                settings.assistantName = it.toString()
                updatePreview()
            }
        }
        ib.addView(nameInput)

        ib.addView(label("Response language (Hindi-First Default)"))
        val customLangInput = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(160))
            hint = "e.g. Marathi, Tamil, or Hindi with English code terms"
            setText(settings.customLanguageNote)
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            visibility = if (settings.responseLanguage == PersonalityConfig.LANG_CUSTOM) android.view.View.VISIBLE else android.view.View.GONE
            doAfterTextChanged {
                settings.customLanguageNote = it.toString()
                LanguageManager.setPreference(context, LanguagePreference.fromId(settings.responseLanguage), it.toString())
            }
        }
        val langChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            addChoice("Hindi (Default)", PersonalityConfig.LANG_HI)
            addChoice("English", PersonalityConfig.LANG_EN)
            addChoice("Hinglish", PersonalityConfig.LANG_HINGLISH)
            addChoice("Auto Detect", PersonalityConfig.LANG_AUTO)
            addChoice("Custom", PersonalityConfig.LANG_CUSTOM)
            select(settings.responseLanguage)
            setOnCheckedStateChangeListener { _, _ ->
                val chosen = selectedTag ?: PersonalityConfig.LANG_HI
                LanguageManager.setPreference(context, LanguagePreference.fromId(chosen), settings.customLanguageNote)
                customLangInput.visibility = if (chosen == PersonalityConfig.LANG_CUSTOM) android.view.View.VISIBLE else android.view.View.GONE
                updatePreview()
            }
        }
        ib.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(langChips) })
        ib.addView(customLangInput)

        ib.addView(label("Response style"))
        val styleChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            addChoice("Concise", PersonalityConfig.STYLE_CONCISE)
            addChoice("Balanced", PersonalityConfig.STYLE_BALANCED)
            addChoice("Detailed", PersonalityConfig.STYLE_DETAILED)
            addChoice("Friendly", PersonalityConfig.STYLE_FRIENDLY)
            select(settings.responseStyle)
            setOnCheckedStateChangeListener { _, _ ->
                settings.responseStyle = selectedTag ?: PersonalityConfig.STYLE_BALANCED
            }
        }
        ib.addView(styleChips)
        root.addView(idCard)

        // Custom greeting & instructions card
        val instCard = card()
        val cb = body(instCard)
        cb.addView(label("Custom greeting (optional)"))
        cb.addView(EditText(this).apply {
            filters = arrayOf(InputFilter.LengthFilter(160))
            hint = "Leave blank for automatic time-of-day greeting"
            setText(settings.customGreeting)
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            doAfterTextChanged {
                settings.customGreeting = it.toString()
                updatePreview()
            }
        })

        cb.addView(label("Personality instructions"))
        cb.addView(EditText(this).apply {
            filters = arrayOf(InputFilter.LengthFilter(600))
            minLines = 3
            hint = "e.g. Address me by name, keep quick answers under 2 sentences, explain Android steps clearly."
            setText(settings.personalityInstructions)
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            doAfterTextChanged { settings.personalityInstructions = it.toString() }
        })
        root.addView(instCard)

        val wakeCard = card()
        val wb = body(wakeCard)
        wb.addView(label("Wake phrase (local Sherpa-ONNX KWS)"))
        val wakeChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            WakePhrase.PRESETS.forEach { preset -> addChoice(preset, preset) }
            val current = settings.wakePromptPhrase
            select(if (current in WakePhrase.PRESETS) current else WakePhrase.DEFAULT)
            setOnCheckedStateChangeListener { _, _ ->
                val chosen = selectedTag ?: WakePhrase.DEFAULT
                settings.customWakePhrase = if (chosen == WakePhrase.DEFAULT) "" else chosen
            }
        }
        wb.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(wakeChips) })
        wb.addView(TextView(this).apply {
            text = "Runs locally with a visible microphone notification. Android may restrict wake-word listening after force-stop or under aggressive OEM battery savers."
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(4), 0, 0)
        })
        root.addView(wakeCard)

        root.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Open Voice Studio"
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            setOnClickListener { startActivity(android.content.Intent(context, VoiceStudioActivity::class.java)) }
        })

        root.addView(MaterialButton(this).apply {
            text = getString(R.string.done)
            isAllCaps = false
            backgroundTintList = ColorStateList.valueOf(color(R.color.accent))
            setTextColor(color(R.color.on_accent))
            cornerRadius = dp(12)
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            setOnClickListener {
                Toast.makeText(context, "Personality saved", Toast.LENGTH_SHORT).show()
                finish()
            }
        })

        updatePreview()
        setContentView(scroll)
        scroll.padForSystemBars()
    }

    private fun updatePreview() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        previewText.text = "“${PersonalityConfig.fromSettings(settings).greetingForHour(hour)}”"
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
