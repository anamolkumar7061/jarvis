package com.jarvis.assistant.hud

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import java.util.Locale

data class HudTelemetry(
    val online: Boolean = false,
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val powerSaveMode: Boolean = false,
    val memoryUsedPercent: Int = 0,
    val availableRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val languageLabel: String = "English",
)

/**
 * Reads genuine Android device telemetry (connectivity, battery, RAM, power saver)
 * for the top HUD bar and TOOLS System Report.
 */
object TelemetryMonitor {

    fun read(context: Context, languageTag: String = Locale.getDefault().toLanguageTag()): HudTelemetry {
        val app = context.applicationContext
        val online = isOnline(app)
        val (batPct, charging) = readBattery(app)
        val powerSave = runCatching {
            app.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        }.getOrDefault(false)
        val (memPct, availMb, totalMb) = readMemory(app)
        val langLabel = when {
            languageTag.startsWith("hi", ignoreCase = true) -> "Hindi (HI)"
            languageTag.equals("hinglish", ignoreCase = true) -> "Hinglish"
            else -> "English (${languageTag.uppercase(Locale.US)})"
        }
        return HudTelemetry(
            online = online,
            batteryPercent = batPct,
            isCharging = charging,
            powerSaveMode = powerSave,
            memoryUsedPercent = memPct,
            availableRamMb = availMb,
            totalRamMb = totalMb,
            languageLabel = langLabel,
        )
    }

    fun isOnline(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    private fun readBattery(context: Context): Pair<Int, Boolean> = runCatching {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else {
            val bm = context.getSystemService(BatteryManager::class.java)
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 0
        }
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        pct to charging
    }.getOrDefault(0 to false)

    private fun readMemory(context: Context): Triple<Int, Long, Long> = runCatching {
        val am = context.getSystemService(ActivityManager::class.java) ?: return Triple(0, 0L, 0L)
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val total = info.totalMem.coerceAtLeast(1L)
        val used = (total - info.availMem).coerceAtLeast(0L)
        val pct = ((used * 100.0) / total).toInt().coerceIn(0, 100)
        Triple(pct, info.availMem / (1024L * 1024L), total / (1024L * 1024L))
    }.getOrDefault(Triple(0, 0L, 0L))
}
