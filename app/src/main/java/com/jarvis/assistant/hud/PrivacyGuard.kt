package com.jarvis.assistant.hud

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import com.jarvis.assistant.Settings
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.security.DiagnosticLog
import java.io.File

/**
 * Privacy-by-design helpers:
 * - Auto-clear clipboard after pasting sensitive text
 * - FLAG_SECURE window protection (hides recents preview & blocks screenshots)
 * - Full secure "Clear my data" wipe across DataStore, SQLite caches, trash, clipboard, and keys
 */
object PrivacyGuard {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingClear: Runnable? = null

    fun applySecureFlag(activity: Activity, enabled: Boolean) {
        if (enabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /** Clears the system clipboard immediately (API 28+ clearPrimaryClip, safe empty clip fallback below). */
    fun clearClipboardNow(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cm.clearPrimaryClip()
        } else {
            cm.setPrimaryClip(ClipData.newPlainText("", ""))
        }
        true
    }.getOrDefault(false)

    /** Schedules clipboard auto-clear after paste to prevent lingering copied secrets. */
    fun scheduleClipboardClear(context: Context, delayMs: Long = 3_000L) {
        val app = context.applicationContext
        pendingClear?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            clearClipboardNow(app)
            pendingClear = null
        }
        pendingClear = r
        mainHandler.postDelayed(r, delayMs.coerceAtLeast(250L))
    }

    /** Reads clipboard text once and optionally schedules automatic clipboard clearing. */
    fun readAndMaybeClearClipboard(context: Context, autoClear: Boolean): String? = runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.takeIf { it.isNotEmpty() }
            ?: return null
        if (autoClear) scheduleClipboardClear(context, 1_500L)
        text
    }.getOrNull()

    /**
     * Performs a complete local privacy wipe:
     * DataStore prefs, offline QA cache & notes, trash files, MemoryStore, clipboard,
     * diagnostic logs, and stored API keys.
     */
    suspend fun secureClearAllData(context: Context, hudPrefs: HudPreferences) {
        val app = context.applicationContext
        runCatching { hudPrefs.clearAll() }
        runCatching { LocalQaCache.get(app).clearAll() }
        runCatching { MemoryStore.get(app).clearAll() }
        runCatching { Settings(app).clearAllApiKeys() }
        runCatching { DiagnosticLog.clear(app) }
        runCatching { FileActionService(app).emptyTrash() }
        runCatching { File(app.filesDir, FileActionService.WORKSPACE_DIR).deleteRecursively() }
        runCatching { clearClipboardNow(app) }
    }
}
