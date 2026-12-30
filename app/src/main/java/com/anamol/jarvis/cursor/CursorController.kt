package com.anamol.jarvis.cursor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import org.json.JSONObject
import java.io.File

/**
 * Persists Multi-Cursor preferences & sound profiles and manages the non-blocking
 * Accessibility overlay used to display live visual cursor feedback over authorized actions.
 *
 * Uses `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE` so it NEVER blocks user touch input or
 * bypasses Android touch security.
 */
class CursorStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val customCursorDir: File
        get() = File(app.filesDir, "cursors").apply { mkdirs() }

    fun load(): CursorConfig = runCatching {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return CursorConfig()
        CursorConfig.fromJson(JSONObject(raw))
    }.getOrDefault(CursorConfig())

    fun save(config: CursorConfig) {
        prefs.edit().putString(KEY_CONFIG, config.normalized().toJson().toString()).apply()
    }

    var performanceMode: PerformanceMode
        get() = PerformanceMode.fromId(prefs.getString(KEY_PERF_MODE, null))
        set(value) = prefs.edit().putString(KEY_PERF_MODE, value.id).apply()

    fun soundProfiles(): List<CursorSoundProfile> =
        CursorSoundProfile.listFromJson(prefs.getString(KEY_SOUND_PROFILES, null))

    fun saveSoundProfile(profile: CursorSoundProfile) {
        val updated = soundProfiles().filterNot { it.name.equals(profile.name, ignoreCase = true) } + profile
        prefs.edit().putString(KEY_SOUND_PROFILES, CursorSoundProfile.listToJson(updated)).apply()
    }

    /** Copies a user-picked cursor image via Android Photo Picker into private storage. */
    fun importCustomCursorImage(uri: Uri): String? = runCatching {
        val dest = File(customCursorDir, "cursor_${System.currentTimeMillis()}.png")
        app.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        } ?: return null
        if (dest.length() == 0L) {
            dest.delete()
            return null
        }
        dest.name
    }.getOrNull()

    companion object {
        const val PREFS_NAME = "cursor_studio"
        private const val KEY_CONFIG = "config"
        private const val KEY_PERF_MODE = "perf_mode"
        private const val KEY_SOUND_PROFILES = "sound_profiles"
    }
}

/**
 * Coordinates the optional external floating cursor overlay inside [AccessibilityService].
 * Automatically hides after idle timeout so it never lingers on screen or drains battery.
 */
class CursorOverlayController(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val store = CursorStore(service)
    private val sounds = CursorSoundEngine(service)
    private var view: CursorOverlayView? = null
    private val autoHide = Runnable { hide() }

    init {
        com.anamol.jarvis.tasks.TaskOrchestrator.cursorListener = { descriptors ->
            syncTasks(descriptors)
        }
    }

    fun syncTasks(descriptors: List<CursorTaskDescriptor>) {
        main.post {
            val cfg = store.load()
            if (!cfg.masterEnabled || !cfg.externalOverlayEnabled) return@post
            if (descriptors.isEmpty()) {
                view?.setActiveCursorTasks(emptyList())
                main.removeCallbacks(autoHide)
                main.postDelayed(autoHide, cfg.idleHideMs)
                return@post
            }
            val v = ensureView(cfg) ?: return@post
            v.config = cfg
            v.performanceMode = store.performanceMode
            v.setActiveCursorTasks(descriptors)
            main.removeCallbacks(autoHide)
        }
    }

    fun showAction(x: Float, y: Float, state: CursorActionState, label: String = state.label, click: Boolean = false) {
        main.post {
            val cfg = store.load()
            if (!cfg.masterEnabled || !cfg.externalOverlayEnabled) return@post
            val v = ensureView(cfg) ?: return@post
            v.config = cfg
            v.performanceMode = store.performanceMode
            if (click) {
                v.triggerClick(x, y, doubleClick = state == CursorActionState.DOUBLE_CLICKING, label = label)
                sounds.play(
                    if (state == CursorActionState.DOUBLE_CLICKING) CursorSoundEvent.DOUBLE_CLICK else CursorSoundEvent.CLICK,
                    cfg,
                )
            } else {
                v.moveTo(x, y, state, label)
                val ev = when (state) {
                    CursorActionState.TYPING -> CursorSoundEvent.TYPING
                    CursorActionState.SCROLLING -> CursorSoundEvent.SCROLL
                    CursorActionState.COMPLETED -> CursorSoundEvent.TASK_COMPLETE
                    CursorActionState.ERROR -> CursorSoundEvent.ERROR
                    else -> CursorSoundEvent.MOVE
                }
                sounds.play(ev, cfg)
            }
            main.removeCallbacks(autoHide)
            main.postDelayed(autoHide, cfg.idleHideMs)
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        main.removeCallbacks(autoHide)
        runCatching { wm.removeView(v) }
    }

    fun release() {
        com.anamol.jarvis.tasks.TaskOrchestrator.cursorListener = null
        hide()
        sounds.release()
    }

    private fun ensureView(cfg: CursorConfig): CursorOverlayView? {
        view?.let { return it }
        val v = CursorOverlayView(service).apply {
            config = cfg
            performanceMode = store.performanceMode
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "Jarvis Cursor Feedback"
        }
        return runCatching {
            wm.addView(v, params)
            view = v
            v
        }.getOrNull()
    }
}
