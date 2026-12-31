package com.jarvis.assistant.ui

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.profiles.AiProfileStore
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.service.JarvisService.Companion.Phase
import kotlin.math.abs

/**
 * Floating customizable AI Orb shown over other apps while you are not inside Jarvis.
 * Renders the active AI profile's live [ArcReactorView] (all 15 designs, 7 shapes, colors,
 * size, and transparency). Tap to talk/stop, drag anywhere with edge-snapping & position
 * persistence, long-press to open the app (or quick access to profiles/Orb Studio from inside).
 *
 * Uses the existing Accessibility overlay (no extra SYSTEM_ALERT_WINDOW permission required when
 * phone control is enabled), steps aside while phone control automates taps, and hides on the
 * lock screen and inside the Jarvis app itself.
 */
class FloatingBubble(private val service: AccessibilityService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val density = service.resources.displayMetrics.density
    private val settings = Settings(service)
    private val profileStore = AiProfileStore(service)
    private var view: ArcReactorView? = null
    private var params: WindowManager.LayoutParams? = null
    private var snap: ValueAnimator? = null
    private var lastAppliedSizePx = -1

    /** The app in front, as last reported by the accessibility service (null until known). */
    @Volatile var foreground: String? = null

    /** Set when the screen goes off and cleared on unlock, so the bubble never shows on the lock screen. */
    @Volatile var awaitingUnlock = false

    private val size get() = (settings.bubbleSizeDp * density).toInt()
    private val rest = Runnable {
        view?.animate()?.alpha(settings.bubbleAlpha)?.setDuration(400)?.start()
    }
    private val refreshNow = Runnable { apply() }

    val isShowing get() = view != null

    /** Shows or hides the bubble and syncs it with the active AI profile's Orb design. */
    fun refresh() {
        main.removeCallbacks(refreshNow)
        main.post(refreshNow)
    }

    private fun apply() {
        val locked = awaitingUnlock || service.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val phase = if (JarvisService.running) JarvisService.phase else Phase.OFF
        if (!shouldShow(settings.showBubble, locked, foreground, service.packageName, phase)) {
            hide()
            return
        }
        val desiredSize = size
        val v = view ?: create() ?: return
        val p = params
        if (p != null && desiredSize != lastAppliedSizePx) {
            p.width = desiredSize
            p.height = desiredSize
            lastAppliedSizePx = desiredSize
            runCatching { wm.updateViewLayout(v, p) }
        }
        val profile = profileStore.activeProfile()
        v.orbConfig = profile.orbConfig
        v.compact = true
        v.animate = !settings.lowPowerMode && !profile.orbConfig.disableAnimations
        v.contentDescription = "${profile.name}: ${service.getString(R.string.bubble_description)}"
        v.amplitude = JarvisService.audioLevel
        v.mode = when {
            phase == Phase.OFF -> ArcReactorView.Mode.OFF
            JarvisService.paused -> ArcReactorView.Mode.PAUSED
            JarvisService.speaking -> ArcReactorView.Mode.SPEAKING
            phase == Phase.LISTENING -> ArcReactorView.Mode.LISTENING
            phase == Phase.WORKING -> ArcReactorView.Mode.EXECUTING
            else -> ArcReactorView.Mode.IDLE
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        params = null
        lastAppliedSizePx = -1
        snap?.cancel()
        main.removeCallbacks(rest)
        v.animate().scaleX(0.3f).scaleY(0.3f).alpha(0f).setDuration(160)
            .withEndAction { runCatching { wm.removeView(v) } }.start()
    }

    fun hideImmediate() {
        main.removeCallbacksAndMessages(null)
        snap?.cancel()
        snap = null
        val v = view ?: return
        view = null
        params = null
        lastAppliedSizePx = -1
        runCatching { v.animate().cancel() }
        runCatching { wm.removeViewImmediate(v) }
    }

    // ---- Taps ----

    private fun onTap() {
        val phase = if (JarvisService.running) JarvisService.phase else Phase.OFF
        when (phase) {
            Phase.LISTENING, Phase.WORKING -> service.startService(
                Intent(service, JarvisService::class.java).setAction(JarvisService.ACTION_STOP_TASK),
            )
            else -> {
                if (!runCatching { JarvisService.start(service, JarvisService.ACTION_LISTEN) }.getOrDefault(false)) {
                    openApp()
                    return
                }
                if (phase == Phase.OFF) main.postDelayed({ if (!JarvisService.running) openApp() }, 2500)
            }
        }
    }

    private fun openApp() {
        runCatching {
            service.startActivity(Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    // ---- Window ----

    @SuppressLint("ClickableViewAccessibility")
    private fun create(): ArcReactorView? {
        val profile = profileStore.activeProfile()
        val v = ArcReactorView(service).apply {
            compact = true
            orbConfig = profile.orbConfig
            animate = !settings.lowPowerMode && !profile.orbConfig.disableAnimations
            contentDescription = "${profile.name}: ${service.getString(R.string.bubble_description)}"
        }
        val metrics = service.resources.displayMetrics
        val curSize = size
        lastAppliedSizePx = curSize
        val p = WindowManager.LayoutParams(
            curSize, curSize,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (settings.bubbleOnLeft) 0 else metrics.widthPixels - curSize
            y = (settings.bubbleY * metrics.heightPixels).toInt().coerceIn(0, maxOf(0, metrics.heightPixels - curSize))
            title = "Jarvis Orb"
        }
        v.setOnTouchListener(Dragger(v, p))
        return try {
            wm.addView(v, p)
            v.scaleX = 0.3f
            v.scaleY = 0.3f
            v.alpha = 0f
            v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(300)
                .setInterpolator(SpringInterpolator(0.6f)).start()
            view = v
            params = p
            main.postDelayed(rest, RESTING_AFTER_MS)
            v
        } catch (e: Exception) {
            null
        }
    }

    private inner class Dragger(private val v: View, private val p: WindowManager.LayoutParams) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(service).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private var longPressed = false
        private val longPress = Runnable {
            longPressed = true
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            openApp()
        }

        override fun onTouch(view: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snap?.cancel()
                    main.removeCallbacks(rest)
                    v.animate().alpha(1f).scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                    downX = e.rawX
                    downY = e.rawY
                    startX = p.x
                    startY = p.y
                    dragging = false
                    longPressed = false
                    main.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop) && !longPressed) {
                        dragging = true
                        main.removeCallbacks(longPress)
                    }
                    if (dragging) {
                        p.x = startX + dx.toInt()
                        p.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(v, p) }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPress)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    if (dragging) settle(v, p)
                    else if (!longPressed && e.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                        onTap()
                    }
                    main.postDelayed(rest, RESTING_AFTER_MS)
                }
            }
            return true
        }
    }

    private fun settle(v: View, p: WindowManager.LayoutParams) {
        val metrics = service.resources.displayMetrics
        val curSize = size
        val (x, y) = settledPosition(p.x, p.y, curSize, metrics.widthPixels, metrics.heightPixels)
        settings.bubbleOnLeft = x == 0
        settings.bubbleY = y.toFloat() / metrics.heightPixels.coerceAtLeast(1)
        val fromX = p.x
        val fromY = p.y
        snap = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                p.x = (fromX + (x - fromX) * f).toInt()
                p.y = (fromY + (y - fromY) * f).toInt()
                if (view === v) runCatching { wm.updateViewLayout(v, p) }
            }
            start()
        }
    }

    companion object {
        const val SIZE_DP = 60
        private const val RESTING_AFTER_MS = 3500L

        fun shouldShow(enabled: Boolean, locked: Boolean, foreground: String?, ownPackage: String, phase: Phase): Boolean =
            enabled && !locked && foreground != ownPackage && phase != Phase.WORKING

        fun settledPosition(x: Int, y: Int, size: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
            val left = x + size / 2 < screenWidth / 2
            return (if (left) 0 else screenWidth - size) to y.coerceIn(0, maxOf(0, screenHeight - size))
        }
    }
}
