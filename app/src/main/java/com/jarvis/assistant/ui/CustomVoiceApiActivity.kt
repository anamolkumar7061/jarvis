package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.voice.CloudVoice
import com.jarvis.assistant.voice.CustomVoiceApiProfile
import com.jarvis.assistant.voice.VoiceApiAdapter
import com.jarvis.assistant.voice.VoiceProviderManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.concurrent.Executors

/**
 * Multi-profile Custom Voice API manager (v0.5.0).
 * Stores keys encrypted via Android Keystore ([VoiceProviderManager]), never exposes full keys,
 * supports live endpoint testing via [CloudVoice.testConnection], preview playback, enable/disable,
 * default selection, edit, and delete.
 */
class CustomVoiceApiActivity : AppCompatActivity() {

    private lateinit var manager: VoiceProviderManager
    private lateinit var settings: Settings
    private lateinit var cloudVoice: CloudVoice
    private lateinit var listBox: LinearLayout
    private lateinit var summaryText: TextView
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "voice-api-test").apply { isDaemon = true } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = VoiceProviderManager.get(this)
        settings = Settings(this)
        cloudVoice = CloudVoice()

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

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.custom_voice_api_title)
            typeface = display
            textSize = 20f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        topBar.addView(primaryBtn("Add API") { showEditDialog(null) })
        root.addView(topBar)

        // Honest overview + security card
        val infoCard = card()
        val infoBody = body(infoCard)
        summaryText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
        }
        infoBody.addView(summaryText)
        infoBody.addView(TextView(this).apply {
            text = "All API keys are encrypted with Android Keystore and shown masked only. " +
                "For production Google Cloud TTS or paid providers, prefer a restricted API key or your own HTTPS proxy backend. " +
                "Offline Piper/Kokoro/Device TTS never calls these APIs unless selected."
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(6), 0, dp(8))
        })
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeRow.addView(outlinedBtn("Use Active Custom Profile") {
            val def = manager.defaultProfile()
            if (def == null) {
                Toast.makeText(this@CustomVoiceApiActivity, "Add and enable a profile first.", Toast.LENGTH_SHORT).show()
            } else {
                settings.voiceEngine = "custom_profile"
                Toast.makeText(this@CustomVoiceApiActivity, "Active voice engine: ${def.name}", Toast.LENGTH_SHORT).show()
                render()
            }
        }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) } })
        modeRow.addView(outlinedBtn("Use Offline") {
            settings.voiceEngine = "kokoro"
            Toast.makeText(this@CustomVoiceApiActivity, "Switched back to offline voice engine.", Toast.LENGTH_SHORT).show()
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 0.7f).apply { marginStart = dp(4) } })
        infoBody.addView(modeRow)
        root.addView(infoCard)

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)

        setContentView(scroll)
        scroll.padForSystemBars()
        render()
    }

    override fun onDestroy() {
        cloudVoice.stop()
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun render() {
        val profiles = manager.allProfiles()
        val usingCustom = settings.voiceEngine == "custom_profile"
        val def = manager.defaultProfile()
        summaryText.text = buildString {
            append("${profiles.size} profile(s) · ${profiles.count { it.enabled }} enabled")
            append(" · Engine: ")
            append(if (usingCustom && def != null) "CUSTOM (${def.name})" else settings.voiceEngine.uppercase())
        }

        listBox.removeAllViews()
        if (profiles.isEmpty()) {
            val empty = card()
            val b = body(empty)
            b.addView(TextView(this).apply {
                text = "No custom voice APIs configured yet."
                typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
                textSize = 15f
                setTextColor(color(R.color.text))
            })
            b.addView(TextView(this).apply {
                text = "Add OpenAI-compatible TTS, ElevenLabs, Google Cloud TTS, Fish Audio, or your own HTTPS / localhost TTS server."
                textSize = 12f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(4), 0, dp(10))
            })
            b.addView(primaryBtn("Add Custom Voice API") { showEditDialog(null) })
            listBox.addView(empty)
            return
        }

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        profiles.forEach { profile ->
            val c = card()
            val b = body(c)

            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(TextView(this).apply {
                text = profile.name
                typeface = display
                textSize = 15f
                setTextColor(color(if (profile.enabled) R.color.text else R.color.text_dim))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            val badge = when {
                !profile.enabled -> "DISABLED"
                profile.isDefault && usingCustom -> "ACTIVE"
                profile.isDefault -> "DEFAULT"
                else -> profile.adapter.label.uppercase().take(12)
            }
            head.addView(TextView(this).apply {
                text = badge
                typeface = mono
                textSize = 10f
                setTextColor(color(if (profile.isDefault && profile.enabled) R.color.ok else R.color.accent_silver))
                setBackgroundResource(R.drawable.bg_pill)
                setPadding(dp(8), dp(4), dp(8), dp(4))
            })
            b.addView(head)

            b.addView(TextView(this).apply {
                text = "${profile.adapter.label} · ${profile.model} · Voice: ${profile.voiceId.ifBlank { "default" }} (${profile.languageCode})"
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.accent_silver))
                setPadding(0, dp(4), 0, dp(2))
            })
            b.addView(TextView(this).apply {
                text = "${profile.baseUrl}\nKey: ${profile.maskedKey()}" +
                    if (!profile.isSecureEndpoint()) "  ⚠ Requires HTTPS or 127.0.0.1" else ""
                typeface = mono
                textSize = 10f
                setTextColor(color(if (profile.isSecureEndpoint()) R.color.text_dim else R.color.danger))
                setPadding(0, 0, 0, dp(6))
            })

            val statusLine = TextView(this).apply {
                typeface = mono
                textSize = 10f
                setTextColor(color(R.color.accent_silver))
                visibility = View.GONE
                setPadding(0, 0, 0, dp(6))
            }
            b.addView(statusLine)

            b.addView(MaterialSwitch(this).apply {
                text = if (profile.enabled) "Enabled" else "Disabled"
                isChecked = profile.enabled
                setTextColor(color(R.color.text))
                setOnCheckedChangeListener { _, checked ->
                    manager.setEnabled(profile.id, checked)
                    render()
                }
            })

            val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row1.addView(outlinedBtn("Test") {
                statusLine.visibility = View.VISIBLE
                statusLine.setTextColor(color(R.color.accent_silver))
                statusLine.text = "Testing endpoint…"
                worker.execute {
                    val result = cloudVoice.testConnection(profile.toCloudConfig(), "Jarvis test")
                    runOnUiThread {
                        statusLine.visibility = View.VISIBLE
                        result.onSuccess { ms ->
                            statusLine.setTextColor(color(R.color.ok))
                            statusLine.text = "✓ Connected · HTTP 200 in $ms ms"
                        }.onFailure { err ->
                            statusLine.setTextColor(color(R.color.danger))
                            statusLine.text = "✗ ${err.message ?: "Connection failed"}"
                        }
                    }
                }
            }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) } })

            row1.addView(outlinedBtn("Preview") {
                statusLine.visibility = View.VISIBLE
                statusLine.setTextColor(color(R.color.accent_silver))
                statusLine.text = "Playing sample…"
                val sample = if (profile.languageCode.startsWith("hi")) "नमस्ते, मैं जार्विस हूँ।" else "Hello, Jarvis voice profile ready."
                cloudVoice.speak(
                    config = profile.toCloudConfig(),
                    text = sample,
                    speed = 1.0f,
                    onDone = {
                        statusLine.setTextColor(color(R.color.ok))
                        statusLine.text = "✓ Sample played."
                    },
                    onFail = { err ->
                        statusLine.setTextColor(color(R.color.danger))
                        statusLine.text = "✗ $err"
                    },
                )
            }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4); marginEnd = dp(4) } })

            row1.addView(primaryBtn(if (profile.isDefault && usingCustom) "Active" else "Set Default") {
                manager.setDefault(profile.id)
                manager.setEnabled(profile.id, true)
                settings.voiceEngine = "custom_profile"
                Toast.makeText(this@CustomVoiceApiActivity, "${profile.name} set as active voice", Toast.LENGTH_SHORT).show()
                render()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1.15f).apply { marginStart = dp(4) } })
            b.addView(row1)

            val row2 = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(4), 0, 0)
            }
            row2.addView(outlinedBtn("Edit") { showEditDialog(profile) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) }
            })
            row2.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = getString(R.string.delete)
                setTextColor(color(R.color.danger))
                layoutParams = LinearLayout.LayoutParams(0, -2, 0.8f).apply { marginStart = dp(4) }
                setOnClickListener {
                    MaterialAlertDialogBuilder(this@CustomVoiceApiActivity)
                        .setTitle("Delete ${profile.name}?")
                        .setMessage("Removes this voice API profile and its Keystore-encrypted key.")
                        .setPositiveButton(R.string.delete) { _, _ ->
                            manager.deleteProfile(profile.id)
                            if (manager.defaultProfile() == null && settings.voiceEngine == "custom_profile") {
                                settings.voiceEngine = "kokoro"
                            }
                            render()
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            })
            b.addView(row2)
            listBox.addView(c)
        }
    }

    private fun showEditDialog(existing: CustomVoiceApiProfile?) {
        val scroll = ScrollView(this)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        scroll.addView(form)

        var selectedAdapter = existing?.adapter ?: VoiceApiAdapter.OPENAI_COMPATIBLE
        form.addView(fieldLabel("Adapter"))
        val adapterChips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            VoiceApiAdapter.entries.forEach { addChoice(it.label, it.id) }
            select(selectedAdapter.id)
        }
        form.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(adapterChips) })

        val nameInput = field("Profile name (e.g. My ElevenLabs Hindi)", existing?.name.orEmpty())
        val urlInput = field("Base URL (HTTPS or http://127.0.0.1)", existing?.baseUrl ?: selectedAdapter.defaultBaseUrl)
        val keyInput = field(
            if (existing != null && existing.apiKey.isNotEmpty()) "Leave blank to keep ${existing.maskedKey()}" else "API key (stored in Keystore)",
            "",
        ).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val modelInput = field("Model ID", existing?.model ?: selectedAdapter.defaultModel)
        val voiceInput = field("Voice ID / Name", existing?.voiceId ?: selectedAdapter.defaultVoice)
        val langInput = field("Language code (e.g. hi-IN, en-US)", existing?.languageCode ?: "hi-IN")
        val makeDefault = MaterialSwitch(this).apply {
            text = "Set as default custom voice"
            isChecked = existing?.isDefault ?: (manager.allProfiles().isEmpty())
            setTextColor(color(R.color.text))
        }

        adapterChips.setOnCheckedStateChangeListener { _, _ ->
            val next = VoiceApiAdapter.fromId(adapterChips.selectedTag)
            if (existing == null && next != selectedAdapter) {
                if (urlInput.text.toString() == selectedAdapter.defaultBaseUrl || urlInput.text.isBlank()) {
                    urlInput.setText(next.defaultBaseUrl)
                }
                if (modelInput.text.toString() == selectedAdapter.defaultModel || modelInput.text.isBlank()) {
                    modelInput.setText(next.defaultModel)
                }
                if (voiceInput.text.toString() == selectedAdapter.defaultVoice || voiceInput.text.isBlank()) {
                    voiceInput.setText(next.defaultVoice)
                }
            }
            selectedAdapter = next
        }

        form.addView(fieldLabel("Name")); form.addView(nameInput)
        form.addView(fieldLabel("Base URL")); form.addView(urlInput)
        form.addView(fieldLabel("API Key")); form.addView(keyInput)
        form.addView(fieldLabel("Model")); form.addView(modelInput)
        form.addView(fieldLabel("Voice ID")); form.addView(voiceInput)
        form.addView(fieldLabel("Language")); form.addView(langInput)
        form.addView(makeDefault)

        MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "Add Custom Voice API" else "Edit ${existing.name}")
            .setView(scroll)
            .setPositiveButton(R.string.save) { _, _ ->
                val url = urlInput.text.toString().trim().ifBlank { selectedAdapter.defaultBaseUrl }
                if (!com.jarvis.assistant.ai.Endpoints.secure(url)) {
                    Toast.makeText(this, "Use HTTPS or http://127.0.0.1 for endpoint security.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val newKey = keyInput.text.toString().trim()
                val keptKey = if (newKey.isNotEmpty()) newKey else existing?.apiKey.orEmpty()
                val profile = CustomVoiceApiProfile(
                    id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                    name = nameInput.text.toString().trim().ifBlank { selectedAdapter.label },
                    adapter = selectedAdapter,
                    baseUrl = url,
                    apiKey = keptKey,
                    model = modelInput.text.toString().trim().ifBlank { selectedAdapter.defaultModel },
                    voiceId = voiceInput.text.toString().trim().ifBlank { selectedAdapter.defaultVoice },
                    languageCode = langInput.text.toString().trim().ifBlank { "hi-IN" },
                    enabled = existing?.enabled ?: true,
                    isDefault = makeDefault.isChecked,
                )
                manager.saveProfile(profile)
                if (makeDefault.isChecked) settings.voiceEngine = "custom_profile"
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun fieldLabel(text: String) = TextView(this).apply {
        this.text = text
        textSize = 11f
        setTextColor(color(R.color.text_dim))
        setPadding(0, dp(8), 0, dp(2))
    }

    private fun field(hintText: String, value: String) = EditText(this).apply {
        hint = hintText
        setText(value)
        setSingleLine()
        textSize = 13f
        setTextColor(color(R.color.text))
        setHintTextColor(color(R.color.text_dim))
        setBackgroundResource(R.drawable.bg_command)
        setPadding(dp(12), dp(10), dp(12), dp(10))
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
