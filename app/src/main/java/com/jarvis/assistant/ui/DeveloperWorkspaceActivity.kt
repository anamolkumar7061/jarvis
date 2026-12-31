package com.jarvis.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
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
import com.jarvis.assistant.Settings
import com.jarvis.assistant.agent.Llm
import com.jarvis.assistant.brain.RoutingPath
import com.jarvis.assistant.files.FileIntelligence
import com.jarvis.assistant.runtime.LocalAgentServer
import com.jarvis.assistant.tasks.TaskOrchestrator
import com.jarvis.assistant.voice.VoiceTypingHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Coding Workspace & OpenCode Companion (v0.5.0):
 * - SAF Project Folder Explorer & single-file loader
 * - In-app code editor
 * - Diff Viewer comparing original file vs edited/AI-proposed text with explicit Approve/Reject write confirmation
 * - Agent Chat / Explain / Debug / Review backed by configured LLM + tracked in TaskOrchestrator
 * - Tool execution history
 * - Safe terminal command preview/copy (never executes destructive commands automatically)
 * - Real public GitHub repository inspection via HTTPS API
 */
class DeveloperWorkspaceActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
    private lateinit var settings: Settings
    private lateinit var codeInput: EditText
    private lateinit var chatPromptInput: EditText
    private lateinit var repoInput: EditText
    private lateinit var fileListContainer: LinearLayout
    private lateinit var outputView: TextView
    private lateinit var toolHistoryView: TextView
    private lateinit var fileHeaderLabel: TextView

    private var activeFileUri: Uri? = null
    private var activeFileName: String = ""
    private var originalContent: String = ""
    private val toolHistory = ArrayDeque<String>()

    private val pickCodeFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        loadDocument(uri)
    }

    private val pickProjectTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri == null) return@registerForActivityResult
        runCatching {
            contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        listProjectFiles(treeUri)
    }

    private val voiceTypingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = VoiceTypingHelper.extractBestText(res.resultCode, res.data) ?: return@registerForActivityResult
        VoiceTypingHelper.insertDictation(chatPromptInput, spoken)
    }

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
            setPadding(dp(20), dp(18), dp(20), dp(36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Coding Workspace"
            typeface = display
            textSize = 23f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn("Runtime") {
            startActivity(Intent(this, RuntimeManagerActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(-2, dp(48)).apply { marginEnd = dp(6) } })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        val runtime = LocalAgentServer.get(this)
        root.addView(TextView(this).apply {
            text = "OpenCode Runtime: ${if (runtime.isRunning) "localhost:${runtime.port}" else "Stopped (tap Runtime)"}"
            typeface = mono
            textSize = 11f
            setTextColor(color(if (runtime.isRunning) R.color.ok else R.color.accent_silver))
            setPadding(dp(2), dp(4), dp(2), dp(6))
        })

        // Project Explorer (SAF)
        val projCard = sectionCard(root, "Project Explorer (SAF)")
        val pRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pRow.addView(tonalBtn("Open Project Folder") { pickProjectTree.launch(null) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.2f).apply { marginEnd = dp(6) }
        })
        pRow.addView(outlinedBtn("Open File") { pickCodeFile.launch(arrayOf("*/*")) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f)
        })
        projCard.addView(pRow)
        fileListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        projCard.addView(fileListContainer)

        // Code Editor & Diff Approval
        val codeCard = sectionCard(root, "Code Editor & Diff Approval")
        fileHeaderLabel = TextView(this).apply {
            text = "No file opened (paste code or open a file above)."
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
            setPadding(0, 0, 0, dp(4))
        }
        codeCard.addView(fileHeaderLabel)
        codeInput = EditText(this).apply {
            hint = "Code editor buffer…"
            typeface = mono
            textSize = 12f
            minLines = 6
            maxLines = 12
            gravity = Gravity.TOP or Gravity.START
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_command)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        codeCard.addView(codeInput)

        val diffRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        diffRow.addView(tonalBtn("Preview Diff") { showDiffDialog() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        })
        diffRow.addView(primaryBtn("Approve & Save") { confirmSaveChanges() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        })
        diffRow.addView(outlinedBtn("Reject") { revertChanges() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.7f)
        })
        codeCard.addView(diffRow)

        // Agent Chat & Actions
        val agentCard = sectionCard(root, "AI Coding Assistant")
        chatPromptInput = EditText(this).apply {
            hint = "Ask agent to explain, refactor, write tests, or fix bugs…"
            textSize = 13f
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            minimumHeight = dp(48)
        }
        agentCard.addView(VoiceTypingHelper.wrapWithMic(this, chatPromptInput) {
            VoiceTypingHelper.launch(this, voiceTypingLauncher, "Ask coding assistant in Hindi or English…")
        })
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        actions.addView(primaryBtn("Send") {
            val prompt = chatPromptInput.text.toString().trim().ifEmpty { "Review this code and suggest concrete improvements." }
            askDevAi(prompt)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) } })
        actions.addView(tonalBtn("Explain") { askDevAi("Explain this code or error step by step.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        actions.addView(tonalBtn("Debug") { askDevAi("Identify bugs/root causes and provide the minimal fix.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        agentCard.addView(actions)

        // Output
        val outCard = sectionCard(root, "Agent Output & Analysis")
        outputView = TextView(this).apply {
            text = "Agent replies, diff previews, and GitHub lookups appear here."
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setTextIsSelectable(true)
        }
        outCard.addView(outputView)

        // GitHub Repo Inspector
        val gitCard = sectionCard(root, "Git / GitHub Repository Inspector")
        repoInput = EditText(this).apply {
            hint = "owner/repo (e.g. anomalyco/opencode)"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            minimumHeight = dp(48)
        }
        gitCard.addView(repoInput)
        gitCard.addView(tonalBtn("Fetch Repo Info") { fetchGitHubRepo() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        })

        // Safe Terminal Command Templates
        val cmdCard = sectionCard(root, "Safe Terminal Preview (Copy Only)")
        listOf(
            "Git Status" to "git status -sb",
            "Git Diff Stat" to "git diff --stat",
            "Recent Commits" to "git log -n 10 --oneline",
            "Build Debug APK" to "./gradlew :app:assembleDebug",
            "Run Unit Tests" to "./gradlew :app:testDebugUnitTest",
        ).forEach { (title, command) ->
            cmdCard.addView(outlinedBtn("$title  →  $command") { previewCommand(title, command) }.apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(4) }
                textSize = 11f
            })
        }

        // Tool Execution History
        val histCard = sectionCard(root, "Tool Execution History")
        toolHistoryView = TextView(this).apply {
            text = "No workspace actions executed yet."
            typeface = mono
            textSize = 10.5f
            setTextColor(color(R.color.text_dim))
        }
        histCard.addView(toolHistoryView)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun logTool(msg: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        toolHistory.addFirst("[$stamp] $msg")
        while (toolHistory.size > 15) toolHistory.removeLast()
        runOnUiThread { toolHistoryView.text = toolHistory.joinToString("\n") }
    }

    private fun listProjectFiles(treeUri: Uri) {
        fileListContainer.removeAllViews()
        io.execute {
            val files = mutableListOf<Pair<String, Uri>>()
            runCatching {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                contentResolver.query(
                    childrenUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
                    null, null, null,
                )?.use { c ->
                    while (c.moveToNext() && files.size < 30) {
                        val id = c.getString(0)
                        val name = c.getString(1) ?: id
                        val mime = c.getString(2).orEmpty()
                        if (mime != DocumentsContract.Document.MIME_TYPE_DIR) {
                            files += name to DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                        }
                    }
                }
            }
            logTool("Listed ${files.size} file(s) from project folder")
            runOnUiThread {
                if (files.isEmpty()) {
                    fileListContainer.addView(TextView(this).apply {
                        text = "No top-level files found in folder."
                        textSize = 12f
                        setTextColor(color(R.color.text_dim))
                    })
                } else {
                    files.forEach { (name, uri) ->
                        fileListContainer.addView(outlinedBtn(name) { loadDocument(uri) }.apply {
                            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(4) }
                        })
                    }
                }
            }
        }
    }

    private fun loadDocument(uri: Uri) {
        io.execute {
            runCatching { FileIntelligence.readUri(this, uri) }.onSuccess { file ->
                val summary = FileIntelligence.analyzeCode(file.text)
                activeFileUri = uri
                activeFileName = file.displayName
                originalContent = file.text.take(24_000)
                logTool("Loaded ${file.displayName} (${summary.lines} lines)")
                runOnUiThread {
                    fileHeaderLabel.text = "Editing: ${file.displayName} (${summary.lines} lines)"
                    codeInput.setText(originalContent)
                    outputView.text = "Loaded ${file.displayName}\nLines: ${summary.lines} (${summary.nonEmptyLines} non-empty) · TODOs: ${summary.todoCount}\nSymbols: ${summary.declarations.joinToString(", ")}"
                }
            }.onFailure { err ->
                logTool("Read failed: ${err.message}")
                runOnUiThread { outputView.text = "Could not read file: ${err.message}" }
            }
        }
    }

    private fun showDiffDialog() {
        val diff = computeUnifiedDiff(originalContent, codeInput.text.toString())
        AlertDialog.Builder(this)
            .setTitle("Diff Preview${if (activeFileName.isNotBlank()) " — $activeFileName" else ""}")
            .setMessage(if (diff.isBlank()) "No changes detected." else diff.take(4000))
            .setPositiveButton("Close", null)
            .show()
    }

    private fun confirmSaveChanges() {
        val uri = activeFileUri ?: run {
            Toast.makeText(this, "Open a file first to save changes back.", Toast.LENGTH_SHORT).show()
            return
        }
        val edited = codeInput.text.toString()
        val diff = computeUnifiedDiff(originalContent, edited)
        if (diff.isBlank()) {
            Toast.makeText(this, "No changes to save.", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Approve & Write $activeFileName?")
            .setMessage(diff.take(1500))
            .setPositiveButton("Approve & Save") { _, _ ->
                io.execute {
                    runCatching {
                        contentResolver.openOutputStream(uri, "wt")?.use { out ->
                            out.write(edited.toByteArray(Charsets.UTF_8))
                        } ?: error("Provider denied write access")
                    }.onSuccess {
                        originalContent = edited
                        logTool("Saved approved edits to $activeFileName")
                        runOnUiThread { Toast.makeText(this, "Saved $activeFileName", Toast.LENGTH_SHORT).show() }
                    }.onFailure { err ->
                        logTool("Save failed: ${err.message}")
                        runOnUiThread { Toast.makeText(this, "Save failed: ${err.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun revertChanges() {
        if (originalContent.isNotEmpty()) {
            codeInput.setText(originalContent)
            logTool("Reverted unsaved changes in $activeFileName")
            Toast.makeText(this, "Changes rejected & reverted", Toast.LENGTH_SHORT).show()
        } else {
            codeInput.setText("")
        }
    }

    private fun fetchGitHubRepo() {
        val raw = repoInput.text.toString().trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
        if (!Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$").matches(raw)) {
            outputView.text = "Enter a valid repository slug like owner/repo."
            return
        }
        outputView.text = "Fetching https://api.github.com/repos/$raw …"
        logTool("GitHub API lookup: $raw")
        io.execute {
            runCatching {
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$raw")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "AnamolJarvisAI/0.6.0")
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) error("GitHub returned HTTP ${res.code}")
                    JSONObject(res.body?.string().orEmpty())
                }
            }.onSuccess { o ->
                val text = buildString {
                    append("Repository: ${o.optString("full_name")}\n")
                    append("Description: ${o.optString("description", "—")}\n")
                    append("Language: ${o.optString("language", "—")} · Branch: ${o.optString("default_branch", "main")}\n")
                    append("Stars: ${o.optInt("stargazers_count")} · Forks: ${o.optInt("forks_count")} · Open issues: ${o.optInt("open_issues_count")}\n")
                    append("Updated: ${o.optString("updated_at")}")
                }
                runOnUiThread { outputView.text = text }
            }.onFailure { err ->
                runOnUiThread { outputView.text = "GitHub lookup failed: ${err.message}" }
            }
        }
    }

    private fun askDevAi(instruction: String) {
        val text = codeInput.text.toString().trim()
        val profile = settings.primary() ?: run {
            outputView.text = "No AI model configured yet. Add one on the Models tab."
            return
        }
        outputView.text = "Thinking with ${profile.name}…"
        logTool("Coding agent task via ${profile.name}")
        TaskOrchestrator.submit(
            instruction = instruction,
            executionPath = RoutingPath.CLOUD_AI,
            assignedAgent = "Coding",
            requiresUiLock = false,
        ) {
            val session = Llm.newSession(profile.toConfig(), "You are a senior Android/software engineer. Be exact and concise.", emptyList())
            val reply = session.send(if (text.isEmpty()) instruction else "$instruction\n\n$text", emptyList()).text
            runOnUiThread { outputView.text = reply }
            reply.take(180)
        }
    }

    private fun previewCommand(title: String, command: String) {
        AlertDialog.Builder(this)
            .setTitle("Command Preview — $title")
            .setMessage("$command\n\nFor safety, Jarvis never executes shell commands automatically. Copy this command to run in Termux or your terminal.")
            .setPositiveButton("Copy Command") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(title, command))
                logTool("Copied command template: $command")
                Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun sectionCard(parent: LinearLayout, title: String): LinearLayout {
        parent.addView(TextView(this).apply {
            text = title.uppercase(Locale.US)
            typeface = ResourcesCompat.getFont(this@DeveloperWorkspaceActivity, R.font.space_grotesk)
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(2), dp(14), dp(2), dp(6))
        })
        val c = card()
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        c.addView(b)
        parent.addView(c)
        return b
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
    }

    private fun primaryBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.accent))
        setTextColor(color(R.color.on_accent))
        cornerRadius = dp(12)
        textSize = 12f
        setOnClickListener { onClick() }
    }

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        cornerRadius = dp(12)
        textSize = 12f
        setOnClickListener { onClick() }
    }

    private fun outlinedBtn(label: String, onClick: () -> Unit) = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
    ).apply {
        text = label
        minimumHeight = dp(48)
        setTextColor(color(R.color.text))
        strokeColor = ColorStateList.valueOf(color(R.color.stroke))
        cornerRadius = dp(12)
        textSize = 12f
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)

    companion object {
        /** Computes a clean unified-style line diff comparing [before] and [after]. */
        fun computeUnifiedDiff(before: String, after: String): String {
            if (before == after) return ""
            val oldLines = before.lines()
            val newLines = after.lines()
            val max = maxOf(oldLines.size, newLines.size)
            val sb = StringBuilder()
            for (i in 0 until max) {
                val o = oldLines.getOrNull(i)
                val n = newLines.getOrNull(i)
                when {
                    o == n -> continue
                    o != null && n == null -> sb.append("- L${i + 1}: $o\n")
                    o == null && n != null -> sb.append("+ L${i + 1}: $n\n")
                    else -> {
                        sb.append("- L${i + 1}: $o\n")
                        sb.append("+ L${i + 1}: $n\n")
                    }
                }
            }
            return sb.toString().trimEnd()
        }
    }
}
