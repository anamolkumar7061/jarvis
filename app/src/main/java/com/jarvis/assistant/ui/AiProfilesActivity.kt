package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.profiles.AiProfile
import com.jarvis.assistant.profiles.AiProfileStore
import com.jarvis.assistant.voice.VoiceCatalog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.nio.charset.StandardCharsets

/**
 * "Create Your AI" hub & multi-profile manager.
 * Lists every AI identity (Jarvis, Ultron, Friday, and user-created assistants) with live
 * Orb and avatar previews, one-tap switching, Duplicate, Set Default, Delete, and SAF JSON Export/Import.
 */
class AiProfilesActivity : AppCompatActivity() {

    private lateinit var store: AiProfileStore
    private lateinit var settings: Settings
    private lateinit var listContainer: LinearLayout
    private lateinit var activeOrb: ArcReactorView
    private lateinit var activeName: TextView
    private lateinit var activeMeta: TextView

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(store.exportJson().toByteArray(StandardCharsets.UTF_8))
            }
            toast(getString(R.string.profiles_exported))
        }.onFailure { toast("Export failed: ${it.message}") }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                ?: error("Could not read file")
            val result = store.importJson(raw)
            toast(getString(R.string.profiles_imported, result.profilesImported, result.orbsImported))
            refresh()
        }.onFailure { toast("Import failed: ${it.message}") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AiProfileStore(this)
        settings = Settings(this)

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(32))
        }
        scroll.addView(root)

        // Header row
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = getString(R.string.ai_creator_title)
            typeface = display
            textSize = 24f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        root.addView(TextView(this).apply {
            text = getString(R.string.ai_creator_subtitle)
            textSize = 13f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(4), 0, dp(14))
        })

        // Active AI Hero Card
        val heroCard = card()
        val heroBody = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        activeOrb = ArcReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84))
            mode = ArcReactorView.Mode.IDLE
            contentDescription = getString(R.string.orb_studio_title)
            setOnClickListener { startActivity(Intent(this@AiProfilesActivity, OrbStudioActivity::class.java)) }
        }
        heroBody.addView(activeOrb)

        val heroInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) }
        }
        heroInfo.addView(TextView(this).apply {
            text = getString(R.string.active_profile_label).uppercase()
            textSize = 10f
            letterSpacing = 0.12f
            setTextColor(color(R.color.accent_silver))
        })
        activeName = TextView(this).apply {
            typeface = display
            textSize = 20f
            setTextColor(color(R.color.text))
        }
        heroInfo.addView(activeName)
        activeMeta = TextView(this).apply {
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(2), 0, 0)
        }
        heroInfo.addView(activeMeta)
        heroBody.addView(heroInfo)
        heroCard.addView(heroBody)
        root.addView(heroCard)

        // Primary action row
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        actions.addView(primaryBtn(getString(R.string.create_ai_button)) {
            startActivity(AiProfileEditActivity.intent(this, null))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        })
        actions.addView(tonalBtn(getString(R.string.orb_studio_title)) {
            startActivity(Intent(this, OrbStudioActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) }
        })
        root.addView(actions)

        // Export / Import row
        val ioRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        ioRow.addView(outlinedBtn(getString(R.string.export_profiles)) {
            exportLauncher.launch("anamol-jarvis-profiles.json")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        })
        ioRow.addView(outlinedBtn(getString(R.string.import_profiles)) {
            importLauncher.launch(arrayOf("application/json", "text/plain"))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) }
        })
        root.addView(ioRow)

        root.addView(TextView(this).apply {
            text = getString(R.string.your_ai_profiles).uppercase()
            typeface = display
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(2), dp(20), dp(2), dp(8))
        })

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val active = store.activeProfile()
        activeOrb.orbConfig = active.orbConfig
        activeOrb.animate = !settings.lowPowerMode && !active.orbConfig.disableAnimations
        activeName.text = active.name
        val voiceName = VoiceCatalog.findById(active.voiceId)?.displayName ?: "Default Voice"
        activeMeta.text = "${active.orbConfig.design.displayName} · ${langLabel(active.language)} · $voiceName"

        listContainer.removeAllViews()
        store.profiles().forEach { profile ->
            listContainer.addView(buildProfileCard(profile, profile.id == active.id))
        }
    }

    private fun buildProfileCard(profile: AiProfile, isActive: Boolean): View {
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val c = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            if (isActive) {
                strokeColor = color(R.color.accent)
                strokeWidth = dp(2)
            }
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(12))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(AvatarRenderer.buildAvatarView(this, profile, store, 44))

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12); marginEnd = dp(8) }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(this).apply {
            text = profile.name
            typeface = display
            textSize = 16f
            setTextColor(color(R.color.text))
        })
        if (isActive) {
            titleRow.addView(badge(getString(R.string.badge_active)))
        }
        if (profile.isDefault) {
            titleRow.addView(badge(getString(R.string.badge_default)))
        }
        info.addView(titleRow)

        val voiceLabel = VoiceCatalog.findById(profile.voiceId)?.displayName ?: "Voice"
        val sub = buildString {
            if (profile.tagline.isNotBlank()) append(profile.tagline).append(" · ")
            append(langLabel(profile.language)).append(" · ")
            append(voiceLabel)
        }
        info.addView(TextView(this).apply {
            text = sub
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            maxLines = 2
        })
        top.addView(info)

        val miniOrb = ArcReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            compact = true
            orbConfig = profile.orbConfig
            mode = if (isActive) ArcReactorView.Mode.IDLE else ArcReactorView.Mode.PAUSED
            animate = isActive && !settings.lowPowerMode && !profile.orbConfig.disableAnimations
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        top.addView(miniOrb)
        body.addView(top)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        if (!isActive) {
            btnRow.addView(primaryBtn(getString(R.string.switch_ai)) {
                store.activate(profile.id)
                JarvisAccessibilityService.instance?.bubble?.refresh()
                toast(getString(R.string.switched_to_ai, profile.name))
                refresh()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.1f).apply { marginEnd = dp(4) }
            })
        }
        btnRow.addView(outlinedBtn(getString(R.string.edit)) {
            startActivity(AiProfileEditActivity.intent(this, profile.id))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        btnRow.addView(outlinedBtn(getString(R.string.orb_button)) {
            startActivity(OrbStudioActivity.intent(this, profile.id))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        btnRow.addView(outlinedBtn("⋯") { showProfileMenu(profile) }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            contentDescription = getString(R.string.more_options)
        })
        body.addView(btnRow)
        c.addView(body)
        return c
    }

    private fun showProfileMenu(profile: AiProfile) {
        val options = arrayOf(
            getString(R.string.duplicate_profile),
            getString(R.string.set_as_default),
            getString(R.string.delete),
        )
        AlertDialog.Builder(this)
            .setTitle(profile.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        store.duplicate(profile.id)
                        toast(getString(R.string.profile_duplicated, profile.name))
                        refresh()
                    }
                    1 -> {
                        store.setDefault(profile.id)
                        toast(getString(R.string.profile_set_default, profile.name))
                        refresh()
                    }
                    2 -> confirmDelete(profile)
                }
            }
            .show()
    }

    private fun confirmDelete(profile: AiProfile) {
        if (store.profiles().size <= 1) {
            toast(getString(R.string.cannot_delete_last_profile))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_profile_title, profile.name))
            .setMessage(getString(R.string.delete_profile_message))
            .setPositiveButton(getString(R.string.delete)) { _, _ ->
                if (store.delete(profile.id)) {
                    JarvisAccessibilityService.instance?.bubble?.refresh()
                    refresh()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun badge(label: String) = TextView(this).apply {
        text = label
        textSize = 10f
        setTextColor(color(R.color.on_accent))
        setBackgroundColor(color(R.color.accent))
        setPadding(dp(6), dp(2), dp(6), dp(2))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) }
    }

    private fun langLabel(code: String) = when (code) {
        "hi" -> "Hindi"
        "en" -> "English"
        "hinglish" -> "Hinglish"
        else -> "Auto"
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
}
