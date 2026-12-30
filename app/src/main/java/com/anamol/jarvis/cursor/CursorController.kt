package com.anamol.jarvis.cursor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import com.anamol.jarvis.tasks.TaskOrchestrator
import org.json.JSONObject
import java.io.File

/**
 * Persists Multi-Cursor preferences & sound profiles.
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
 * Component #2 — Cursor Overlay Controller.
 * Built on [CursorManager] so every overlay attach, move, fade-out, removal, interrupt,
 * and reconnect follows the strict 13-state FSM with zero lingering cursors or orphaned views.
 *
 * Uses `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN` so it NEVER blocks
 * user touch input or bypasses Android touch security.
 */
class CursorOverlayController(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val store = CursorStore(service)
    private val sounds = CursorSoundEngine(service)
    private var view: CursorOverlayView? = null
    private var wordNavRunnable: Runnable? = null

    private val scheduler = object : LifecycleScheduler {
        override fun postDelayed(delayMs: Long, action: Runnable) {
            main.postDelayed(action, delayMs)
        }
        override fun cancel(action: Runnable) {
            main.removeCallbacks(action)
        }
    }

    val manager: CursorManager = CursorManager(
        scheduler = scheduler,
        onStartFadeOut = { fadeMs ->
            main.post { view?.startFadeOut(fadeMs) }
        },
        onRemoveOverlay = {
            main.post { removeViewImmediate() }
        },
    )

    init {
        activeController = this
        TaskOrchestrator.cursorListener = { descriptors ->
            syncTasks(descriptors)
        }
    }

    fun syncTasks(descriptors: List<CursorTaskDescriptor>) {
        main.post {
            val cfg = store.load()
            if (!cfg.masterEnabled || !cfg.externalOverlayEnabled) {
                manager.cancelAll("Overlay disabled")
                return@post
            }
            val managed = manager.multi.syncDescriptors(descriptors, cfg.visualCursorCount)
            if (descriptors.isEmpty()) {
                view?.setActiveCursorTasks(emptyList())
                manager.completeTask(manager.state.activeTaskId, cfg)
                return@post
            }
            val wasAttached = view != null
            val v = ensureView(cfg) ?: return@post
            v.config = cfg
            v.performanceMode = store.performanceMode
            if (!wasAttached) {
                manager.startTask(descriptors.first().taskId)
                sounds.play(CursorSoundEvent.SPAWN, cfg)
            }
            v.setActiveCursorTasks(descriptors)
            manager.recovery.log("INFO", "Overlay", "Synced ${managed.size} cursor(s)")
        }
    }

    fun showAction(
        x: Float,
        y: Float,
        state: CursorActionState,
        label: String = state.label,
        click: Boolean = false,
        interactionType: CursorInteractionType? = null,
    ) {
        main.post {
            val cfg = store.load()
            if (!cfg.masterEnabled || !cfg.externalOverlayEnabled) return@post
            val wasAttached = view != null
            val v = ensureView(cfg) ?: return@post
            v.config = cfg
            v.performanceMode = store.performanceMode
            manager.position.updateViewport(v.width.takeIf { it > 0 } ?: 720, v.height.takeIf { it > 0 } ?: 1280)
            if (!wasAttached) {
                manager.startTask("action-${System.currentTimeMillis() % 10000}")
                sounds.play(CursorSoundEvent.SPAWN, cfg)
            }
            val clampedX = manager.movement.clampX(x, manager.position.viewportWidth.toFloat())
            val clampedY = manager.movement.clampY(y, manager.position.viewportHeight.toFloat())
            val cmd = manager.requestMove(clampedX, clampedY, cfg, state, label)
            val dur = cmd?.durationMs ?: cfg.effectiveMoveDurationMs()

            if (click) {
                v.triggerClick(clampedX, clampedY, doubleClick = state == CursorActionState.DOUBLE_CLICKING, label = label)
                val ev = when {
                    interactionType != null -> manager.interaction.soundFor(interactionType)
                    state == CursorActionState.DOUBLE_CLICKING -> CursorSoundEvent.DOUBLE_CLICK
                    state == CursorActionState.LONG_PRESSING -> CursorSoundEvent.LONG_PRESS
                    else -> CursorSoundEvent.CLICK
                }
                sounds.play(ev, cfg)
            } else {
                v.moveTo(clampedX, clampedY, state, label, durationMs = dur, mode = cfg.movementMode)
                val ev = when (state) {
                    CursorActionState.TYPING -> CursorSoundEvent.TYPING
                    CursorActionState.WORD_NAV -> CursorSoundEvent.WORD_NAV
                    CursorActionState.SELECTING -> CursorSoundEvent.TEXT_SELECTION
                    CursorActionState.SCROLLING -> CursorSoundEvent.SCROLL
                    CursorActionState.DRAGGING -> CursorSoundEvent.DRAG_MOVE
                    CursorActionState.COMPLETED -> CursorSoundEvent.TASK_COMPLETE
                    CursorActionState.ERROR -> CursorSoundEvent.ERROR
                    else -> CursorSoundEvent.MOVE
                }
                sounds.play(ev, cfg)
            }
            manager.position.updatePrimaryPosition(clampedX, clampedY)

            if (state == CursorActionState.COMPLETED) {
                manager.completeTask(manager.state.activeTaskId, cfg)
            } else if (state == CursorActionState.ERROR) {
                manager.failTask(manager.state.activeTaskId, label.ifBlank { "Action failed" }, cfg)
            } else {
                manager.lifecycle.scheduleIdleHide(cfg.idleHideMs, cfg.fadeOutMs)
            }
        }
    }

    /** Steps the overlay cursor smoothly across resolved word bounds, then fades & hides cleanly. */
    fun navigateWords(words: List<CursorWordBounds>, onComplete: (() -> Unit)? = null) {
        if (words.isEmpty()) {
            onComplete?.invoke()
            return
        }
        main.post {
            val cfg = store.load()
            if (!cfg.masterEnabled || !cfg.externalOverlayEnabled) {
                onComplete?.invoke()
                return@post
            }
            cancelWordNav()
            val v = ensureView(cfg) ?: return@post
            v.config = cfg
            v.performanceMode = store.performanceMode
            manager.startTask("word-nav")
            val stepMs = cfg.effectiveWordNavMs()
            var index = 0
            val runner = object : Runnable {
                override fun run() {
                    if (index >= words.size) {
                        v.setHighlightBox(null)
                        manager.completeTask("word-nav", cfg)
                        sounds.play(CursorSoundEvent.TASK_COMPLETE, cfg)
                        wordNavRunnable = null
                        onComplete?.invoke()
                        return
                    }
                    val wb = words[index++]
                    v.setHighlightBox(wb)
                    v.moveTo(
                        wb.centerX,
                        wb.centerY,
                        CursorActionState.WORD_NAV,
                        wb.word.take(18),
                        durationMs = stepMs,
                        mode = CursorMovementMode.WORD_STEP,
                    )
                    manager.position.setActiveWordBounds(wb)
                    manager.position.updatePrimaryPosition(wb.centerX, wb.centerY)
                    sounds.play(CursorSoundEvent.WORD_NAV, cfg)
                    main.postDelayed(this, stepMs.coerceAtLeast(32L))
                }
            }
            wordNavRunnable = runner
            main.post(runner)
        }
    }

    fun completeTask(taskId: String = "") {
        main.post {
            val cfg = store.load()
            if (view == null && manager.state.lifecycle == CursorLifecycleState.IDLE) return@post
            view?.setState(CursorActionState.COMPLETED, "Task Completed")
            sounds.play(CursorSoundEvent.TASK_COMPLETE, cfg)
            manager.completeTask(taskId.ifBlank { manager.state.activeTaskId }, cfg)
        }
    }

    fun failTask(taskId: String = "", reason: String = "Action Failed") {
        main.post {
            val cfg = store.load()
            if (view == null && manager.state.lifecycle == CursorLifecycleState.IDLE) return@post
            view?.setState(CursorActionState.ERROR, reason.take(28))
            sounds.play(CursorSoundEvent.ERROR, cfg)
            manager.failTask(taskId.ifBlank { manager.state.activeTaskId }, reason, cfg)
        }
    }

    fun cancelAll(reason: String = "Cancelled by user") {
        main.post {
            cancelWordNav()
            sounds.stopAll()
            val cfg = store.load()
            if (cfg.soundsEnabled && !cfg.soundMuted) sounds.play(CursorSoundEvent.CANCELLED, cfg)
            manager.cancelAll(reason)
        }
    }

    fun onAccessibilityInterrupt() {
        main.post {
            cancelWordNav()
            sounds.stopAll()
            manager.recover("Accessibility interrupted — cleared overlay")
            removeViewImmediate()
        }
    }

    fun onReconnected() {
        main.post {
            removeViewImmediate()
            manager.recover("Accessibility reconnected")
        }
    }

    fun runSelfCheck(): String = manager.runSelfCheck(store.load())

    fun diagnostics(): CursorDiagnosticsSnapshot = manager.diagnosticsSnapshot(view != null, store.load())

    fun hide() {
        main.post {
            cancelWordNav()
            sounds.stopAll()
            removeViewImmediate()
            manager.state.forceIdle()
        }
    }

    private fun cancelWordNav() {
        wordNavRunnable?.let { main.removeCallbacks(it) }
        wordNavRunnable = null
    }

    private fun removeViewImmediate() {
        val v = view ?: return
        view = null
        runCatching { v.resetEffects() }
        runCatching { wm.removeView(v) }.onFailure {
            manager.recovery.recordError("Overlay", "removeView failed: ${it.message}")
        }
    }

    fun release() {
        if (activeController === this) activeController = null
        TaskOrchestrator.cursorListener = null
        cancelWordNav()
        manager.lifecycle.cancelPending()
        removeViewImmediate()
        sounds.release()
        manager.state.forceIdle()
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
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "Jarvis Cursor Feedback"
        }
        return runCatching {
            wm.addView(v, params)
            view = v
            v
        }.onFailure {
            manager.recovery.recordError("Overlay", "addView failed: ${it.message}")
        }.getOrNull()
    }

    companion object {
        @Volatile
        var activeController: CursorOverlayController? = null

        fun currentDiagnostics(context: Context): CursorDiagnosticsSnapshot {
            activeController?.let { return it.diagnostics() }
            val cfg = CursorStore(context).load()
            val noopScheduler = object : LifecycleScheduler {
                override fun postDelayed(delayMs: Long, action: Runnable) = Unit
                override fun cancel(action: Runnable) = Unit
            }
            val fallback = CursorManager(noopScheduler, {}, {})
            fallback.markWaitingForPermission("Accessibility service is not connected")
            return fallback.diagnosticsSnapshot(overlayAttached = false, config = cfg)
        }
    }
}
