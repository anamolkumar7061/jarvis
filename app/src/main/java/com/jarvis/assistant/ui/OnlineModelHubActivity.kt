package com.jarvis.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import com.jarvis.assistant.CLOUD_VOICES
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.agent.AgentRole
import com.jarvis.assistant.runtime.ModelBenchmarkEngine
import com.jarvis.assistant.runtime.OnlineModelCatalog
import com.jarvis.assistant.voice.VoiceProviderManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Online AI Model Hub & Centralized Provider Settings (v0.5.0):
 * - Unified overview of AI & Voice providers with Keystore status and secret-free export.
 * - Real Automatic Model Benchmark & Recommendation Engine (TTFT, latency, tok/s, tools, coding).
 * - Catalog browser for OpenRouter, DeepSeek, Gemini, OpenAI, Anthropic, Groq, Local, and Custom.
 * - Per-Agent model routing.
 */
class OnlineModelHubActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var settings: Settings
    private lateinit var benchEngine: ModelBenchmarkEngine
    private lateinit var benchSummaryText: TextView
    private lateinit var providerSummaryText: TextView
    private lateinit var listContainer: LinearLayout
    private lateinit var agentContainer: LinearLayout
    private var selectedCategory = "All"
    private var searchQuery = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        benchEngine = ModelBenchmarkEngine(this)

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
            text = "Unified AI & Voice provider hub. All API keys are encrypted with Android Keystore and never exported or embedded in the APK."
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(6), dp(4), dp(10))
        })

        // Centralized Provider Overview Card
        root.addView(sectionLabel("Centralized Provider Overview (AI + Voice)"))
        val provCard = card()
        val provBody = body(provCard)
        providerSummaryText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        provBody.addView(providerSummaryText)
        val provBtns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        provBtns.addView(tonalBtn("Custom Voice APIs") {
            startActivity(Intent(this, CustomVoiceApiActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        provBtns.addView(outlinedBtn("Export (No Keys)") { exportSecretFreeConfig() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        provBody.addView(provBtns)
        root.addView(provCard)

        // Automatic Model Benchmark & Recommendations
        root.addView(sectionLabel("Model Benchmark & Recommendations"))
        val benchCard = card()
        val benchBody = body(benchCard)
        benchSummaryText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextIsSelectable(true)
        }
        benchBody.addView(benchSummaryText)
        val benchBtns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        benchBtns.addView(primaryBtn("Run Live Benchmark") { runBenchmarks() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.3f).apply { marginEnd = dp(6) }
        })
        benchBtns.addView(outlinedBtn("Clear") {
            benchEngine.clearResults()
            renderBenchmarks()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.7f) })
        benchBody.addView(benchBtns)
        root.addView(benchCard)

        // Search input
        val search = EditText(this).apply {
            hint = "Search OpenRouter, DeepSeek, Gemini, model ID…"
            setSingleLine()
            textSize = 13f
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_pill)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(10) }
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
            chipRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = cat
                isAllCaps = false
                textSize = 12f
                minimumHeight = dp(48)
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
                setOnClickListener {
                    selectedCategory = cat
                    renderCatalog()
                }
            })
        }
        chipScroll.addView(chipRow)
        root.addView(chipScroll)

        root.addView(primaryBtn("Add Custom Model ID / Endpoint") {
            startActivity(Intent(this@OnlineModelHubActivity, ModelEditActivity::class.java).apply {
                putExtra(ModelEditActivity.EXTRA_PROVIDER, "custom")
            })
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10); bottomMargin = dp(6) }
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
        renderProviderSummary()
        renderBenchmarks()
        renderCatalog()
        renderAgentBindings()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun renderProviderSummary() {
        val aiProfiles = settings.profiles()
        val voicePresetsConfigured = CLOUD_VOICES.count { settings.cloudVoice(it.id).apiKey.isNotBlank() }
        val customVoiceCount = VoiceProviderManager.get(this).allProfiles().size
        providerSummaryText.text = buildString {
            append("AI Models Saved:    ${aiProfiles.size} (Primary: ${settings.primary()?.name ?: "None"})\n")
            append("Keys Stored:        ${settings.savedKeyCount()} Keystore-encrypted\n")
            append("Cloud Voice Keys:   $voicePresetsConfigured / ${CLOUD_VOICES.size} built-in presets\n")
            append("Custom Voice APIs:  $customVoiceCount profile(s)\n")
            append("Active Voice Eng.:  ${settings.voiceEngine}")
        }
    }

    private fun renderBenchmarks() {
        val results = benchEngine.savedResults()
        if (results.isEmpty()) {
            benchSummaryText.text = "No benchmark results yet.\nTap 'Run Live Benchmark' to measure real TTFT, latency, tokens/sec, tool calling, and coding readiness on your configured models."
            return
        }
        val rec = benchEngine.recommend(results)
        benchSummaryText.text = buildString {
            append("RECOMMENDATIONS (Measured):\n")
            append("• Fastest Available: ${rec.fastestAvailable?.profileName ?: "—"}\n")
            append("• Fast Command:      ${rec.fastCommand?.profileName ?: "—"}\n")
            append("• General Chat:      ${rec.generalChat?.profileName ?: "—"}\n")
            append("• Coding/Debug:      ${rec.coding?.profileName ?: "—"}\n")
            append("• Complex Agent:     ${rec.complexAgent?.profileName ?: "—"}\n")
            append("• Long-Context:      ${rec.longContext?.profileName ?: "—"}\n\n")
            append("MEASURED MODELS (${results.size}):\n")
            results.forEach { r ->
                if (r.available) {
                    append(String.format(
                        Locale.US,
                        "✓ %s (%s) · TTFT %d ms · %d ms · %.1f tok/s · %d%% ok · tools:%s · code:%s\n",
                        r.profileName, r.model, r.ttftMs, r.totalLatencyMs, r.tokensPerSec, r.reliabilityPct,
                        if (r.supportsTools) "yes" else "no", if (r.codingPassed) "ok" else "no",
                    ))
                } else {
                    append("✗ ${r.profileName}: ${r.error.take(80)}\n")
                }
            }
        }.trimEnd()
    }

    private fun runBenchmarks() {
        val profiles = settings.modelsInOrder()
        if (profiles.isEmpty()) {
            Toast.makeText(this, "Save at least one model configuration first.", Toast.LENGTH_SHORT).show()
            return
        }
        benchSummaryText.text = "Benchmarking ${profiles.size} configured model(s)… (real network probes)"
        io.execute {
            profiles.forEach { profile ->
                val res = benchEngine.benchmark(profile)
                settings.saveModelTest(profile.id, res.totalLatencyMs, res.supportsTools, res.error)
                runOnUiThread { renderBenchmarks() }
            }
        }
    }

    private fun exportSecretFreeConfig() {
        val aiArr = JSONArray(settings.profiles().map { p ->
            JSONObject()
                .put("name", p.name)
                .put("provider", p.providerId)
                .put("baseUrl", p.baseUrl)
                .put("model", p.model)
                .put("hasKey", p.apiKey.isNotBlank())
        })
        val voiceArr = JSONArray(VoiceProviderManager.get(this).allProfiles().map { vp ->
            JSONObject()
                .put("name", vp.name)
                .put("adapter", vp.adapter.id)
                .put("baseUrl", vp.baseUrl)
                .put("model", vp.model)
                .put("voiceId", vp.voiceId)
                .put("hasKey", vp.apiKey.isNotBlank())
        })
        val out = JSONObject()
            .put("app", "Jarvis")
            .put("version", "0.5.0")
            .put("aiProviders", aiArr)
            .put("customVoiceProfiles", voiceArr)
            .toString(2)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Jarvis Config (Secret-Free)", out))
        Toast.makeText(this, "Secret-free config copied to clipboard", Toast.LENGTH_SHORT).show()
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
            val card = card()
            val body = body(card)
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
            body.addView(outlinedBtn(if (item.requiresApiKey) "Configure API Key & Test" else "Configure Endpoint & Test") {
                startActivity(Intent(this@OnlineModelHubActivity, ModelEditActivity::class.java).apply {
                    putExtra(ModelEditActivity.EXTRA_PROVIDER, item.providerId)
                    putExtra(ModelEditActivity.EXTRA_MODEL, item.modelId)
                    putExtra(ModelEditActivity.EXTRA_NAME, item.displayName)
                })
            })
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
                minimumHeight = dp(48)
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

    private fun pickModelForAgent(role: AgentRole, savedModels: List<com.jarvis.assistant.ModelProfile>) {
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
        this.text = text.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@OnlineModelHubActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(4), dp(14), dp(4), dp(6))
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun body(c: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(12))
        c.addView(this)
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
