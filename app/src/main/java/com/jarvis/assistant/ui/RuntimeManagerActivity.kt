package com.jarvis.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.runtime.AgentExecutionEngine
import com.jarvis.assistant.runtime.AgentRuntimeManager
import com.jarvis.assistant.runtime.DeviceCompatibility
import com.jarvis.assistant.runtime.DownloadProgress
import com.jarvis.assistant.runtime.ExecutionMode
import com.jarvis.assistant.runtime.InstallStage
import com.jarvis.assistant.runtime.LocalAgentServer
import com.jarvis.assistant.runtime.RuntimeRelease
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.util.concurrent.Executors

/**
 * Full Jarvis Agent Runtime Manager & Local Agent Server Dashboard.
 * Shows genuine device compatibility, execution modes (Non-Root Embedded, OpenCode Bridge,
 * Optional Root), real resumable download progress, SHA-256 verification, rollback/uninstall,
 * localhost server status, Tool Registry overview, and live task execution runner.
 */
class RuntimeManagerActivity : AppCompatActivity() {
    private val bg = Executors.newSingleThreadExecutor()
    private lateinit var server: LocalAgentServer
    private lateinit var mgr: AgentRuntimeManager
    private lateinit var settings: Settings

    private lateinit var compatText: TextView
    private lateinit var modeStatusText: TextView
    private lateinit var stageText: TextView
    private lateinit var progressBar: LinearProgressIndicator
    private lateinit var progressMetaText: TextView
    private lateinit var versionText: TextView
    private lateinit var serverStatusText: TextView
    private lateinit var sessionsText: TextView
    private lateinit var logsText: TextView
    private lateinit var taskOutputText: TextView

    @Volatile private var latestRelease: RuntimeRelease? = null
    @Volatile private var activeTask = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = LocalAgentServer.get(this)
        mgr = server.runtimeManager
        settings = Settings(this)
        settings.runtimeSetupSeen = true

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        scroll.addView(root)

        // Header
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
            text = getString(R.string.runtime_manager_title)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = getString(R.string.runtime_manager_intro)
            textSize = 13f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(6), dp(4), dp(12))
        })

        // 1. Device Compatibility Card
        root.addView(sectionLabel("Device Compatibility"))
        root.addView(card { body ->
            compatText = monoText(mono, 11f, R.color.text)
            body.addView(compatText)
        })

        // 2. Execution Mode Selector
        root.addView(sectionLabel("Execution Mode (Non-Root Default)"))
        root.addView(card { body ->
            modeStatusText = monoText(mono, 11f, R.color.accent_silver)
            body.addView(modeStatusText)
            ExecutionMode.entries.forEach { mode ->
                val btn = outlinedButton(mode.title) {
                    if (mode == ExecutionMode.ROOT_LINUX) {
                        confirmRootMode()
                    } else {
                        mgr.activeMode = mode
                        refreshUi()
                    }
                }
                btn.isAllCaps = false
                body.addView(btn)
                body.addView(TextView(this).apply {
                    text = mode.subtitle
                    textSize = 11f
                    setTextColor(color(R.color.text_dim))
                    setPadding(dp(4), 0, dp(4), dp(8))
                })
            }
        })

        // 3. OpenCode Runtime Installer Card
        root.addView(sectionLabel("OpenCode Runtime Installer"))
        root.addView(card { body ->
            versionText = monoText(mono, 11f, R.color.text)
            body.addView(versionText)

            stageText = TextView(this).apply {
                text = InstallStage.IDLE.label
                typeface = display
                textSize = 14f
                setTextColor(color(R.color.accent_silver))
                setPadding(0, dp(8), 0, dp(6))
            }
            body.addView(stageText)

            progressBar = LinearProgressIndicator(this).apply {
                isIndeterminate = false
                max = 100
                progress = 0
                setIndicatorColor(color(R.color.accent_silver))
                trackColor = color(R.color.surface_high)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }
            }
            body.addView(progressBar)

            progressMetaText = monoText(mono, 10f, R.color.text_dim)
            body.addView(progressMetaText)

            val row1 = buttonRow()
            row1.addView(primaryButton("Check Updates") { checkUpdates() }, weightParams())
            row1.addView(outlinedButton("Install / Resume") { startOrResumeInstall() }, weightParams())
            body.addView(row1)

            val row2 = buttonRow()
            row2.addView(outlinedButton("Pause") { mgr.pauseDownload() }, weightParams())
            row2.addView(outlinedButton("Cancel") { mgr.cancelDownload() }, weightParams())
            row2.addView(outlinedButton("Repair") {
                mgr.repair()
                refreshUi()
                Toast.makeText(this, "Repair check completed.", Toast.LENGTH_SHORT).show()
            }, weightParams())
            body.addView(row2)

            val row3 = buttonRow()
            row3.addView(outlinedButton("Rollback") {
                val ok = mgr.rollback()
                refreshUi()
                Toast.makeText(this, if (ok) "Rolled back to previous version." else "No previous version available.", Toast.LENGTH_SHORT).show()
            }, weightParams())
            row3.addView(outlinedButton("Uninstall") { confirmUninstall() }, weightParams())
            body.addView(row3)
        })

        // 4. Local Agent Server Dashboard
        root.addView(sectionLabel("Local Agent Server (127.0.0.1 Only)"))
        root.addView(card { body ->
            serverStatusText = monoText(mono, 11f, R.color.text)
            body.addView(serverStatusText)
            sessionsText = monoText(mono, 11f, R.color.text_dim).apply { setPadding(0, dp(6), 0, dp(8)) }
            body.addView(sessionsText)

            val row = buttonRow()
            row.addView(primaryButton("Start / Health") {
                bg.execute {
                    val res = server.start(mgr.snapshot(server).serverPort)
                    val healthy = res.isSuccess && server.isHealthy()
                    runOnUiThread {
                        refreshUi()
                        Toast.makeText(
                            this,
                            if (healthy) "Local server healthy on 127.0.0.1:${server.port}"
                            else res.exceptionOrNull()?.message ?: "Server not healthy",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }, weightParams())
            row.addView(outlinedButton("Restart") {
                bg.execute {
                    server.restart()
                    runOnUiThread { refreshUi() }
                }
            }, weightParams())
            row.addView(outlinedButton("Stop") {
                server.stop()
                refreshUi()
            }, weightParams())
            body.addView(row)

            val secRow = buttonRow()
            secRow.addView(outlinedButton("Copy Token") {
                val tok = mgr.getOrCreateServerToken()
                getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Jarvis Local Server Token", tok))
                Toast.makeText(this, "Localhost Bearer token copied (do not share publicly).", Toast.LENGTH_SHORT).show()
            }, weightParams())
            secRow.addView(outlinedButton("Rotate Token") {
                mgr.rotateServerToken()
                refreshUi()
                Toast.makeText(this, "Access token rotated.", Toast.LENGTH_SHORT).show()
            }, weightParams())
            body.addView(secRow)
        })

        // 5. Controlled Agent Runner & Tool Registry
        root.addView(sectionLabel("Run Controlled Agent Task"))
        root.addView(card { body ->
            val input = EditText(this).apply {
                hint = "e.g. List workspace files or inspect anomalyco/opencode"
                setTextColor(color(R.color.text))
                setHintTextColor(color(R.color.text_dim))
                setBackgroundResource(R.drawable.bg_pill)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                textSize = 13f
            }
            body.addView(input)
            val runRow = buttonRow()
            runRow.addView(primaryButton("Execute") {
                val task = input.text?.toString()?.trim().orEmpty()
                if (task.isEmpty()) return@primaryButton
                runAgentTask(task)
            }, weightParams())
            runRow.addView(outlinedButton("Tool Registry (${server.toolRegistry.tools.size})") {
                showToolsDialog()
            }, weightParams())
            body.addView(runRow)

            taskOutputText = monoText(mono, 11f, R.color.accent_silver).apply {
                setPadding(0, dp(8), 0, 0)
                setTextIsSelectable(true)
            }
            body.addView(taskOutputText)
        })

        // 6. Installation & Server Logs
        root.addView(sectionLabel("Runtime & Server Logs"))
        root.addView(card { body ->
            logsText = monoText(mono, 10f, R.color.text_dim).apply {
                setTextIsSelectable(true)
            }
            body.addView(logsText)
            body.addView(outlinedButton("Clear Logs") {
                mgr.clearLogs()
                refreshUi()
            })
        })

        setContentView(scroll)
        scroll.padForSystemBars()
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    override fun onDestroy() {
        bg.shutdownNow()
        super.onDestroy()
    }

    private fun refreshUi() {
        val compat = DeviceCompatibility.inspect(this)
        compatText.text = compat.summaryText() + "\n\n" + compat.compatibilityNotes.joinToString("\n") { "• $it" }

        val snap = mgr.snapshot(server)
        modeStatusText.text = "Active Mode: ${snap.activeMode.title}\nRoot Granted: ${if (snap.rootAccessGranted) "Yes (explicit)" else "No (non-root safe mode)"}"

        val opencodeVer = snap.installedVersion ?: "Not downloaded (optional)"
        val shaBadge = if (snap.sha256Verified) "SHA-256 Verified" else "Not verified"
        versionText.text = "Embedded: ${snap.embeddedVersion}\nOpenCode: $opencodeVer ($shaBadge)" +
            (snap.previousVersion?.let { "\nRollback available: $it" } ?: "") +
            (latestRelease?.let { "\nLatest upstream: ${it.tagName} (${it.sizeBytes / (1024 * 1024)} MB)" } ?: "")

        val stateLabel = if (snap.serverRunning) {
            if (snap.serverHealthy) "● RUNNING & HEALTHY" else "● RUNNING (health check pending)"
        } else "○ STOPPED"
        serverStatusText.text = "$stateLabel\nEndpoint: http://${snap.serverHost}:${snap.serverPort}\nAuth: Bearer token (Keystore-protected)\nActive agent: ${server.activeAgent} · Requests: ${server.totalRequests()}"

        val sess = server.activeSessions()
        sessionsText.text = if (sess.isEmpty()) "Sessions: none active"
        else "Sessions (${sess.size}): " + sess.take(3).joinToString(" | ") { "${it.id}:${it.agentName} [${it.status}]" }

        val combinedLogs = (snap.logs.takeLast(12) + server.recentLogs().takeLast(8))
        logsText.text = if (combinedLogs.isEmpty()) "No runtime events recorded yet." else combinedLogs.joinToString("\n")
    }

    private fun checkUpdates() {
        if (activeTask) return
        activeTask = true
        stageText.text = InstallStage.CHECKING.label
        progressBar.isIndeterminate = true
        bg.execute {
            val res = runCatching { mgr.fetchLatestRelease() }
            runOnUiThread {
                activeTask = false
                progressBar.isIndeterminate = false
                res.onSuccess { rel ->
                    latestRelease = rel
                    stageText.text = "Release found: ${rel.tagName}"
                    progressMetaText.text = "${rel.assetName} · ${rel.sizeBytes / (1024 * 1024)} MB"
                }.onFailure { err ->
                    stageText.text = InstallStage.FAILED.label
                    progressMetaText.text = err.message.orEmpty()
                }
                refreshUi()
            }
        }
    }

    private fun startOrResumeInstall() {
        if (activeTask) return
        val rel = latestRelease
        if (rel == null) {
            checkUpdates()
            Toast.makeText(this, "Checking latest official release first…", Toast.LENGTH_SHORT).show()
            return
        }
        activeTask = true
        bg.execute {
            mgr.downloadAndInstall(rel) { prog -> updateProgress(prog) }
            runOnUiThread {
                activeTask = false
                refreshUi()
            }
        }
    }

    private fun updateProgress(p: DownloadProgress) {
        runOnUiThread {
            stageText.text = p.stage.label
            if (p.totalBytes > 0L) {
                progressBar.isIndeterminate = false
                progressBar.progress = p.percent
            } else {
                progressBar.isIndeterminate = p.stage == InstallStage.CHECKING || p.stage == InstallStage.VERIFYING || p.stage == InstallStage.EXTRACTING
            }
            val speedKb = p.bytesPerSecond / 1024L
            val etaStr = p.etaSeconds?.let { " · ETA ${it}s" } ?: ""
            progressMetaText.text = buildString {
                append(p.message)
                if (speedKb > 0L) append(" · ${speedKb} KB/s$etaStr")
                if (p.error != null) append("\n✗ ${p.error}")
            }
        }
    }

    private fun confirmRootMode() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Optional Advanced Root Mode")
            .setMessage("Root is NOT required for Jarvis or the Embedded Agent Runtime. Only proceed if you intentionally want Jarvis to probe `su` for an isolated Linux environment.")
            .setPositiveButton("Request Root Check") { _, _ ->
                bg.execute {
                    val granted = mgr.probeRootExplicitly()
                    runOnUiThread {
                        if (granted) mgr.activeMode = ExecutionMode.ROOT_LINUX
                        else mgr.activeMode = ExecutionMode.NON_ROOT_EMBEDDED
                        refreshUi()
                        Toast.makeText(
                            this,
                            if (granted) "Root access confirmed (isolated mode enabled)." else "Root denied/unavailable — staying in Non-Root mode.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
            .setNegativeButton("Stay Non-Root", null)
            .show()
    }

    private fun confirmUninstall() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Uninstall OpenCode Runtime?")
            .setMessage("Removes downloaded OpenCode files and partial downloads from app-private storage. The built-in Embedded Agent Runtime remains available.")
            .setPositiveButton("Uninstall") { _, _ ->
                mgr.uninstall()
                latestRelease = null
                refreshUi()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun runAgentTask(task: String) {
        taskOutputText.text = "Planning & running…"
        bg.execute {
            val report = AgentExecutionEngine(this).execute(task) { status ->
                runOnUiThread { taskOutputText.text = status }
            }
            runOnUiThread {
                taskOutputText.text = buildString {
                    append("Session ${report.sessionId} · ${report.agentRole.title}\n")
                    append("Model: ${report.modelUsed}\n\n")
                    append(report.reply)
                    if (report.pendingConfirmation != null) {
                        append("\n\n⚠ Confirmation needed: ${report.pendingConfirmation.confirmationPrompt}")
                    }
                }
                refreshUi()
            }
        }
    }

    private fun showToolsDialog() {
        val text = server.toolRegistry.tools.joinToString("\n\n") { t ->
            "${t.name} [${t.riskLevel.label}]\n${t.purpose}\nPermissions: ${t.requiredPermissions.joinToString(", ")}\nStatus: ${server.toolRegistry.statusOf(t.name)}"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Agent Tool Registry")
            .setMessage(text)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun card(build: (LinearLayout) -> Unit): MaterialCardView {
        val c = MaterialCardView(this).apply {
            setCardBackgroundColor(color(R.color.surface))
            strokeColor = color(R.color.stroke)
            strokeWidth = dp(1)
            radius = dp(16).toFloat()
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        build(body)
        c.addView(body)
        return c
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text.uppercase()
        typeface = ResourcesCompat.getFont(this@RuntimeManagerActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(4), dp(12), dp(4), dp(6))
    }

    private fun monoText(tf: android.graphics.Typeface?, size: Float, colorRes: Int) = TextView(this).apply {
        typeface = tf
        textSize = size
        setTextColor(color(colorRes))
    }

    private fun buttonRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(8), 0, 0)
    }

    private fun weightParams() = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }

    private fun primaryButton(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        setBackgroundColor(color(R.color.accent))
        setTextColor(color(R.color.on_accent))
        setOnClickListener { onClick() }
    }

    private fun outlinedButton(label: String, onClick: () -> Unit) =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(color(R.color.text))
            setOnClickListener { onClick() }
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
