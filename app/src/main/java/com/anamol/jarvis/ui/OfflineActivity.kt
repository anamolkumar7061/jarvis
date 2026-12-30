package com.anamol.jarvis.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.anamol.jarvis.R
import com.anamol.jarvis.Settings
import com.anamol.jarvis.ai.AiMode
import com.anamol.jarvis.ai.Connectivity
import com.anamol.jarvis.runtime.EmbeddedRuntime

/**
 * Dedicated Offline Mode hub showing live connectivity, active routing mode,
 * local vs cloud model status, downloadable offline assets, and an honest capability matrix.
 */
class OfflineActivity : AppCompatActivity() {
    private lateinit var settings: Settings
    private lateinit var statusLine: TextView
    private lateinit var runtimeLine: TextView
    private lateinit var runtimeButton: MaterialButton
    private lateinit var downloadsContainer: LinearLayout
    private val refreshers = mutableListOf<() -> Unit>()
    private val onDownload: () -> Unit = { refreshers.forEach { it() } }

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
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.offline_center)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = getString(R.string.offline_intro)
            textSize = 13f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(6), dp(4), dp(14))
        })

        // Live Status + Mode Switcher
        val modeCard = card()
        val modeBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        statusLine = TextView(this).apply {
            typeface = mono
            textSize = 12f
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

        // On-device LLM status
        root.addView(sectionLabel("On-device Model Runtime"))
        val rtCard = card()
        val rtBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        runtimeLine = TextView(this).apply {
            textSize = 13f
            setTextColor(color(R.color.text_dim))
        }
        rtBody.addView(runtimeLine)
        val runtime = EmbeddedRuntime.get(this)
        runtimeButton = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.download_embedded_model)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener {
                if (runtime.status.phase == EmbeddedRuntime.Phase.DOWNLOADING) runtime.cancelDownload()
                else runtime.startDownloadIfNeeded(true)
                postDelayed({ refreshStatus() }, 400)
            }
        }
        rtBody.addView(runtimeButton)
        rtBody.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "${getString(R.string.local_model_hub_title)} (20 models)"
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { startActivity(android.content.Intent(this@OfflineActivity, LocalModelHubActivity::class.java)) }
        })
        rtCard.addView(rtBody)
        root.addView(rtCard)

        // Offline voice & speech downloads
        root.addView(sectionLabel("Offline Speech & Voice Assets"))
        downloadsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        refreshers += Setup.bindRows(this, downloadsContainer, listOf(Setup.Item.WAKE_WORD, Setup.Item.SPEECH, Setup.Item.VOICE))
        root.addView(downloadsContainer)

        // Honest Capability Matrix
        root.addView(sectionLabel(getString(R.string.works_offline)))
        val yesCard = card()
        yesCard.addView(TextView(this).apply {
            text = getString(R.string.offline_capabilities_yes)
            textSize = 13f
            setLineSpacing(dp(4).toFloat(), 1f)
            setTextColor(color(R.color.text))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        })
        root.addView(yesCard)

        root.addView(sectionLabel(getString(R.string.requires_internet)))
        val noCard = card()
        noCard.addView(TextView(this).apply {
            text = getString(R.string.offline_capabilities_no)
            textSize = 13f
            setLineSpacing(dp(4).toFloat(), 1f)
            setTextColor(color(R.color.text_dim))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        })
        root.addView(noCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        Downloads.listen(onDownload)
        refreshers.forEach { it() }
        refreshStatus()
    }

    override fun onPause() {
        Downloads.unlisten(onDownload)
        super.onPause()
    }

    private fun refreshStatus() {
        val online = Connectivity.isOnline(this)
        val primary = settings.primary()
        val activeModel = when {
            settings.aiMode == AiMode.OFFLINE -> "On-device Qwen (Local)"
            primary != null -> "${primary.name} (${if (primary.providerId in setOf("ollama", "lmstudio")) "Local LAN" else "Cloud"})"
            else -> "No model configured"
        }
        statusLine.text = "Internet: ${if (online) "Connected" else "Unavailable"}\nMode: ${settings.aiMode.name}\nActive: $activeModel"

        val rt = EmbeddedRuntime.get(this)
        val s = rt.status
        val (line, btnLabel) = when {
            !rt.isSupported() -> getString(R.string.runtime_unsupported) to null
            s.phase == EmbeddedRuntime.Phase.DOWNLOADING ->
                (if (s.percent >= 0) getString(R.string.runtime_downloading_percent, s.percent, s.detail)
                else getString(R.string.runtime_downloading, s.detail)) to getString(R.string.pause_download)
            s.phase == EmbeddedRuntime.Phase.RUNNING -> getString(R.string.runtime_running) to null
            s.phase == EmbeddedRuntime.Phase.STARTING -> getString(R.string.runtime_starting) to null
            s.phase == EmbeddedRuntime.Phase.FAILED -> getString(R.string.runtime_failed, s.detail) to null
            rt.hasModel() -> getString(R.string.runtime_installed) to null
            else -> getString(R.string.runtime_not_downloaded) to getString(R.string.download_embedded_model)
        }
        runtimeLine.text = line
        runtimeButton.visibility = if (btnLabel == null) android.view.View.GONE else android.view.View.VISIBLE
        if (btnLabel != null) runtimeButton.text = btnLabel
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text.uppercase()
        typeface = ResourcesCompat.getFont(this@OfflineActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(4), dp(14), dp(4), dp(8))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
