package com.jarvis.assistant.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.contacts.PermissionActivity
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.security.CredentialCipher
import com.jarvis.assistant.security.DiagnosticLog
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

/**
 * Dedicated Security & Privacy Center: Android Keystore protection status,
 * live permission dashboard, screen capture disclosure, safety switches, and clear data controls.
 */
class SecurityActivity : AppCompatActivity() {
    private lateinit var settings: Settings
    private lateinit var keyStatus: TextView
    private lateinit var permList: LinearLayout
    private lateinit var diagLogsText: TextView
    private lateinit var autoIndicator: TextView
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }
        scroll.addView(root)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.security_center)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = getString(R.string.security_intro)
            textSize = 13f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(6), dp(4), dp(14))
        })

        // Keystore Credential Protection Card
        val keyCard = card()
        val keyBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        keyBody.addView(TextView(this).apply {
            text = getString(R.string.security_keystore_title)
            typeface = display
            textSize = 15f
            setTextColor(color(R.color.text))
        })
        keyStatus = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.ok))
            setPadding(0, dp(6), 0, 0)
        }
        keyBody.addView(keyStatus)
        autoIndicator = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setPadding(0, dp(4), 0, 0)
        }
        keyBody.addView(autoIndicator)
        keyCard.addView(keyBody)
        root.addView(keyCard)

        // Screen Capture Disclosure Card
        val disclosureCard = card()
        val disclosureBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        disclosureBody.addView(TextView(this).apply {
            text = getString(R.string.security_disclosure_title)
            typeface = display
            textSize = 15f
            setTextColor(color(R.color.text))
        })
        disclosureBody.addView(TextView(this).apply {
            text = getString(R.string.security_disclosure_body)
            textSize = 13f
            setLineSpacing(dp(2).toFloat(), 1f)
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(6), 0, 0)
        })
        disclosureCard.addView(disclosureBody)
        root.addView(disclosureCard)

        // Safety & Privacy Controls
        root.addView(sectionLabel("Safe Controls"))
        val safetyCard = card()
        val safetyBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(10)) }
        safetyBody.addView(MaterialSwitch(this).apply {
            text = getString(R.string.confirm_sensitive)
            isChecked = settings.confirmSensitive
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, v -> settings.confirmSensitive = v }
        })
        safetyBody.addView(MaterialSwitch(this).apply {
            text = getString(R.string.allow_screenshots)
            isChecked = settings.allowScreenshots
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, v -> settings.allowScreenshots = v }
        })
        safetyBody.addView(MaterialSwitch(this).apply {
            text = getString(R.string.share_memory_cloud)
            isChecked = settings.shareMemoryWithCloud
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, v -> settings.shareMemoryWithCloud = v }
        })
        safetyCard.addView(safetyBody)
        root.addView(safetyCard)

        // Live Permission Dashboard
        root.addView(sectionLabel(getString(R.string.section_permissions)))
        permList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(permList)

        // Clear Data Controls
        root.addView(sectionLabel(getString(R.string.security_data_controls)))
        val dataCard = card()
        val dataBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)) }
        dataBody.addView(dangerRow(getString(R.string.clear_history)) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.confirm_clear_history)
                .setPositiveButton(R.string.delete) { _, _ ->
                    io.execute { runCatching { MemoryStore.get(this).clearHistory() } }
                    Toast.makeText(this, "Task history cleared", Toast.LENGTH_SHORT).show()
                }.setNegativeButton(R.string.cancel, null).show()
        })
        dataBody.addView(dangerRow(getString(R.string.delete_everything)) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.confirm_clear_all)
                .setPositiveButton(R.string.delete) { _, _ ->
                    io.execute { runCatching { MemoryStore.get(this).clearAll() } }
                    Toast.makeText(this, "All memories cleared", Toast.LENGTH_SHORT).show()
                }.setNegativeButton(R.string.cancel, null).show()
        })
        dataBody.addView(dangerRow(getString(R.string.clear_saved_keys)) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.confirm_clear_keys)
                .setPositiveButton(R.string.delete) { _, _ ->
                    settings.clearAllApiKeys()
                    refresh()
                    Toast.makeText(this, "Saved API keys deleted", Toast.LENGTH_SHORT).show()
                }.setNegativeButton(R.string.cancel, null).show()
        })
        dataBody.addView(dangerRow("Clear Connector Tokens & MCP Auth") {
            MaterialAlertDialogBuilder(this)
                .setMessage("Disconnect all connected Connector Hub accounts and clear encrypted connector tokens?")
                .setPositiveButton(R.string.delete) { _, _ ->
                    com.jarvis.assistant.connectors.ConnectorAccountStore(this).clearAllCredentials()
                    refresh()
                    Toast.makeText(this, "Connector credentials cleared", Toast.LENGTH_SHORT).show()
                }.setNegativeButton(R.string.cancel, null).show()
        })
        dataCard.addView(dataBody)
        root.addView(dataCard)

        // Secure Diagnostic Logs Card
        root.addView(sectionLabel(getString(R.string.diagnostic_logs_title)))
        val diagCard = card()
        val diagBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        diagBody.addView(TextView(this).apply {
            text = getString(R.string.diagnostic_logs_sub)
            textSize = 12f
            setTextColor(color(R.color.text_dim))
        })
        diagLogsText = TextView(this).apply {
            typeface = mono
            textSize = 10f
            setTextColor(color(R.color.accent_silver))
            setPadding(0, dp(8), 0, dp(8))
            setTextIsSelectable(true)
        }
        diagBody.addView(diagLogsText)
        diagBody.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.clear_logs)
            isAllCaps = false
            setOnClickListener {
                DiagnosticLog.clear(this@SecurityActivity)
                refresh()
            }
        })
        diagCard.addView(diagBody)
        root.addView(diagCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() {
        val count = settings.savedKeyCount()
        val connAccts = com.jarvis.assistant.connectors.ConnectorAccountStore(this).allAccounts().size
        val mcpCount = com.jarvis.assistant.mcp.McpManager(this).servers().count { it.authToken.isNotBlank() }
        val hw = CredentialCipher.isHardwareBackedAvailable()
        val baseStatus = getString(if (hw) R.string.security_keystore_active else R.string.security_keystore_unavailable, count)
        keyStatus.text = if (connAccts > 0 || mcpCount > 0) {
            "$baseStatus · $connAccts connector acct(s) · $mcpCount MCP token(s)"
        } else baseStatus
        keyStatus.setTextColor(color(if (hw) R.color.ok else R.color.accent_silver))

        val autoOn = JarvisAccessibilityService.instance != null
        autoIndicator.text = if (autoOn) "● ${getString(R.string.automation_live_badge)}" else "○ Screen access inactive"
        autoIndicator.setTextColor(color(if (autoOn) R.color.ok else R.color.text_dim))

        val logs = DiagnosticLog.all(this)
        val df = DateFormat.getTimeInstance(DateFormat.SHORT)
        diagLogsText.text = if (logs.isEmpty()) "No diagnostic events recorded yet."
        else logs.take(15).joinToString("\n") { "[${df.format(Date(it.timestamp))}] ${it.level}/${it.tag}: ${it.message}" }

        permList.removeAllViews()
        Setup.bindRows(this, permList, listOf(Setup.Item.MICROPHONE, Setup.Item.PHONE_CONTROL, Setup.Item.BACKGROUND))
        permList.addView(permissionStatusRow(
            "Contacts & Calling",
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        ) { startActivity(PermissionActivity.intent(this)) })
        if (Build.VERSION.SDK_INT >= 33) {
            permList.addView(permissionStatusRow(
                "Notifications",
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            ) {
                runCatching {
                    startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                }
            })
        }
        val cursorCfg = com.jarvis.assistant.cursor.CursorStore(this).load()
        permList.addView(permissionStatusRow(
            getString(R.string.overlay_feedback_row),
            cursorCfg.masterEnabled && cursorCfg.externalOverlayEnabled && JarvisAccessibilityService.instance != null,
        ) {
            startActivity(Intent(this, CursorStudioActivity::class.java))
        })
    }

    private fun permissionStatusRow(title: String, granted: Boolean, onClick: () -> Unit): MaterialCardView {
        val c = card()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        row.addView(TextView(this).apply {
            text = if (granted) "Granted" else "Manage"
            typeface = ResourcesCompat.getFont(this@SecurityActivity, R.font.jetbrains_mono)
            textSize = 11f
            setTextColor(color(if (granted) R.color.ok else R.color.accent_silver))
        })
        c.addView(row)
        return c
    }

    private fun dangerRow(label: String, onClick: () -> Unit) = MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
        text = label
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setTextColor(color(R.color.danger))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
        setOnClickListener { onClick() }
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text.uppercase()
        typeface = ResourcesCompat.getFont(this@SecurityActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(4), dp(14), dp(4), dp(8))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
