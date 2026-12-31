package com.jarvis.assistant.hud

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class HudOverlaySnapshot(
    val running: Boolean = false,
    val wakeState: String = "Hey Jarvis",
    val transcript: String = "",
    val response: String = "",
    val mode: PersonalityMode = PersonalityMode.JARVIS,
    val activeInteractive: Boolean = false,
)

/**
 * Translucent touch pass-through HUD overlay over any app using SYSTEM_ALERT_WINDOW.
 *
 * Strictly separates:
 * 1. Passive HUD layer (FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE | FLAG_LAYOUT_IN_SCREEN):
 *    shows HUD ring, wake state, live transcript card, and response bubble while allowing
 *    100% of touches to pass straight through to underlying apps (YouTube, Browser, etc.).
 * 2. Selective interactive pill (only shown when [activeInteractive] is true):
 *    compact bottom pill offering Close/Dismiss without blocking the screen.
 */
class HudOverlayService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var passiveView: View? = null
    private var passiveRing: HudRingView? = null
    private var wakeLabel: TextView? = null
    private var transcriptLabel: TextView? = null
    private var responseLabel: TextView? = null
    private var interactivePill: View? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        ensureChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!canDraw(this)) {
            stopSelf()
            return
        }
        attachPassiveLayer()
        _state.value = _state.value.copy(running = true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val wake = intent.getStringExtra(EXTRA_WAKE) ?: _state.value.wakeState
                val transcript = intent.getStringExtra(EXTRA_TRANSCRIPT) ?: _state.value.transcript
                val response = intent.getStringExtra(EXTRA_RESPONSE) ?: _state.value.response
                val modeId = intent.getStringExtra(EXTRA_MODE_ID)
                val mode = if (modeId != null) PersonalityMode.fromId(modeId) else _state.value.mode
                val interactive = intent.getBooleanExtra(EXTRA_INTERACTIVE, false)
                _state.value = HudOverlaySnapshot(
                    running = true,
                    wakeState = wake,
                    transcript = transcript,
                    response = response,
                    mode = mode,
                    activeInteractive = interactive,
                )
                main.post { renderSnapshot(_state.value) }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        detachInteractivePill()
        passiveView?.let { v -> runCatching { wm?.removeViewImmediate(v) } }
        passiveView = null
        _state.value = _state.value.copy(running = false, activeInteractive = false)
        super.onDestroy()
    }

    private fun attachPassiveLayer() {
        val windowManager = wm ?: return
        if (passiveView != null) return

        val density = resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (10 * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(padH, (48 * density).toInt(), padH, padV)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * density).toInt(), (10 * density).toInt(), (16 * density).toInt(), (10 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(190, 6, 12, 18))
                cornerRadius = 22 * density
                setStroke((1.5f * density).toInt(), _state.value.mode.primaryHex.toInt() and 0x00FFFFFF or 0xAA000000.toInt())
            }
        }

        val ringSize = (38 * density).toInt()
        val ring = HudRingView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ringSize, ringSize).apply { marginEnd = (10 * density).toInt() }
        }
        passiveRing = ring

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        wakeLabel = TextView(this).apply {
            text = _state.value.wakeState
            textSize = 11f
            setTextColor(_state.value.mode.primaryHex.toInt())
            letterSpacing = 0.08f
        }
        transcriptLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            maxLines = 2
            visibility = View.GONE
        }
        responseLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.argb(225, 224, 240, 250))
            maxLines = 2
            visibility = View.GONE
        }
        texts.addView(wakeLabel)
        texts.addView(transcriptLabel)
        texts.addView(responseLabel)

        card.addView(ring)
        card.addView(texts)
        root.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            // Passive layer: strictly touch pass-through!
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            title = "JARVIS Passive HUD"
        }

        runCatching {
            windowManager.addView(root, lp)
            passiveView = root
            renderSnapshot(_state.value)
        }.onFailure {
            stopSelf()
        }
    }

    private fun renderSnapshot(s: HudOverlaySnapshot) {
        val accent = s.mode.primaryHex.toInt()
        passiveRing?.accentColor = accent
        passiveRing?.invalidate()
        wakeLabel?.text = "${s.mode.displayName} · ${s.wakeState.uppercase()}"
        wakeLabel?.setTextColor(accent)

        transcriptLabel?.apply {
            if (s.transcript.isBlank()) {
                visibility = View.GONE
            } else {
                text = "“${s.transcript}”"
                visibility = View.VISIBLE
            }
        }
        responseLabel?.apply {
            if (s.response.isBlank()) {
                visibility = View.GONE
            } else {
                text = s.response
                visibility = View.VISIBLE
            }
        }

        if (s.activeInteractive) {
            attachInteractivePill(accent)
        } else {
            detachInteractivePill()
        }
    }

    /** Only attached when the user actively engages with the HUD so idle apps remain 100% pass-through. */
    private fun attachInteractivePill(accent: Int) {
        val windowManager = wm ?: return
        if (interactivePill != null) return
        val density = resources.displayMetrics.density
        val pill = TextView(this).apply {
            text = "DISMISS HUD"
            textSize = 11f
            setTextColor(Color.WHITE)
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
            minHeight = (48 * density).toInt()
            minWidth = (128 * density).toInt()
            setPadding((18 * density).toInt(), (10 * density).toInt(), (18 * density).toInt(), (10 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(230, 10, 16, 22))
                cornerRadius = 24 * density
                setStroke((1.5f * density).toInt(), accent)
            }
            setOnClickListener {
                _state.value = _state.value.copy(activeInteractive = false, transcript = "", response = "")
                renderSnapshot(_state.value)
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (32 * density).toInt()
            title = "JARVIS Action Pill"
        }
        runCatching {
            windowManager.addView(pill, lp)
            interactivePill = pill
        }
    }

    private fun detachInteractivePill() {
        interactivePill?.let { v -> runCatching { wm?.removeViewImmediate(v) } }
        interactivePill = null
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "JARVIS HUD Overlay", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Touch pass-through status HUD over other apps."
                setShowBadge(false)
            },
        )
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, HudOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("J.A.R.V.I.S HUD Overlay")
            .setContentText("Passive touch pass-through active")
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setOngoing(true)
            .build()
    }

    private class HudRingView(context: Context) : View(context) {
        var accentColor: Int = Color.CYAN
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(cx, cy) - 4f
            if (r <= 2f) return

            paint.strokeWidth = 3f
            paint.color = accentColor
            canvas.drawCircle(cx, cy, r, paint)

            paint.strokeWidth = 2f
            paint.alpha = 140
            canvas.drawArc(cx - r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy + r * 0.7f, 20f, 110f, false, paint)
            canvas.drawArc(cx - r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy + r * 0.7f, 200f, 110f, false, paint)

            paint.style = Paint.Style.FILL
            paint.alpha = 230
            canvas.drawCircle(cx, cy, r * 0.22f, paint)
            paint.style = Paint.Style.STROKE
        }
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_hud_overlay"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_UPDATE = "com.jarvis.assistant.hud.UPDATE"
        const val ACTION_STOP = "com.jarvis.assistant.hud.STOP"
        const val EXTRA_WAKE = "wake"
        const val EXTRA_TRANSCRIPT = "transcript"
        const val EXTRA_RESPONSE = "response"
        const val EXTRA_MODE_ID = "mode_id"
        const val EXTRA_INTERACTIVE = "interactive"

        private val _state = MutableStateFlow(HudOverlaySnapshot())
        val state: StateFlow<HudOverlaySnapshot> = _state

        fun canDraw(context: Context): Boolean = AndroidSettings.canDrawOverlays(context)

        fun start(context: Context, mode: PersonalityMode): Boolean {
            if (!canDraw(context)) return false
            val intent = Intent(context, HudOverlayService::class.java)
                .setAction(ACTION_UPDATE)
                .putExtra(EXTRA_MODE_ID, mode.id)
                .putExtra(EXTRA_WAKE, "Hey Jarvis")
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrDefault(false)
        }

        fun pushUpdate(
            context: Context,
            mode: PersonalityMode,
            wakeState: String,
            transcript: String,
            response: String,
            interactive: Boolean = false,
        ) {
            if (!_state.value.running || !canDraw(context)) return
            val intent = Intent(context, HudOverlayService::class.java)
                .setAction(ACTION_UPDATE)
                .putExtra(EXTRA_MODE_ID, mode.id)
                .putExtra(EXTRA_WAKE, wakeState)
                .putExtra(EXTRA_TRANSCRIPT, transcript)
                .putExtra(EXTRA_RESPONSE, response)
                .putExtra(EXTRA_INTERACTIVE, interactive)
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, HudOverlayService::class.java)) }
        }
    }
}
