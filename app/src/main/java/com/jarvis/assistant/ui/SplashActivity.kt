package com.jarvis.assistant.ui

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.app.AppCompatActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.databinding.ActivitySplashBinding
import com.jarvis.assistant.runtime.DeviceCompatibility
import com.jarvis.assistant.runtime.LocalAgentServer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Super-black brand opening screen for Jarvis.
 * Performs genuine lightweight startup checks (device capability inspection and optional localhost
 * agent server auto-start) off the UI thread before transitioning cleanly into Onboarding or MainActivity.
 */
class SplashActivity : AppCompatActivity() {

    private lateinit var ui: ActivitySplashBinding
    private val mainHandler = Handler(Looper.getMainLooper())
    private val navigated = AtomicBoolean(false)
    @Volatile private var destroyed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ui.splashRoot.padForSystemBars()

        val settings = Settings(this)
        val animationsOn = !settings.lowPowerMode && ValueAnimator.areAnimatorsEnabled()
        if (animationsOn) {
            ui.splashLogo.alpha = 0f
            ui.splashLogo.scaleX = 0.90f
            ui.splashLogo.scaleY = 0.90f
            ui.splashTitle.alpha = 0f
            ui.splashTagline.alpha = 0f
            ui.splashGlow.alpha = 0f

            val ease = DecelerateInterpolator(1.6f)
            ui.splashLogo.animate()
                .alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(420L).setInterpolator(ease).start()
            ui.splashGlow.animate()
                .alpha(1f).setDuration(520L).setInterpolator(ease).start()
            ui.splashTitle.animate()
                .alpha(1f).setStartDelay(120L).setDuration(360L).setInterpolator(ease).start()
            ui.splashTagline.animate()
                .alpha(1f).setStartDelay(180L).setDuration(360L).setInterpolator(ease).start()
        } else {
            ui.splashGlow.alpha = 1f
        }

        val startMs = System.currentTimeMillis()
        Thread({
            runCatching { DeviceCompatibility.inspect(applicationContext) }
            if (!destroyed) {
                mainHandler.post {
                    if (!destroyed) ui.splashStatus.setText(R.string.splash_status_server)
                }
            }
            val server = runCatching { LocalAgentServer.get(applicationContext) }.getOrNull()
            if (server != null && server.runtimeManager.autoStartEnabled && !server.isRunning) {
                runCatching { server.start() }
            }
            if (!destroyed) {
                mainHandler.post {
                    if (!destroyed) {
                        ui.splashStatus.setText(R.string.splash_status_ready)
                        val elapsed = System.currentTimeMillis() - startMs
                        val minReveal = if (animationsOn) 550L else 0L
                        val remaining = (minReveal - elapsed).coerceAtLeast(0L)
                        mainHandler.postDelayed({ proceed(settings.onboarded) }, remaining)
                    }
                }
            }
        }, "jarvis-splash-init").apply {
            isDaemon = true
            start()
        }
    }

    private fun proceed(onboarded: Boolean) {
        if (destroyed || !navigated.compareAndSet(false, true)) return
        val target = if (onboarded) {
            Intent(this, MainActivity::class.java).apply {
                intent?.extras?.let { putExtras(it) }
            }
        } else {
            Intent(this, OnboardingActivity::class.java)
        }
        startActivity(target)
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
