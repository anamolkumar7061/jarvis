package com.anamol.jarvis.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.anamol.jarvis.R
import com.anamol.jarvis.Settings
import com.anamol.jarvis.agent.AgentRole
import com.anamol.jarvis.runtime.OnlineModelCatalog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Online AI Model Hub: browse OpenRouter, DeepSeek, Google Gemini, OpenAI, Anthropic,
 * Groq, Local (Ollama/LM Studio), and Custom providers, search models, launch prefilled
 * configuration (no mandatory Jarvis login), and bind specific models per specialist agent.
 */
class OnlineModelHubActivity : AppCompatActivity() {
    private lateinit var settings: Settings
    private lateinit var listContainer: LinearLayout
    private lateinit var agentContainer: LinearLayout
    private var selectedCategory = "All"
    private var searchQuery = ""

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
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        scroll.addView(root)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.model_hub_title)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = "No Jarvis account required. Pick a provider below and enter your own API key where required — credentials are encrypted with Android Keystore and never embedded in the APK."
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(6), dp(4), dp(12))
        })

        // Search input
        val search = EditText(this).apply {
            hint = "Search OpenRouter, DeepSeek, Gemini, model ID…"
            setSingleLine()
            textSize = 13f
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_pill)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            doAfterTextChanged {
                searchQuery = it?.toString().orEmpty()
                renderCatalog()
            }
        }
        root.addView(search)

        // Category filter strip
        val chipScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        OnlineModelCatalog.CATEGORIES.forEach { cat ->
            val btn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = cat
                isAllCaps = false
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
                setOnClickListener {
                    selectedCategory = cat
                    renderCatalog()
                }
            }
            chipRow.addView(btn)
        }
        chipScroll.addView(chipRow)
        root.addView(chipScroll)

        // Manual custom model entry button
        root.addView(MaterialButton(this).apply {
            text = "Add Custom Model ID / Endpoint"
            isAllCaps = false
            setBackgroundColor(color(R.color.accent))
            setTextColor(color(R.color.on_accent))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(6) }
            setOnClickListener {
                startActivity(Intent(this@OnlineModelHubActivity, ModelEditActivity::class.java).apply {
                    putExtra(ModelEditActivity.EXTRA_PROVIDER, "custom")
                })
            }
        })

        // Catalog list
        root.addView(sectionLabel("Supported Providers & Models"))
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        // Per-Agent Model Routing
        root.addView(sectionLabel("Per-Agent Model Selection"))
        agentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(agentContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        renderCatalog()
        renderAgentBindings()
    }

    private fun renderCatalog() {
        listContainer.removeAllViews()
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        val matches = OnlineModelCatalog.filter(selectedCategory, searchQuery)
        if (matches.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "No catalog matches. Tap 'Add Custom Model ID / Endpoint' to enter any model ID."
                textSize = 13f
                setTextColor(color(R.color.text_dim))
                setPadding(dp(8), dp(16), dp(8), dp(16))
            })
            return
        }

        matches.forEach { item ->
            val card = MaterialCardView(this).apply {
                setCardBackgroundColor(color(R.color.surface))
                strokeColor = color(R.color.stroke)
                strokeWidth = dp(1)
                radius = dp(16).toFloat()
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            }
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(12))
            }
            body.addView(TextView(this).apply {
                text = item.displayName
                typeface = display
                textSize = 15f
                setTextColor(color(R.color.text))
            })
            body.addView(TextView(this).apply {
                text = "${item.providerLabel} · ${item.modelId}"
                typeface = mono
                textSize = 11f
                setTextColor(color(R.color.accent_silver))
                setPadding(0, dp(2), 0, dp(4))
            })
            body.addView(TextView(this).apply {
                text = item.notes
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
            body.addView(TextView(this).apply {
                text = item.freeTierNote
                textSize = 11f
                setTextColor(color(if (item.requiresApiKey) R.color.accent_silver else R.color.ok))
                setPadding(0, dp(4), 0, dp(8))
            })
            body.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = if (item.requiresApiKey) "Configure API Key & Test" else "Configure Endpoint & Test"
                isAllCaps = false
                textSize = 12f
                setTextColor(color(R.color.text))
                setOnClickListener {
                    startActivity(Intent(this@OnlineModelHubActivity, ModelEditActivity::class.java).apply {
                        putExtra(ModelEditActivity.EXTRA_PROVIDER, item.providerId)
                        putExtra(ModelEditActivity.EXTRA_MODEL, item.modelId)
                        putExtra(ModelEditActivity.EXTRA_NAME, item.displayName)
                    })
                }
            })
            card.addView(body)
            listContainer.addView(card)
        }
    }

    private fun renderAgentBindings() {
        agentContainer.removeAllViews()
        val savedModels = settings.modelsInOrder()
        val roles = listOf(AgentRole.CODING, AgentRole.RESEARCH, AgentRole.BROWSER, AgentRole.PLANNER, AgentRole.FILE_MANAGEMENT, AgentRole.SCREEN_ASSISTANT)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        roles.forEach { role ->
            val currentId = settings.agentModelId(role.name)
            val currentName = savedModels.firstOrNull { it.id == currentId }?.name ?: "Default Primary"
            val card = MaterialCardView(this).apply {
                setCardBackgroundColor(color(R.color.surface))
                strokeColor = color(R.color.stroke)
                strokeWidth = dp(1)
                radius = dp(14).toFloat()
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
                setOnClickListener { pickModelForAgent(role, savedModels) }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }
            row.addView(TextView(this).apply {
                text = role.title
                textSize = 14f
                setTextColor(color(R.color.text))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            row.addView(TextView(this).apply {
                text = currentName
                typeface = mono
                textSize = 11f
                setTextColor(color(R.color.accent_silver))
            })
            card.addView(row)
            agentContainer.addView(card)
        }
    }

    private fun pickModelForAgent(role: AgentRole, savedModels: List<com.anamol.jarvis.ModelProfile>) {
        if (savedModels.isEmpty()) {
            Toast.makeText(this, "Save at least one model above first.", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = (listOf("Default Primary (auto fallback)") + savedModels.map { "${it.name} (${it.model})" }).toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Model for ${role.title}")
            .setItems(labels) { _, idx ->
                val chosen = if (idx == 0) null else savedModels[idx - 1].id
                settings.setAgentModelId(role.name, chosen)
                renderAgentBindings()
            }
            .show()
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text.uppercase()
        typeface = ResourcesCompat.getFont(this@OnlineModelHubActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(4), dp(14), dp(4), dp(6))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
