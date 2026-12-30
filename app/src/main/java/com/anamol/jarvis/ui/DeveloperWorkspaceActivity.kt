package com.anamol.jarvis.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.anamol.jarvis.R
import com.anamol.jarvis.Settings
import com.anamol.jarvis.agent.Llm
import com.anamol.jarvis.files.FileIntelligence
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Dedicated Developer Mode workspace:
 * - SAF project file inspection & code symbol analysis
 * - AI code explanation, review, error debugging, and generation
 * - Real public GitHub repository lookup via HTTPS API
 * - Safe terminal command suggestions with preview & copy confirmation (never executes destructive commands)
 */
class DeveloperWorkspaceActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
    private lateinit var settings: Settings
    private lateinit var codeInput: EditText
    private lateinit var repoInput: EditText
    private lateinit var outputView: TextView

    private val pickCodeFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        io.execute {
            runCatching { FileIntelligence.readUri(this, uri) }.onSuccess { file ->
                val summary = FileIntelligence.analyzeCode(file.text)
                runOnUiThread {
                    codeInput.setText(file.text.take(6000))
                    outputView.text = "Loaded ${file.displayName}\nLines: ${summary.lines} (${summary.nonEmptyLines} non-empty) · TODOs: ${summary.todoCount}\nSymbols: ${summary.declarations.joinToString(", ")}"
                }
            }.onFailure { err ->
                runOnUiThread { outputView.text = "Could not read file: ${err.message}" }
            }
        }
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
            text = "Developer Mode"
            typeface = display
            textSize = 24f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // GitHub Repo Inspector
        val gitCard = sectionCard(root, "GitHub Repository Inspector")
        repoInput = EditText(this).apply {
            hint = "owner/repo (e.g. anamolkumar7061/jarvis)"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            minimumHeight = dp(48)
        }
        gitCard.addView(repoInput)
        gitCard.addView(tonalBtn("Fetch Repo Info") { fetchGitHubRepo() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        })

        // Code / Error Workspace
        val codeCard = sectionCard(root, "Code & Error Workspace")
        codeCard.addView(outlinedBtn("Load Project File (SAF)") {
            pickCodeFile.launch(arrayOf("*/*"))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) }
        })
        codeInput = EditText(this).apply {
            hint = "Paste code, stacktrace, or coding prompt…"
            typeface = mono
            textSize = 12f
            minLines = 4
            maxLines = 8
            gravity = Gravity.TOP or Gravity.START
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
        }
        codeCard.addView(codeInput)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        actions.addView(primaryBtn("Explain") { askDevAi("Explain this code or error step by step.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        actions.addView(tonalBtn("Debug") { askDevAi("Identify bugs/root causes and give the minimal fix.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        actions.addView(tonalBtn("Review") { askDevAi("Analyze code quality, security, and performance.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        codeCard.addView(actions)

        // Safe Terminal Command Suggestions
        val cmdCard = sectionCard(root, "Safe Command Templates (Preview Only)")
        val cmds = listOf(
            "Check Git Status" to "git status -sb",
            "Recent Commits" to "git log -n 10 --oneline",
            "Build Debug APK" to "./gradlew :app:assembleDebug",
            "Run Unit Tests" to "./gradlew :app:testDebugUnitTest",
        )
        cmds.forEach { (title, command) ->
            cmdCard.addView(outlinedBtn("$title  →  $command") { previewCommand(title, command) }.apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(4) }
                textSize = 11f
            })
        }

        // Output
        val outCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        outputView = TextView(this).apply {
            text = "Developer analysis and GitHub repo details will appear here."
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setTextIsSelectable(true)
        }
        outCard.addView(outputView)
        root.addView(outCard)

        setContentView(scroll)
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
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
        io.execute {
            runCatching {
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$raw")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Anamol-Jarvis-AI")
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
        if (text.isEmpty()) {
            Toast.makeText(this, "Paste code or load a file first", Toast.LENGTH_SHORT).show()
            return
        }
        val profile = settings.primary() ?: run {
            outputView.text = "No AI model configured yet. Add one on the Models tab."
            return
        }
        outputView.text = "Thinking with ${profile.name}…"
        io.execute {
            runCatching {
                val session = Llm.newSession(profile.toConfig(), "You are a senior Android/software engineer. Be exact and concise.", emptyList())
                session.send("$instruction\n\n$text", emptyList()).text
            }.onSuccess { reply ->
                runOnUiThread { outputView.text = reply }
            }.onFailure { err ->
                runOnUiThread { outputView.text = "Error: ${err.message}" }
            }
        }
    }

    private fun previewCommand(title: String, command: String) {
        AlertDialog.Builder(this)
            .setTitle("Command Preview — $title")
            .setMessage("$command\n\nFor safety, Jarvis never runs shell commands automatically. Copy this command to run in Termux or your terminal.")
            .setPositiveButton("Copy Command") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(title, command))
                Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun sectionCard(parent: LinearLayout, title: String): LinearLayout {
        parent.addView(TextView(this).apply {
            text = title.uppercase()
            typeface = ResourcesCompat.getFont(this@DeveloperWorkspaceActivity, R.font.space_grotesk)
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(2), dp(16), dp(2), dp(6))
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
}
