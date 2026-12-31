package com.jarvis.assistant.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.ai.Connectivity
import com.jarvis.assistant.brain.RoutingPath
import com.jarvis.assistant.search.SearchEngine
import com.jarvis.assistant.tasks.TaskOrchestrator
import com.jarvis.assistant.voice.VoiceTypingHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * SkyDev-style Real-Time Agent Execution Console (v0.6.0).
 * Executes only allowlisted, safe Android actions with numbered live step cards,
 * explicit user approval before writing files via SAF, and full logging into [TaskOrchestrator].
 */
class AgentTaskConsoleActivity : AppCompatActivity() {

    enum class StepStatus(val label: String) {
        PENDING("Pending"),
        RUNNING("Running"),
        COMPLETED("Completed"),
        NEEDS_APPROVAL("Needs Approval"),
        FAILED("Failed"),
    }

    data class AgentStep(
        val index: Int,
        val title: String,
        val toolName: String,
        var status: StepStatus = StepStatus.PENDING,
        var detail: String = "",
    )

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var goalInput: EditText
    private lateinit var stepsContainer: LinearLayout
    private lateinit var logView: TextView

    private val steps = mutableListOf<AgentStep>()
    private val logs = ArrayDeque<String>()
    private var pendingFolderName: String = "JarvisProject"
    private var pendingReadmeContent: String = ""

    private val voiceTypingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = VoiceTypingHelper.extractBestText(res.resultCode, res.data) ?: return@registerForActivityResult
        VoiceTypingHelper.insertDictation(goalInput, spoken)
    }

    private val pickFolderForProject = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri == null) {
            appendLog("SAF folder selection cancelled by user.")
            updateStep("create_project_folder", StepStatus.FAILED, "Cancelled by user.")
            return@registerForActivityResult
        }
        confirmAndCreateProject(treeUri, pendingFolderName, pendingReadmeContent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setOnClickListener { finish() }
        })
        header.addView(TextView(this).apply {
            text = getString(R.string.agent_console_title)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        header.addView(TextView(this).apply {
            text = "ALLOWLISTED"
            typeface = mono
            textSize = 10f
            setTextColor(color(R.color.ok))
            setBackgroundResource(R.drawable.bg_pill)
            setPadding(dp(8), dp(5), dp(8), dp(5))
        })
        root.addView(header)

        root.addView(TextView(this).apply {
            text = getString(R.string.agent_console_sub)
            textSize = 12.5f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(4), dp(4), dp(10))
        })

        goalInput = EditText(this).apply {
            hint = "Goal in Hindi or English (e.g. Check battery & RAM, create project folder)…"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_command)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minimumHeight = dp(48)
            minLines = 2
            gravity = Gravity.TOP or Gravity.START
        }
        root.addView(VoiceTypingHelper.wrapWithMic(this, goalInput) {
            VoiceTypingHelper.launch(this, voiceTypingLauncher, "Speak task goal in Hindi or English…")
        })

        val runRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        runRow.addView(MaterialButton(this).apply {
            text = "Plan & Execute"
            minimumHeight = dp(48)
            setBackgroundColor(color(R.color.accent))
            setTextColor(color(R.color.on_accent))
            cornerRadius = dp(12)
            setOnClickListener { runPlan(goalInput.text?.toString().orEmpty()) }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.3f).apply { marginEnd = dp(8) }
        })
        runRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Create Project"
            minimumHeight = dp(48)
            setTextColor(color(R.color.text))
            strokeColor = ColorStateList.valueOf(color(R.color.stroke))
            cornerRadius = dp(12)
            setOnClickListener { runPlan("Create project folder with README.md") }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        root.addView(runRow)

        root.addView(sectionLabel("Execution Steps"))
        stepsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(stepsContainer)

        root.addView(sectionLabel("Tool Call Log"))
        val logCard = card()
        logView = TextView(this).apply {
            text = "Ready. No arbitrary shell commands are ever executed."
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            setTextIsSelectable(true)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        logCard.addView(logView)
        root.addView(logCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun runPlan(rawGoal: String) {
        val goal = rawGoal.trim()
        if (goal.isEmpty()) {
            Toast.makeText(this, "Enter a goal first.", Toast.LENGTH_SHORT).show()
            return
        }
        steps.clear()
        val planned = planSteps(goal)
        steps.addAll(planned)
        renderSteps()
        appendLog("Planned ${planned.size} allowlisted step(s) for: \"$goal\"")

        val task = TaskOrchestrator.registerExternal(
            instruction = goal,
            executionPath = RoutingPath.LOCAL_FAST,
            assignedAgent = "SkyDev Console",
            requiresUiLock = false,
            sensitive = planned.any { it.toolName == "create_project_folder" },
        )

        io.execute {
            for (step in planned) {
                when (step.toolName) {
                    "device_info" -> {
                        updateStep("device_info", StepStatus.RUNNING, "Reading live Android diagnostics…")
                        val info = collectDeviceInfo()
                        appendLog("device_info → $info")
                        updateStep("device_info", StepStatus.COMPLETED, info)
                    }
                    "memory_search" -> {
                        updateStep("memory_search", StepStatus.RUNNING, "Searching local memory & history…")
                        val resp = SearchEngine.searchOffline(this, goal)
                        val detail = "${resp.results.size} local match(es) found."
                        appendLog("memory_search → $detail")
                        updateStep("memory_search", StepStatus.COMPLETED, detail)
                    }
                    "open_settings" -> {
                        updateStep("open_settings", StepStatus.RUNNING, "Opening Android Settings…")
                        val action = when {
                            goal.contains("wifi", true) || goal.contains("वाईफाई") -> AndroidSettings.ACTION_WIFI_SETTINGS
                            goal.contains("bluetooth", true) || goal.contains("ब्लूटूथ") -> AndroidSettings.ACTION_BLUETOOTH_SETTINGS
                            goal.contains("battery", true) || goal.contains("बैटरी") -> AndroidSettings.ACTION_BATTERY_SAVER_SETTINGS
                            else -> AndroidSettings.ACTION_SETTINGS
                        }
                        runOnUiThread {
                            runCatching { startActivity(Intent(action)) }
                                .onFailure { appendLog("open_settings failed: ${it.message}") }
                        }
                        appendLog("open_settings → $action")
                        updateStep("open_settings", StepStatus.COMPLETED, "Launched $action")
                    }
                    "create_project_folder" -> {
                        pendingFolderName = extractProjectName(goal)
                        pendingReadmeContent = "# $pendingFolderName\n\nCreated with Jarvis v0.6.0 (Agent Execution Console).\n\nGoal: $goal\n"
                        updateStep(
                            "create_project_folder",
                            StepStatus.NEEDS_APPROVAL,
                            "Select a parent folder via Android SAF, then approve writing $pendingFolderName/README.md.",
                        )
                        appendLog("create_project_folder → waiting for user SAF folder & confirmation")
                        runOnUiThread {
                            AlertDialog.Builder(this)
                                .setTitle("Approve Folder & README Creation?")
                                .setMessage("Next, pick a parent folder. Jarvis will ask again before creating \"$pendingFolderName/README.md\".")
                                .setPositiveButton("Choose Folder") { _, _ -> pickFolderForProject.launch(null) }
                                .setNegativeButton(getString(R.string.cancel)) { _, _ ->
                                    updateStep("create_project_folder", StepStatus.FAILED, "User declined approval.")
                                }
                                .show()
                        }
                    }
                }
            }
            TaskOrchestrator.completeExternal(task.taskId, true, "Executed ${planned.size} allowlisted step(s)")
        }
    }

    private fun confirmAndCreateProject(treeUri: Uri, folderName: String, readmeText: String) {
        AlertDialog.Builder(this)
            .setTitle("Confirm Write")
            .setMessage("Create folder \"$folderName\" with README.md inside the selected directory?")
            .setPositiveButton("Approve & Write") { _, _ ->
                io.execute {
                    runCatching {
                        val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                        val projectDirUri = DocumentsContract.createDocument(
                            contentResolver,
                            parentDocUri,
                            DocumentsContract.Document.MIME_TYPE_DIR,
                            folderName,
                        ) ?: error("Could not create folder $folderName")
                        val readmeUri = DocumentsContract.createDocument(
                            contentResolver,
                            projectDirUri,
                            "text/markdown",
                            "README.md",
                        ) ?: error("Could not create README.md")
                        contentResolver.openOutputStream(readmeUri, "wt")?.use { out ->
                            out.write(readmeText.toByteArray(Charsets.UTF_8))
                        } ?: error("Provider denied write access")
                    }.onSuccess {
                        appendLog("create_project_folder → wrote $folderName/README.md")
                        updateStep("create_project_folder", StepStatus.COMPLETED, "Created $folderName/README.md via SAF.")
                        runOnUiThread {
                            Toast.makeText(this, "Created $folderName/README.md", Toast.LENGTH_SHORT).show()
                        }
                    }.onFailure { err ->
                        appendLog("create_project_folder failed: ${err.message}")
                        updateStep("create_project_folder", StepStatus.FAILED, err.message ?: "Write failed")
                    }
                }
            }
            .setNegativeButton(getString(R.string.cancel)) { _, _ ->
                updateStep("create_project_folder", StepStatus.FAILED, "Write declined before commit.")
            }
            .show()
    }

    private fun collectDeviceInfo(): String {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)
        val availMb = mem.availMem / (1024L * 1024L)
        val totalMb = mem.totalMem / (1024L * 1024L)
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val bat = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val online = if (Connectivity.isOnline(this)) "Online" else "Offline"
        return "Android ${Build.VERSION.RELEASE} · RAM ${availMb}/${totalMb} MB free · Battery ${bat}% · $online"
    }

    private fun updateStep(toolName: String, status: StepStatus, detail: String) {
        steps.firstOrNull { it.toolName == toolName }?.let {
            it.status = status
            it.detail = detail
        }
        runOnUiThread { renderSteps() }
    }

    private fun renderSteps() {
        stepsContainer.removeAllViews()
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        steps.forEach { step ->
            val card = card()
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(TextView(this).apply {
                text = "${step.index}. ${step.title}"
                typeface = display
                textSize = 14.5f
                setTextColor(color(R.color.text))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            val statusColor = when (step.status) {
                StepStatus.COMPLETED -> R.color.ok
                StepStatus.FAILED -> R.color.danger
                else -> R.color.accent_silver
            }
            top.addView(TextView(this).apply {
                text = step.status.label.uppercase(Locale.US)
                typeface = mono
                textSize = 10f
                setTextColor(color(statusColor))
            })
            body.addView(top)
            body.addView(TextView(this).apply {
                text = "tool: ${step.toolName}" + if (step.detail.isNotBlank()) "\n${step.detail}" else ""
                typeface = mono
                textSize = 11f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(4), 0, 0)
            })
            card.addView(body)
            stepsContainer.addView(card)
        }
    }

    private fun appendLog(line: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        logs.addFirst("[$stamp] $line")
        while (logs.size > 20) logs.removeLast()
        runOnUiThread { logView.text = logs.joinToString("\n") }
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@AgentTaskConsoleActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(4), dp(14), dp(4), dp(6))
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(14).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)

    companion object {
        val ALLOWLISTED_TOOLS = setOf("device_info", "memory_search", "open_settings", "create_project_folder")

        /** Plans deterministic allowlisted steps from a Hindi/English goal string. */
        fun planSteps(goal: String): List<AgentStep> {
            val g = goal.lowercase(Locale.ROOT)
            val planned = mutableListOf<AgentStep>()
            fun add(title: String, tool: String) {
                if (tool in ALLOWLISTED_TOOLS && planned.none { it.toolName == tool }) {
                    planned += AgentStep(planned.size + 1, title, tool)
                }
            }
            if (g.contains("project") || g.contains("folder") || g.contains("readme") || g.contains("फ़ोल्डर") || g.contains("फोल्डर")) {
                add("Create project folder & README.md (SAF)", "create_project_folder")
            }
            if (g.contains("setting") || g.contains("wifi") || g.contains("bluetooth") || g.contains("सेटिंग") || g.contains("वाईफाई")) {
                add("Open Android Settings shortcut", "open_settings")
            }
            if (g.contains("battery") || g.contains("ram") || g.contains("device") || g.contains("memory") || g.contains("बैटरी") || g.contains("रैम") || g.contains("डिवाइस")) {
                add("Read live device diagnostics", "device_info")
            }
            if (g.contains("search") || g.contains("find") || g.contains("note") || g.contains("history") || g.contains("खोज") || g.contains("याद")) {
                add("Search local memory & history", "memory_search")
            }
            if (planned.isEmpty()) {
                add("Search local memory & history", "memory_search")
                add("Read live device diagnostics", "device_info")
            }
            return planned
        }

        fun extractProjectName(goal: String): String {
            val namedMatch = Regex("(?:named|called)\\s+([A-Za-z0-9_-]{2,28})", RegexOption.IGNORE_CASE).find(goal)
            val projMatch = Regex("\\bproject\\s+([A-Za-z0-9_-]{2,28})", RegexOption.IGNORE_CASE).find(goal)
            val raw = namedMatch?.groupValues?.getOrNull(1)
                ?: projMatch?.groupValues?.getOrNull(1)?.takeUnless { it.equals("named", true) || it.equals("called", true) || it.equals("folder", true) }
                ?: "JarvisProject"
            return raw.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "JarvisProject" }
        }
    }
}
