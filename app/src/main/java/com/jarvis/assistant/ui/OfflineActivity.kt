package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.Connectivity
import com.jarvis.assistant.runtime.EmbeddedRuntime
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Clean, calm Offline Mode hub displaying live routing mode, explicit 10-state
 * [EmbeddedRuntime.OfflineEngineState], active local model controls (Load / Unload / Hub),
 * offline voice downloads, and collapsible honest capability details.
 */
class OfflineActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var settings: Settings
    private lateinit var runtime: EmbeddedRuntime
    private lateinit var statusLine: TextView
    private lateinit var engineBadge: TextView
    private lateinit var runtimeLine: TextView
    private lateinit var loadUnloadButton: MaterialButton
    private lateinit var downloadButton: MaterialButton
    private lateinit var downloadsContainer: LinearLayout
    private val refreshers = mutableListOf<() -> Unit>()
    private val onDownload: () -> Unit = { refreshers.forEach { it() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        runtime = EmbeddedRuntime.get(this)

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(32))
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
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.offline_center)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = getString(R.string.offline_intro)
            textSize = 13f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(4), dp(4), dp(12))
        })

        // Mode & Connectivity Card
        val modeCard = card()
        val modeBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        statusLine = TextView(this).apply {
            typeface = mono
            textSize = 12f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(color(R.color.text))
        }
        modeBody.addView(statusLine)
        val chips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            setPadding(0, dp(10), 0, 0)
            addChoice(getString(R.string.mode_auto), AiMode.AUTO.name)
            addChoice(getString(R.string.mode_online), AiMode.ONLINE.name)
            addChoice(getString(R.string.mode_offline), AiMode.OFFLINE.name)
            select(settings.aiMode.name)
            setOnCheckedStateChangeListener { _, _ ->
                settings.aiMode = AiMode.parse(selectedTag)
                refreshStatus()
            }
        }
        modeBody.addView(chips)
        modeCard.addView(modeBody)
        root.addView(modeCard)

        // Local Engine Card
        root.addView(sectionLabel("On-Device AI Engine"))
        val rtCard = card()
        val rtBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        engineBadge = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.accent_silver))
            setPadding(0, 0, 0, dp(6))
        }
        rtBody.addView(engineBadge)
        runtimeLine = TextView(this).apply {
            textSize = 13f
            setLineSpacing(dp(2).toFloat(), 1f)
            setTextColor(color(R.color.text_dim))
        }
        rtBody.addView(runtimeLine)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        loadUnloadButton = primaryBtn(getString(R.string.offline_load_model)) {
            onLoadOrUnloadClick()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) }
        }
        btnRow.addView(loadUnloadButton)
        btnRow.addView(outlinedBtn(getString(R.string.local_model_hub_title)) {
            startActivity(Intent(this, LocalModelHubActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        rtBody.addView(btnRow)

        downloadButton = outlinedBtn(getString(R.string.download_embedded_model)) {
            if (runtime.status.phase == EmbeddedRuntime.Phase.DOWNLOADING) runtime.cancelDownload()
            else runtime.startDownloadIfNeeded(true)
            downloadButton.postDelayed({ refreshStatus() }, 400)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        }
        rtBody.addView(downloadButton)
        rtCard.addView(rtBody)
        root.addView(rtCard)

        // Offline voice & speech assets
        root.addView(sectionLabel("Offline Speech & Voice Assets"))
        downloadsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        refreshers += Setup.bindRows(this, downloadsContainer, listOf(Setup.Item.WAKE_WORD, Setup.Item.SPEECH, Setup.Item.VOICE))
        root.addView(downloadsContainer)

        // Collapsible Honest Capability Matrix (reduces clutter)
        val capCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        val capBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val capDetails = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        capDetails.addView(TextView(this).apply {
            text = getString(R.string.works_offline).uppercase(Locale.US)
            typeface = mono
            textSize = 10.5f
            setTextColor(color(R.color.ok))
        })
        capDetails.addView(TextView(this).apply {
            text = getString(R.string.offline_capabilities_yes)
            textSize = 12.5f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(color(R.color.text))
            setPadding(0, dp(4), 0, dp(10))
        })
        capDetails.addView(TextView(this).apply {
            text = getString(R.string.requires_internet).uppercase(Locale.US)
            typeface = mono
            textSize = 10.5f
            setTextColor(color(R.color.text_dim))
        })
        capDetails.addView(TextView(this).apply {
            text = getString(R.string.offline_capabilities_no)
            textSize = 12.5f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(4), 0, 0)
        })
        val toggleBtn = outlinedBtn("Offline Capabilities Details") {
            capDetails.visibility = if (capDetails.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48))
        }
        capBody.addView(toggleBtn)
        capBody.addView(capDetails)
        capCard.addView(capBody)
        root.addView(capCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        Downloads.listen(onDownload)
        runtime.onStatus = { runOnUiThread { if (!isFinishing && !isDestroyed) refreshStatus() } }
        refreshers.forEach { it() }
        refreshStatus()
    }

    override fun onPause() {
        Downloads.unlisten(onDownload)
        runtime.onStatus = null
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun onLoadOrUnloadClick() {
        val state = runtime.engineState()
        if (state == EmbeddedRuntime.OfflineEngineState.ENGINE_READY ||
            state == EmbeddedRuntime.OfflineEngineState.MODEL_LOADING
        ) {
            runtime.unload()
            refreshStatus()
            return
        }
        if (!runtime.isSupported()) {
            Toast.makeText(this, getString(R.string.runtime_unsupported), Toast.LENGTH_LONG).show()
            return
        }
        if (!runtime.hasModel()) {
            startActivity(Intent(this, LocalModelHubActivity::class.java))
            return
        }
        loadUnloadButton.isEnabled = false
        runtimeLine.text = getString(R.string.runtime_starting)
        io.execute {
            val ok = runtime.ensureRunning(explicitUserStart = true)
            runOnUiThread {
                loadUnloadButton.isEnabled = true
                refreshStatus()
                Toast.makeText(
                    this,
                    if (ok) getString(R.string.offline_model_loaded_toast)
                    else getString(R.string.offline_model_load_failed_toast, runtime.status.detail.ifBlank { runtime.engineState().label }),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun refreshStatus() {
        val online = Connectivity.isOnline(this)
        val primary = settings.primary()
        val activeLocal = runtime.activeModelName()
        val activeLabel = when {
            settings.aiMode == AiMode.OFFLINE -> "$activeLocal (Local Only — Cloud Blocked)"
            primary != null -> "${primary.name} (${if (primary.providerId in setOf("ollama", "lmstudio")) "Local LAN" else "Cloud"})"
            else -> activeLocal
        }
        statusLine.text =
            "Internet: ${if (online) "Connected" else "Unavailable"}\n" +
            "Routing: ${settings.aiMode.name}\n" +
            "Active: $activeLabel"

        val engState = runtime.engineState()
        engineBadge.text = getString(R.string.offline_engine_state_label, engState.label)
        engineBadge.setTextColor(
            color(
                when (engState) {
                    EmbeddedRuntime.OfflineEngineState.ENGINE_READY,
                    EmbeddedRuntime.OfflineEngineState.MODEL_INSTALLED -> R.color.ok
                    EmbeddedRuntime.OfflineEngineState.INIT_FAILED,
                    EmbeddedRuntime.OfflineEngineState.UNSUPPORTED_FORMAT -> R.color.danger
                    else -> R.color.accent_silver
                }
            )
        )

        val s = runtime.status
        runtimeLine.text = when (engState) {
            EmbeddedRuntime.OfflineEngineState.RUNTIME_UNAVAILABLE -> getString(R.string.runtime_unsupported)
            EmbeddedRuntime.OfflineEngineState.MODEL_DOWNLOADING ->
                if (s.percent >= 0) getString(R.string.runtime_downloading_percent, s.percent, s.detail)
                else getString(R.string.runtime_downloading, s.detail)
            EmbeddedRuntime.OfflineEngineState.ENGINE_READY ->
                "${runtime.activeModelName()} is loaded and answering offline."
            EmbeddedRuntime.OfflineEngineState.MODEL_LOADING -> getString(R.string.runtime_starting)
            EmbeddedRuntime.OfflineEngineState.INIT_FAILED ->
                getString(R.string.runtime_failed, s.detail.ifBlank { "Check llama.log in app files." })
            EmbeddedRuntime.OfflineEngineState.MODEL_INSTALLED ->
                "${runtime.activeModelName()} is installed on device. Tap Load Model or send a prompt."
            EmbeddedRuntime.OfflineEngineState.INSUFFICIENT_STORAGE ->
                "Not enough free storage to download the selected local model."
            EmbeddedRuntime.OfflineEngineState.INSUFFICIENT_MEMORY ->
                "Low available RAM for ${runtime.activeModelName()}. Consider a lighter model in Model Hub."
            EmbeddedRuntime.OfflineEngineState.UNSUPPORTED_FORMAT ->
                "Selected model file is invalid or not GGUF. Re-download in Model Hub."
            EmbeddedRuntime.OfflineEngineState.MODEL_NOT_INSTALLED ->
                getString(R.string.runtime_not_downloaded)
        }

        val showLoadBtn = runtime.isSupported()
        loadUnloadButton.visibility = if (showLoadBtn) View.VISIBLE else View.GONE
        loadUnloadButton.text = when (engState) {
            EmbeddedRuntime.OfflineEngineState.ENGINE_READY,
            EmbeddedRuntime.OfflineEngineState.MODEL_LOADING -> getString(R.string.offline_unload_model)
            EmbeddedRuntime.OfflineEngineState.MODEL_INSTALLED,
            EmbeddedRuntime.OfflineEngineState.INIT_FAILED,
            EmbeddedRuntime.OfflineEngineState.INSUFFICIENT_MEMORY -> getString(R.string.offline_load_model)
            else -> "Choose Model"
        }

        val showDl = runtime.isSupported() &&
            (!runtime.hasModel() || s.phase == EmbeddedRuntime.Phase.DOWNLOADING)
        downloadButton.visibility = if (showDl) View.VISIBLE else View.GONE
        if (showDl) {
            downloadButton.text = if (s.phase == EmbeddedRuntime.Phase.DOWNLOADING) {
                getString(R.string.pause_download)
            } else {
                getString(R.string.download_embedded_model)
            }
        }
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@OfflineActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(4), dp(14), dp(4), dp(8))
    }

    private fun primaryBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.accent))
        setTextColor(color(R.color.on_accent))
        cornerRadius = dp(12)
        textSize = 12.5f
        setOnClickListener { onClick() }
    }

    private fun outlinedBtn(label: String, onClick: () -> Unit) = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
    ).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(48)
        setTextColor(color(R.color.text))
        strokeColor = ColorStateList.valueOf(color(R.color.stroke))
        cornerRadius = dp(12)
        textSize = 12.5f
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
