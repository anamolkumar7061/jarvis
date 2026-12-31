package com.jarvis.assistant.update

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistent preferences for the Jarvis APK update system.
 */
class UpdatePrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var autoCheckEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECK, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_CHECK, value).apply()

    var checkIntervalHours: Int
        get() = prefs.getInt(KEY_INTERVAL_HOURS, UpdateCheckInterval.DAILY.hours)
        set(value) = prefs.edit().putInt(KEY_INTERVAL_HOURS, value).apply()

    var wifiOnlyChecks: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply()

    var includePrereleases: Boolean
        get() = prefs.getBoolean(KEY_INCLUDE_PRERELEASE, false)
        set(value) = prefs.edit().putBoolean(KEY_INCLUDE_PRERELEASE, value).apply()

    var lastCheckedAtMs: Long
        get() = prefs.getLong(KEY_LAST_CHECKED, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_CHECKED, value).apply()

    var lastNotifiedTag: String
        get() = prefs.getString(KEY_LAST_NOTIFIED_TAG, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LAST_NOTIFIED_TAG, value).apply()

    var skippedTag: String
        get() = prefs.getString(KEY_SKIPPED_TAG, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SKIPPED_TAG, value).apply()

    var pendingInstallVersion: String
        get() = prefs.getString(KEY_PENDING_VERSION, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_PENDING_VERSION, value).apply()

    var pendingInstallCode: Int
        get() = prefs.getInt(KEY_PENDING_CODE, -1)
        set(value) = prefs.edit().putInt(KEY_PENDING_CODE, value).apply()

    var cachedLatestTag: String
        get() = prefs.getString(KEY_CACHED_LATEST_TAG, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CACHED_LATEST_TAG, value).apply()

    var cachedLatestUrl: String
        get() = prefs.getString(KEY_CACHED_LATEST_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CACHED_LATEST_URL, value).apply()

    fun shouldRunStartupCheck(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!autoCheckEnabled) return false
        val intervalMs = checkIntervalHours.coerceAtLeast(1) * 3_600_000L
        return (nowMs - lastCheckedAtMs) >= intervalMs
    }

    fun clearSkippedTag() {
        prefs.edit().remove(KEY_SKIPPED_TAG).apply()
    }

    fun clearPendingInstall() {
        prefs.edit().remove(KEY_PENDING_VERSION).remove(KEY_PENDING_CODE).apply()
    }

    data class UpdateHistoryEntry(
        val versionName: String,
        val versionCode: Int,
        val outcome: String,
        val note: String,
        val timestampMs: Long,
    )

    fun recordHistory(versionName: String, versionCode: Int, outcome: String, note: String = "") {
        runCatching {
            val current = history(limit = MAX_HISTORY - 1)
            val arr = org.json.JSONArray()
            arr.put(org.json.JSONObject().apply {
                put("versionName", versionName)
                put("versionCode", versionCode)
                put("outcome", outcome)
                put("note", note.take(180))
                put("timestampMs", System.currentTimeMillis())
            })
            current.forEach { e ->
                arr.put(org.json.JSONObject().apply {
                    put("versionName", e.versionName)
                    put("versionCode", e.versionCode)
                    put("outcome", e.outcome)
                    put("note", e.note)
                    put("timestampMs", e.timestampMs)
                })
            }
            prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
        }
    }

    fun history(limit: Int = 20): List<UpdateHistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY_JSON, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            val list = ArrayList<UpdateHistoryEntry>(arr.length())
            for (i in 0 until minOf(arr.length(), limit)) {
                val o = arr.optJSONObject(i) ?: continue
                list += UpdateHistoryEntry(
                    versionName = o.optString("versionName"),
                    versionCode = o.optInt("versionCode"),
                    outcome = o.optString("outcome"),
                    note = o.optString("note"),
                    timestampMs = o.optLong("timestampMs"),
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "jarvis_update_prefs"
        private const val KEY_AUTO_CHECK = "auto_check_enabled"
        private const val KEY_INTERVAL_HOURS = "check_interval_hours"
        private const val KEY_WIFI_ONLY = "wifi_only_checks"
        private const val KEY_INCLUDE_PRERELEASE = "include_prereleases"
        private const val KEY_LAST_CHECKED = "last_checked_at_ms"
        private const val KEY_LAST_NOTIFIED_TAG = "last_notified_tag"
        private const val KEY_SKIPPED_TAG = "skipped_tag"
        private const val KEY_PENDING_VERSION = "pending_install_version"
        private const val KEY_PENDING_CODE = "pending_install_code"
        private const val KEY_CACHED_LATEST_TAG = "cached_latest_tag"
        private const val KEY_CACHED_LATEST_URL = "cached_latest_url"
        private const val KEY_HISTORY_JSON = "update_history_json"
        private const val MAX_HISTORY = 25
    }
}
