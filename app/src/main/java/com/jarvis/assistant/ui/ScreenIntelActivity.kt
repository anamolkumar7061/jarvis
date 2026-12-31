package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.accessibility.ScreenIntelligence
import com.jarvis.assistant.agent.Llm
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.util.concurrent.Executors

/**
 * Transparent Screen Intelligence dashboard.
 * Uses Android Accessibility APIs only when enabled by the user; never bypasses protected screens.
 */
class ScreenIntelActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var settings: Settings
    private lateinit var statusLine: TextView
    private lateinit var outputView: TextView
    private var lastRaw = ""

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
            setPadding(dp(20), dp(18), dp(20), dp(36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Screen Intelligence"
            typeface = display
            textSize = 23f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        statusLine = TextView(this).apply {
            textSize = 12f
            setPadding(dp(2), dp(8), dp(2), dp(10))
        }
        root.addView(statusLine)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(primaryBtn("Inspect Screen") { capture() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        })
        btnRow.addView(tonalBtn("Explain with AI") { explain() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        root.addView(btnRow)

        root.addView(outlinedBtn("Open Accessibility Settings") {
            runCatching { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        })

        val cardView = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        outputView = TextView(this).apply {
            text = "Tap Inspect Screen to list visible controls, text fields, and interface elements."
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setTextIsSelectable(true)
        }
        cardView.addView(outputView)
        root.addView(cardView)

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        val active = JarvisAccessibilityService.instance != null
        statusLine.text = if (active) "● Accessibility Screen Access is active (protected screens stay private)."
        else "○ Accessibility Screen Access is turned off. Enable it in Settings to inspect visible screens."
        statusLine.setTextColor(color(if (active) R.color.ok else R.color.accent_silver))
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun capture() {
        val summary = ScreenIntelligence.captureCurrent()
        if (summary == null) {
            outputView.text = "Screen access is unavailable right now. Turn on Jarvis Phone Control in Accessibility Settings."
            return
        }
        lastRaw = summary.rawSnapshot
        outputView.text = summary.explainText()
    }

    private fun explain() {
        if (lastRaw.isBlank()) capture()
        if (lastRaw.isBlank()) return
        val profile = settings.primary() ?: run {
            outputView.text = "Configure an AI model on the Models tab to explain screen content."
            return
        }
        outputView.text = "Explaining screen with ${profile.name}…"
        io.execute {
            runCatching {
                val session = Llm.newSession(profile.toConfig(), "Explain the visible Android screen clearly and list helpful next actions.", emptyList())
                session.send("Explain what is displayed:\n\n$lastRaw", emptyList()).text
            }.onSuccess { reply ->
                runOnUiThread { outputView.text = reply }
            }.onFailure { err ->
                runOnUiThread { outputView.text = "Failed: ${err.message}" }
            }
        }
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
