package com.anamol.jarvis.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.os.BatteryManager
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.anamol.jarvis.R
import com.anamol.jarvis.Settings
import com.anamol.jarvis.cursor.CursorStore
import com.anamol.jarvis.cursor.PerformanceMode
import com.anamol.jarvis.service.JarvisService
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.io.File

/**
 * Performance Center tuned for 4–8 GB RAM Android phones.
 * Shows real RAM, model/app storage, battery impact, and active service telemetry,
 * and applies Battery Saver / Balanced / Performance presets across Orb, Cursor, and Runtime.
 */
class PerformanceCenterActivity : AppCompatActivity() {

    private lateinit var settings: Settings
    private lateinit var cursorStore: CursorStore
    private lateinit var telemetryText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        cursorStore = CursorStore(this)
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
            text = "Performance Center"
            typeface = display
            textSize = 23f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Live Telemetry Card
        val teleCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        telemetryText = TextView(this).apply {
            typeface = mono
            textSize = 12f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        teleCard.addView(telemetryText)
        root.addView(teleCard)

        // Performance Mode Picker
        root.addView(sectionHeader("Power & Animation Mode"))
        val modeCard = card()
        val modeBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val group = ChipGroup(this).apply { isSingleSelection = true }
        PerformanceMode.entries.forEach { mode ->
            group.addView(Chip(this).apply {
                text = mode.label
                isCheckable = true
                isChecked = cursorStore.performanceMode == mode
                setOnClickListener { applyMode(mode) }
            })
        }
        modeBody.addView(group)
        modeBody.addView(TextView(this).apply {
            text = "• Battery Saver: reduces animations, caps cursor particles (10), unloads local model after 5 min.\n" +
                "• Balanced: smooth 60 FPS where supported, 24 particles, 15 min keep-warm.\n" +
                "• Performance: full visual richness (48 particles), 30 min keep-warm."
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, 0)
        })
        modeCard.addView(modeBody)
        root.addView(modeCard)

        // Maintenance Actions
        root.addView(sectionHeader("Optimization Controls"))
        val actCard = card()
        val actBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        actBody.addView(tonalBtn("Refresh Telemetry") { refresh() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) }
        })
        actBody.addView(outlinedBtn("Clear Temporary App Cache") {
            val freed = clearCacheDir(cacheDir)
            Toast.makeText(this, "Cleared ${freed / 1024} KB cache", Toast.LENGTH_SHORT).show()
            refresh()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) }
        })
        actBody.addView(outlinedBtn(if (JarvisService.running) "Stop Background Service" else "Service Already Stopped") {
            if (JarvisService.running) {
                JarvisService.stop(this)
                Toast.makeText(this, "Background service stopped", Toast.LENGTH_SHORT).show()
                refresh()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48))
        })
        actCard.addView(actBody)
        root.addView(actCard)

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun applyMode(mode: PerformanceMode) {
        cursorStore.performanceMode = mode
        settings.lowPowerMode = (mode == PerformanceMode.BATTERY_SAVER)
        settings.runtimeKeepWarmMinutes = mode.keepWarmMinutes
        Toast.makeText(this, "Applied ${mode.label}", Toast.LENGTH_SHORT).show()
        refresh()
    }

    private fun refresh() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)
        val availMb = mem.availMem / (1024L * 1024L)
        val totalMb = mem.totalMem / (1024L * 1024L)
        val usedPct = if (totalMb > 0) ((totalMb - availMb) * 100 / totalMb) else 0

        val filesMb = dirSize(filesDir) / (1024.0 * 1024.0)
        val cacheMb = dirSize(cacheDir) / (1024.0 * 1024.0)

        val bat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batPct = if (level >= 0 && scale > 0) "${(level * 100) / scale}%" else "N/A"
        val tempC = (bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

        val ramAdvice = when {
            mem.lowMemory -> "LOW RAM — Battery Saver recommended"
            totalMb <= 4608 -> "4 GB class — Balanced / Battery Saver ideal"
            else -> "6–8+ GB class — Ready for full effects"
        }

        telemetryText.text = buildString {
            append("RAM Free: $availMb MB / $totalMb MB ($usedPct% used)\n")
            append("Profile:  $ramAdvice\n")
            append("Battery:  $batPct · Temp: ${String.format("%.1f", tempC)}°C\n")
            append("App/Models Storage: ${String.format("%.1f", filesMb)} MB\n")
            append("Cache Storage:      ${String.format("%.1f", cacheMb)} MB\n")
            append("Background Service: ${if (JarvisService.running) "Running (${JarvisService.phase})" else "Idle / Stopped"}\n")
            append("Active Mode:        ${cursorStore.performanceMode.label}")
        }
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf(::dirSize) ?: 0L
    }

    private fun clearCacheDir(dir: File): Long {
        val before = dirSize(dir)
        dir.listFiles()?.forEach { it.deleteRecursively() }
        return (before - dirSize(dir)).coerceAtLeast(0L)
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase()
        typeface = ResourcesCompat.getFont(this@PerformanceCenterActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(2), dp(18), dp(2), dp(6))
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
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
