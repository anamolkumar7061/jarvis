package com.jarvis.assistant.ui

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
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.cursor.CursorStore
import com.jarvis.assistant.cursor.PerformanceMode
import com.jarvis.assistant.perf.ExecutionMode
import com.jarvis.assistant.perf.PerformanceEngine
import com.jarvis.assistant.service.JarvisService
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Performance Center v0.5.0:
 * Shows actual measured latencies (recognition, execution, AI, voice, model load),
 * process CPU delta, JVM heap & device RAM, cache hit rate, loaded components,
 * active execution mode, and performance error log. Never reports synthetic metrics.
 */
class PerformanceCenterActivity : AppCompatActivity() {

    private lateinit var settings: Settings
    private lateinit var cursorStore: CursorStore
    private lateinit var latencyText: TextView
    private lateinit var systemText: TextView
    private lateinit var errorsText: TextView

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
            text = getString(R.string.perf_center_title)
            typeface = display
            textSize = 23f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Latency & Cache Telemetry
        root.addView(sectionHeader("Measured Pipeline Telemetry"))
        val latCard = card()
        latencyText = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setTextIsSelectable(true)
        }
        latCard.addView(latencyText)
        root.addView(latCard)

        // System Memory / CPU / Storage
        root.addView(sectionHeader("Memory, CPU & Storage"))
        val sysCard = card()
        systemText = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        sysCard.addView(systemText)
        root.addView(sysCard)

        // Execution Mode Selector
        root.addView(sectionHeader("Hybrid Execution Mode"))
        val execCard = card()
        val execBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val execGroup = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        val activeExec = PerformanceEngine.getExecutionMode(this)
        ExecutionMode.entries.forEach { mode ->
            execGroup.addView(Chip(this).apply {
                text = mode.label
                isCheckable = true
                isChecked = activeExec == mode
                setOnClickListener {
                    PerformanceEngine.setExecutionMode(this@PerformanceCenterActivity, mode)
                    Toast.makeText(this@PerformanceCenterActivity, mode.label, Toast.LENGTH_SHORT).show()
                    refresh()
                }
            })
        }
        execBody.addView(execGroup)
        execBody.addView(TextView(this).apply {
            text = "Controls how Jarvis routes commands across the Local Fast Path, on-device AI runtime, and configured cloud APIs."
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(6), 0, 0)
        })
        execCard.addView(execBody)
        root.addView(execCard)

        // Power & Animation Mode Picker
        root.addView(sectionHeader("Power & Cursor Quality Preset"))
        val modeCard = card()
        val modeBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val group = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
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
                "• Balanced: smooth motion, 24 particles, 15 min keep-warm.\n" +
                "• Performance: richer trails & particles (48), 30 min keep-warm."
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(8), 0, 0)
        })
        modeCard.addView(modeBody)
        root.addView(modeCard)

        // Performance Errors Log
        root.addView(sectionHeader("Performance Error Log"))
        val errCard = card()
        errorsText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
        }
        errCard.addView(errorsText)
        root.addView(errCard)

        // Optimization Controls
        root.addView(sectionHeader("Optimization Controls"))
        val actCard = card()
        val actBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        actBody.addView(tonalBtn("Refresh Telemetry") { refresh() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) }
        })
        actBody.addView(outlinedBtn("Reset Latency & Cache Counters") {
            PerformanceEngine.resetMetrics()
            Toast.makeText(this, "Counters cleared", Toast.LENGTH_SHORT).show()
            refresh()
        }.apply {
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
        scroll.padForSystemBars()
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
        val snap = PerformanceEngine.snapshot(this)
        val cacheLine = if (snap.cacheHitRatePct == null) {
            "No lookups yet (0 hits / 0 misses)"
        } else {
            String.format(Locale.US, "%.1f%% (%d hits / %d misses)", snap.cacheHitRatePct, snap.cacheHits, snap.cacheMisses)
        }
        val cpuLine = snap.processCpuPct?.let { String.format(Locale.US, "%.1f%% (process delta)", it) }
            ?: "Tap Refresh again to measure delta"

        latencyText.text = buildString {
            append("Execution Mode: ${snap.executionMode.label}\n")
            append("App Startup:    ${if (snap.startupMs > 0) "${snap.startupMs} ms" else "Unmeasured"}\n")
            append("Recognition:    ${snap.recognition.formatShort()}\n")
            append("Execution:      ${snap.execution.formatShort()}\n")
            append("AI Response:    ${snap.aiResponse.formatShort()}\n")
            append("Voice Synth:    ${snap.voiceProcessing.formatShort()}\n")
            append("Model Load:     ${snap.modelLoad.formatShort()}\n")
            append("Cache Hit Rate: $cacheLine\n")
            append("Loaded Units:   ${if (snap.loadedComponents.isEmpty()) "None recorded yet" else snap.loadedComponents.joinToString(", ")}")
        }

        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)
        val usedPct = if (snap.deviceRamTotalMb > 0) ((snap.deviceRamTotalMb - snap.deviceRamAvailMb) * 100 / snap.deviceRamTotalMb) else 0
        val filesMb = dirSize(filesDir) / (1024.0 * 1024.0)
        val cacheMb = dirSize(cacheDir) / (1024.0 * 1024.0)
        val bat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batPct = if (level >= 0 && scale > 0) "${(level * 100) / scale}%" else "N/A"
        val tempC = (bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

        val ramAdvice = when {
            mem.lowMemory -> "LOW RAM — Battery Saver recommended"
            snap.deviceRamTotalMb <= 4608 -> "4 GB class — Balanced / Battery Saver ideal"
            else -> "6–8+ GB class — Ready for full effects"
        }

        systemText.text = buildString {
            append("Process CPU:    $cpuLine\n")
            append(String.format(Locale.US, "JVM Heap:       %.1f MB / %.1f MB\n", snap.heapUsedMb, snap.heapMaxMb))
            append("Device RAM:     ${snap.deviceRamAvailMb} MB free / ${snap.deviceRamTotalMb} MB ($usedPct% used)\n")
            append("Profile:        $ramAdvice\n")
            append(String.format(Locale.US, "Battery:        %s · Temp: %.1f°C\n", batPct, tempC))
            append(String.format(Locale.US, "App Storage:    %.1f MB · Cache: %.1f MB\n", filesMb, cacheMb))
            append("Service:        ${if (JarvisService.running) "Running (${JarvisService.phase})" else "Idle / Stopped"}\n")
            append("Power Preset:   ${cursorStore.performanceMode.label}")
        }

        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        errorsText.text = if (snap.errors.isEmpty()) {
            "No performance errors recorded."
        } else {
            snap.errors.take(10).joinToString("\n") {
                "[${fmt.format(Date(it.timestampMs))}] ${it.source}: ${it.message}"
            }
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
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@PerformanceCenterActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(2), dp(16), dp(2), dp(6))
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
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
