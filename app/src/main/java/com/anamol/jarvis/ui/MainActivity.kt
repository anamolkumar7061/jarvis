package com.anamol.jarvis.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import com.anamol.jarvis.R
import com.anamol.jarvis.Settings
import com.anamol.jarvis.databinding.ActivityMainBinding

/** Home / Models / Settings, switched with the bottom bar. */
class MainActivity : AppCompatActivity() {

    private lateinit var ui: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
        if (!settings.onboarded) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ui.root.padForSystemBars()
        // The root already keeps clear of the navigation bar, so the bottom bar mustn't add its own padding.
        ViewCompat.setOnApplyWindowInsetsListener(ui.nav) { _, insets -> insets }
        ui.nav.setOnItemSelectedListener { item ->
            show(
                when (item.itemId) {
                    R.id.nav_models -> ModelsFragment()
                    R.id.nav_activity -> ActivityFragment()
                    R.id.nav_settings -> SettingsFragment()
                    else -> HomeFragment()
                }
            )
            true
        }
        if (savedInstanceState == null) {
            ui.nav.selectedItemId = intent.getIntExtra(EXTRA_TAB, R.id.nav_home)
            handleShortcut(intent)
            // Ask for anything Android lets an app request directly, every time it's missing.
            if (!Setup.isDone(this, Setup.Item.MICROPHONE)) requestPermissions(Setup.PERMISSIONS, 1)
            // Start the lightweight embedded non-root agent server once on localhost (never re-downloads).
            val server = com.anamol.jarvis.runtime.LocalAgentServer.get(this)
            if (server.runtimeManager.autoStartEnabled && !server.isRunning) {
                Thread({ runCatching { server.start() } }, "jarvis-runtime-autostart").apply {
                    isDaemon = true
                    start()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcut(intent)
    }

    private fun handleShortcut(intent: Intent?) {
        when (intent?.getStringExtra("shortcut")) {
            "tasks" -> ui.nav.selectedItemId = R.id.nav_activity
            "browser" -> startActivity(Intent(this, BrowserAssistantActivity::class.java))
            "device" -> startActivity(Intent(this, DeviceIntelligenceActivity::class.java))
            "talk" -> ui.nav.selectedItemId = R.id.nav_home
        }
    }

    fun goTo(tabId: Int) { ui.nav.selectedItemId = tabId }

    private fun show(fragment: Fragment) {
        supportFragmentManager.beginTransaction().replace(R.id.pages, fragment).commit()
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}
