package com.jarvis.assistant.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.jarvis.assistant.R
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.service.JarvisService

/**
 * Displays real, live Android system metrics and quick links to authorized Android settings.
 * Zero fabricated or simulated metrics are ever shown.
 */
class DeviceIntelligenceActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)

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
            text = getString(R.string.device_intel_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_retry)
            iconTint = ColorStateList.valueOf(color(R.color.accent_silver))
            contentDescription = "Refresh device status"
            setOnClickListener { render() }
        })
        root.addView(topBar)

        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(content)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()

        // Battery
        val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) "${(level * 100) / scale}%" else "Unavailable"
        val statusInt = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = statusInt == BatteryManager.BATTERY_STATUS_CHARGING || statusInt == BatteryManager.BATTERY_STATUS_FULL
        val plugged = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Charging (AC)"
            BatteryManager.BATTERY_PLUGGED_USB -> "Charging (USB)"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Charging (Wireless)"
            else -> if (charging) "Full / Charging" else "Discharging"
        }

        // Storage
        val storageText = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
            val totalGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)
            String.format(java.util.Locale.US, "%.1f GB free of %.1f GB", freeGb, totalGb)
        }.getOrDefault("Unavailable")

        // RAM
        val ramText = runCatching {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mem = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mem)
            val availMb = mem.availMem / (1024L * 1024L)
            val totalMb = mem.totalMem / (1024L * 1024L)
            "$availMb MB free of $totalMb MB" + if (mem.lowMemory) " (low memory)" else ""
        }.getOrDefault("Unavailable")

        // Network
        val netText = runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet connected"
                else -> "Connected"
            }
        }.getOrDefault("Unknown")

        // Live metrics card
        val metrics = card()
        val mb = body(metrics)
        mb.addView(sectionTitle("LIVE SYSTEM METRICS"))
        mb.addView(metricRow("Battery", "$batteryPct · $plugged"))
        mb.addView(metricRow("Storage", storageText))
        mb.addView(metricRow("Memory (RAM)", ramText))
        mb.addView(metricRow("Network", netText))
        mb.addView(metricRow("Android", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"))
        mb.addView(metricRow("Device", "${Build.MANUFACTURER} ${Build.MODEL}"))
        content.addView(metrics)

        // Service & permissions status
        val services = card()
        val sb = body(services)
        sb.addView(sectionTitle("ASSISTANT & PERMISSIONS"))
        sb.addView(metricRow("Background service", if (JarvisService.running) "Running (${JarvisService.phase.name})" else "Stopped"))
        sb.addView(metricRow("Phone control (Accessibility)", if (JarvisAccessibilityService.instance != null) "Active" else "Off"))
        sb.addView(metricRow("Microphone", if (Setup.isDone(this, Setup.Item.MICROPHONE)) "Granted" else "Not granted"))
        sb.addView(metricRow("Battery unrestricted", if (Setup.isDone(this, Setup.Item.BACKGROUND)) "Yes" else "Optimized"))
        sb.addView(metricRow("Package ID", packageName))
        content.addView(services)

        // Authorized quick settings controls
        val controls = card()
        val cb = body(controls)
        cb.addView(sectionTitle("AUTHORIZED DEVICE CONTROLS"))
        val links = listOf(
            "Wi-Fi settings" to Intent(AndroidSettings.ACTION_WIFI_SETTINGS),
            "Bluetooth settings" to Intent(AndroidSettings.ACTION_BLUETOOTH_SETTINGS),
            "Display settings" to Intent(AndroidSettings.ACTION_DISPLAY_SETTINGS),
            "Sound & volume" to Intent(AndroidSettings.ACTION_SOUND_SETTINGS),
            "Accessibility settings" to Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS),
            "App info & permissions" to Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
        )
        links.forEach { (title, intent) ->
            cb.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = title
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                setOnClickListener { runCatching { startActivity(intent) } }
            })
        }
        content.addView(controls)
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

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(0, 0, 0, dp(8))
    }

    private fun metricRow(key: String, value: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(5), 0, dp(5))
        addView(TextView(context).apply {
            text = key
            textSize = 13f
            setTextColor(color(R.color.text_dim))
            layoutParams = LinearLayout.LayoutParams(0, -2, 0.9f)
        })
        addView(TextView(context).apply {
            text = value
            typeface = ResourcesCompat.getFont(context, R.font.jetbrains_mono)
            textSize = 12f
            gravity = Gravity.END
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1.3f)
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
