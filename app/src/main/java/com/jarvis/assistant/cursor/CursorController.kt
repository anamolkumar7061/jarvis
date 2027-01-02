package com.jarvis.assistant.cursor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import com.jarvis.assistant.cursor.intelligence.CursorMovementCommandContract
import com.jarvis.assistant.tasks.TaskOrchestrator
import org.json.JSONObject
import java.io.File

/**
 * Persists Multi-Cursor preferences, movement profiles & sound profiles.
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

    fun movementProfiles(): List<CursorMovementProfile> =
        CursorMovementProfile.listFromJson(prefs.getString(KEY_MOVEMENT_PROFILES, null))

    fun saveMovementProfile(profile: CursorMovementProfile) {
        val clean = profile.normalized()
        val updated = movementProfiles().filterNot { it.name.equals(clean.name, ignoreCase = true) } + clean
        prefs.edit().putString(KEY_MOVEMENT_PROFILES, CursorMovementProfile.listToJson(updated)).apply()
    }

    fun deleteMovementProfile(name: String): Boolean {
        if (CursorMovementProfile.BUILT_INS.any { it.name.equals(name, ignoreCase = true) }) return false
        val updated = movementProfiles().filterNot { it.name.equals(name, ignoreCase = true) }
        prefs.edit().putString(KEY_MOVEMENT_PROFILES, CursorMovementProfile.listToJson(updated)).apply()
        return true
    }

    /** Applies a [CursorMovementProfile] onto [base] config without losing unrelated visual/audio settings. */
    fun applyMovementProfile(profile: CursorMovementProfile, base: CursorConfig = load()): CursorConfig {
        val clean = profile.normalized()
        val next = base.copy(
            activeMovementProfileName = clean.name,
            pathStyle = clean.pathStyle,
            movementMode = clean.pathStyle.baseMode,
            speedPreset = clean.speedPreset,
            trailLength = clean.trailLength,
            effectIntensity = clean.animationIntensity,
            soundsEnabled = clean.soundEnabled,
            soundStyle = clean.soundStyle,
            showFocusRing = clean.hoverEffectsEnabled,
            showClickPulse = clean.clickFeedbackEnabled,
            showRipple = clean.clickFeedbackEnabled,
        ).normalized()
        save(next)
        return next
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

    fun exportProfileJson(config: CursorConfig = load()): String = JSONObject()
        .put("schema", "jarvis_cursor_profile_v1")
        .put("exportedAtMs", System.currentTimeMillis())
        .put("performanceMode", performanceMode.id)
        .put("config", config.normalized().toJson())
        .toString(2)

    fun importProfileJson(raw: String): CursorConfig? = runCatching {
        val obj = JSONObject(raw)
        val cfgObj = obj.optJSONObject("config") ?: obj
        val parsed = CursorConfig.fromJson(cfgObj)
        obj.optString("performanceMode").takeIf { it.isNotBlank() }?.let {
            performanceMode = PerformanceMode.fromId(it)
        }
        save(parsed)
        parsed
    }.getOrNull()

    fun resetToDefaults(): CursorConfig {
        val def = CursorConfig()
        performanceMode = PerformanceMode.BALANCED
        save(def)
        return def
    }

    companion object {
        const val PREFS_NAME = "cursor_studio"
        private const val KEY_CONFIG = "config"
        private const val KEY_PERF_MODE = "perf_mode"
        private const val KEY_SOUND_PROFILES = "sound_profiles"
        private const val KEY_MOVEMENT_PROFILES = "movement_profiles"
    }
}

/**
 * Component #2 — Cursor Overlay Controller (PART B upgraded).
 * Built on [CursorManager] so every overlay attach, smart path move, fade-out, removal,
 * interrupt, word nav, and reconnect follows the strict 13-state FSM with zero lingering overlays.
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
        onStopAudio = {
            sounds.cancelTransientSounds()
        },
        context = service,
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

    /** Executes a PART A [CursorMovementCommandContract] through the PART B Pathfinder & Sound Engine. */
    fun executeContract(contract: CursorMovementCommandContract) {
        showAction(
            x = contract.targetX,
            y = contract.targetY,
            state = contract.actionState,
            label = contract.label,
            click = contract.actionState == CursorActionState.CLICKING || contract.actionState == CursorActionState.DOUBLE_CLICKING,
        )
    }

    fun showAction(
        x: Float,
        y: Float,
        state: CursorActionState,
        label: String = state.label,
        click: Boolean = false,
        interactionType: CursorInteractionType? = null,
        scrollDirection: String = "down",
        completeAndHideAfter: Boolean = false,
    ) {
        main.post {
            val cfg = store.load()
            if (!cfg.masterEnabled || !cfg.externalOverlayEnabled) return@post
            val wasAttached = view != null
            val v = ensureView(cfg) ?: return@post
            v.config = cfg
            v.performanceMode = store.performanceMode
            manager.position.updateViewport(v.width.takeIf { it > 0 } ?: 720, v.height.takeIf { it > 0 } ?: 1280)
            if (!wasAttached || manager.state.lifecycle.isTerminal) {
                manager.startTask("action-${System.currentTimeMillis() % 10000}")
                sounds.play(CursorSoundEvent.SPAWN, cfg)
            }
            val profile = store.movementProfiles().firstOrNull { it.name.equals(cfg.activeMovementProfileName, ignoreCase = true) }
            val clampedX = manager.movement.clampX(x, manager.position.viewportWidth.toFloat())
            val clampedY = manager.movement.clampY(y, manager.position.viewportHeight.toFloat())
            val cmd = manager.requestMove(clampedX, clampedY, cfg, state, label, profile = profile)
            val dur = cmd?.durationMs ?: cfg.effectiveMoveDurationMs()

            // Synchronize sound & visual strictly with actual outcome: ERROR never plays click sound/animation!
            if (state == CursorActionState.ERROR) {
                v.moveTo(clampedX, clampedY, CursorActionState.ERROR, label.ifBlank { "Action Failed" }, durationMs = dur, plannedPath = cmd?.path)
                v.setState(CursorActionState.ERROR, label.ifBlank { "Action Failed" })
                sounds.play(CursorSoundEvent.ERROR, cfg)
                manager.position.updatePrimaryPosition(clampedX, clampedY)
                manager.failTask(manager.state.activeTaskId, label.ifBlank { "Action failed" }, cfg)
                return@post
            }

            when {
                click || state == CursorActionState.DOUBLE_CLICKING -> {
                    v.triggerClick(
                        clampedX,
                        clampedY,
                        doubleClick = state == CursorActionState.DOUBLE_CLICKING,
                        label = label,
                        plannedPath = cmd?.path,
                    )
                    val ev = when {
                        interactionType != null -> manager.interaction.soundFor(interactionType)
                        state == CursorActionState.DOUBLE_CLICKING -> CursorSoundEvent.DOUBLE_CLICK
                        state == CursorActionState.LONG_PRESSING -> CursorSoundEvent.LONG_PRESS
                        else -> CursorSoundEvent.CLICK
                    }
                    sounds.play(ev, cfg)
                }
                state == CursorActionState.LONG_PRESSING -> {
                    v.triggerLongPress(clampedX, clampedY, label)
                    sounds.play(CursorSoundEvent.LONG_PRESS, cfg)
                }
                state == CursorActionState.SCROLLING -> {
                    v.triggerScroll(clampedX, clampedY, scrollDirection, label)
                    sounds.play(CursorSoundEvent.SCROLL, cfg)
                }
                state == CursorActionState.TYPING -> {
                    v.triggerTyping(clampedX, clampedY, label)
                    sounds.play(CursorSoundEvent.TYPING, cfg)
                }
                else -> {
                    v.moveTo(clampedX, clampedY, state, label, durationMs = dur, mode = cfg.movementMode, plannedPath = cmd?.path)
                    val ev = when (state) {
                        CursorActionState.HOVERING -> CursorSoundEvent.HOVER
                        CursorActionState.WORD_NAV -> CursorSoundEvent.WORD_NAV
                        CursorActionState.SELECTING -> CursorSoundEvent.TEXT_SELECTION
                        CursorActionState.DRAGGING -> CursorSoundEvent.DRAG_MOVE
                        CursorActionState.COMPLETED -> CursorSoundEvent.TASK_COMPLETE
                        else -> CursorSoundEvent.MOVE
                    }
                    sounds.play(ev, cfg)
                }
            }

            manager.position.updatePrimaryPosition(clampedX, clampedY)

            if (state == CursorActionState.COMPLETED || completeAndHideAfter) {
                manager.completeTask(manager.state.activeTaskId, cfg)
            } else {
                manager.lifecycle.scheduleIdleHide(cfg.idleHideMs, cfg.fadeOutMs)
            }
        }
    }

    /** Steps the overlay cursor smoothly across resolved word bounds, then fades & hides cleanly. */
    fun navigateWords(
        words: List<CursorWordBounds>,
        mode: TextNavMode = TextNavMode.WORD,
        onComplete: (() -> Unit)? = null,
    ) {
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
            val stepMs = cfg.effectiveWordNavMs(mode)
            var index = 0
            val runner = object : Runnable {
                override fun run() {
                    if (manager.state.lifecycle.isTerminal || manager.state.lifecycle == CursorLifecycleState.IDLE) {
                        v.setHighlightBox(null)
                        wordNavRunnable = null
                        return
                    }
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
                        if (mode == TextNavMode.WORD || mode == TextNavMode.CHARACTER) CursorActionState.WORD_NAV else CursorActionState.SELECTING,
                        wb.word.take(18),
                        durationMs = stepMs,
                        mode = if (mode == TextNavMode.DIRECT) CursorMovementMode.INSTANT else CursorMovementMode.WORD_STEP,
                    )
                    manager.position.setActiveWordBounds(wb)
                    manager.position.updatePrimaryPosition(wb.centerX, wb.centerY)
                    sounds.play(if (mode == TextNavMode.SENTENCE || mode == TextNavMode.PARAGRAPH) CursorSoundEvent.TEXT_SELECTION else CursorSoundEvent.WORD_NAV, cfg)
                    main.postDelayed(this, stepMs.coerceAtLeast(24L))
                }
            }
            wordNavRunnable = runner
            main.post(runner)
        }
    }

    /** Stops word navigation immediately if text layout changes or task cancels. */
    fun cancelWordNavigation() {
        main.post {
            cancelWordNav()
            view?.setHighlightBox(null)
        }
    }

    fun completeTask(taskId: String = "") {
        main.post {
            cancelWordNav()
            val cfg = store.load()
            if (view == null && manager.state.lifecycle == CursorLifecycleState.IDLE) return@post
            view?.setHighlightBox(null)
            view?.setDragAnchor(null, null)
            view?.setState(CursorActionState.COMPLETED, "Task Completed")
            sounds.play(CursorSoundEvent.TASK_COMPLETE, cfg)
            manager.completeTask(taskId.ifBlank { manager.state.activeTaskId }, cfg)
        }
    }

    fun failTask(taskId: String = "", reason: String = "Action Failed") {
        main.post {
            cancelWordNav()
            val cfg = store.load()
            if (view == null && manager.state.lifecycle == CursorLifecycleState.IDLE) return@post
            view?.setHighlightBox(null)
            view?.setDragAnchor(null, null)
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

    fun emergencyStopAll(reason: String = "Emergency Stop All"): Int {
        val taskStops = TaskOrchestrator.emergencyStopAll()
        val mgrStops = manager.emergencyStopAll(reason)
        main.post {
            cancelWordNav()
            sounds.stopAll()
            val cfg = store.load()
            if (cfg.soundsEnabled && !cfg.soundMuted) sounds.play(CursorSoundEvent.CANCELLED, cfg)
            removeViewImmediate()
        }
        return taskStops + mgrStops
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
            cancelWordNav()
            sounds.stopAll()
            removeViewImmediate()
            manager.recover("Accessibility reconnected")
        }
    }

    fun demoMultiCursors(count: Int) {
        val logicalTotal = count.coerceIn(1, 1000)
        // Render up to 64 live Canvas sprites simultaneously for silky 60fps overlay performance
        // while tracking the full requested swarm count (up to 1000) on the Dynamic Island badge.
        val visualTarget = logicalTotal.coerceAtMost(64)
        val cfg = store.load().copy(visualCursorCount = maxOf(store.load().visualCursorCount, logicalTotal))
        store.save(cfg)
        val palette = CursorConfig.MULTI_CURSOR_PALETTE
        val goldenAngle = 2.3999632f
        val descriptors = (0 until visualTarget).map { idx ->
            val fx: Float
            val fy: Float
            if (visualTarget == 1) {
                fx = 0.50f; fy = 0.45f
            } else if (visualTarget <= 3) {
                val preset = listOf(0.32f to 0.42f, 0.72f to 0.34f, 0.54f to 0.64f)
                fx = preset[idx].first; fy = preset[idx].second
            } else {
                val frac = (idx + 0.5f) / visualTarget.toFloat()
                val radius = kotlin.math.sqrt(frac) * 0.40f
                val theta = idx * goldenAngle
                fx = (0.50f + kotlin.math.cos(theta) * radius).coerceIn(0.08f, 0.92f)
                fy = (0.48f + kotlin.math.sin(theta) * radius).coerceIn(0.14f, 0.86f)
            }
            val label = when {
                idx == 0 && logicalTotal > 64 -> "Swarm $logicalTotal"
                idx == 0 -> "Primary"
                idx == 1 -> "Scanner"
                idx == 2 -> "Typer"
                else -> "Unit #${idx + 1}"
            }
            CursorTaskDescriptor(
                cursorId = "demo-$idx",
                taskId = "demo-task-$idx",
                label = label,
                agentName = if (idx == 0) "Jarvis" else "Node ${idx + 1}",
                colorHex = palette[idx % palette.size],
                shape = cfg.shape,
                style = cfg.style,
                targetXNorm = fx,
                targetYNorm = fy,
                status = if (idx % 3 == 2) CursorActionState.TYPING else CursorActionState.CLICKING,
                isPrimary = idx == 0,
                progressPct = ((idx + 1) * 100 / visualTarget).coerceIn(5, 100),
            )
        }
        syncTasks(descriptors)
        main.postDelayed({ syncTasks(emptyList()) }, 5000L)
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
        manager.perf.detachDeviceMonitoring()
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
        private var activeControllerRef: java.lang.ref.WeakReference<CursorOverlayController>? = null

        var activeController: CursorOverlayController?
            get() = activeControllerRef?.get()
            set(value) {
                activeControllerRef = if (value == null) null else java.lang.ref.WeakReference(value)
            }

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
