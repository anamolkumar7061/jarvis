package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.ai.Connectivity
import com.jarvis.assistant.update.UpdateDownloadManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.io.File
import java.util.Locale

/**
 * Storage, downloaded update APKs, cache cleanup, and live system status screen.
 */
class StorageDownloadsActivity : AppCompatActivity() {

    private lateinit var summaryText: TextView
    private lateinit var statusText: TextView
    private lateinit var downloader: UpdateDownloadManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        downloader = UpdateDownloadManager(this)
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
            text = getString(R.string.storage_manage_title)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Storage usage & cleanup card
        val storageCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        }
        val sb = body(storageCard)
        summaryText = TextView(this).apply {
            typeface = mono
            textSize = 12f
            setLineSpacing(dp(4).toFloat(), 1f)
            setTextColor(color(R.color.text))
        }
        sb.addView(summaryText)

        sb.addView(tonalBtn(getString(R.string.storage_clear_updates)) {
            val freed = downloader.clearAllDownloads()
            Toast.makeText(this, getString(R.string.storage_freed_toast, formatBytes(freed)), Toast.LENGTH_SHORT).show()
            render()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) }
        })

        sb.addView(outlinedBtn(getString(R.string.storage_clear_cache)) {
            val freed = deleteChildren(cacheDir)
            Toast.makeText(this, getString(R.string.storage_freed_toast, formatBytes(freed)), Toast.LENGTH_SHORT).show()
            render()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        })
        root.addView(storageCard)

        // System health & shortcuts card
        root.addView(sectionHeader(getString(R.string.system_status_header)))
        val sysCard = card()
        val sysBody = body(sysCard)
        statusText = TextView(this).apply {
            typeface = mono
            textSize = 12f
            setLineSpacing(dp(4).toFloat(), 1f)
            setTextColor(color(R.color.text))
        }
        sysBody.addView(statusText)

        sysBody.addView(outlinedBtn(getString(R.string.open_app_info)) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                )
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) }
        })
        sysBody.addView(outlinedBtn(getString(R.string.open_battery_settings)) {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        })
        sysBody.addView(outlinedBtn(getString(R.string.open_accessibility_settings)) {
            runCatching {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        })
        root.addView(sysCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val updatesBytes = downloader.totalStoredBytes()
        val cacheBytes = dirSize(cacheDir)
        val availBytes = runCatching { StatFs(filesDir.absolutePath).availableBytes }.getOrDefault(0L)
        summaryText.text = buildString {
            append("Downloaded Updates: ${formatBytes(updatesBytes)}\n")
            append("App Cache:          ${formatBytes(cacheBytes)}\n")
            append("Free Device Space:  ${formatBytes(availBytes)}")
        }

        val pm = getSystemService(PowerManager::class.java)
        val ignoringOpt = runCatching { pm?.isIgnoringBatteryOptimizations(packageName) ?: false }.getOrDefault(false)
        val a11y = JarvisAccessibilityService.instance != null
        val online = Connectivity.isOnline(this)
        statusText.text = buildString {
            append("Network:            ${if (online) "Online" else "Offline"}\n")
            append("Accessibility:      ${if (a11y) "Connected" else "Not connected"}\n")
            append("Battery Exemption:  ${if (ignoringOpt) "Granted" else "Restricted / Standard"}\n")
            append("Power Save Mode:    ${if (pm?.isPowerSaveMode == true) "Active" else "Off"}")
        }
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var sum = 0L
        dir.listFiles()?.forEach { f ->
            sum += if (f.isDirectory) dirSize(f) else f.length()
        }
        return sum
    }

    private fun deleteChildren(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        val before = dirSize(dir)
        dir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        return (before - dirSize(dir)).coerceAtLeast(0L)
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
        else -> "$bytes B"
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@StorageDownloadsActivity, R.font.space_grotesk)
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

    private fun body(c: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        c.addView(this)
    }

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        cornerRadius = dp(12)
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
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
