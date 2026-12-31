package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.agent.Llm
import com.jarvis.assistant.files.FileIntelligence
import com.jarvis.assistant.files.ParsedFile
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

/**
 * Zero-permission File Intelligence assistant using Android SAF (`OpenDocument` / `CreateDocument`).
 * Supports TXT, MD, DOCX, PDF (heuristic text extraction), Images (metadata), and Code files.
 */
class FileIntelligenceActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var settings: Settings
    private lateinit var statusView: TextView
    private lateinit var outputView: TextView
    private lateinit var searchInput: EditText
    private var currentFile: ParsedFile? = null
    private var lastReport = ""

    private val openDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        statusView.text = "Reading file…"
        io.execute {
            runCatching { FileIntelligence.readUri(this, uri) }
                .onSuccess { parsed ->
                    currentFile = parsed
                    lastReport = FileIntelligence.buildLocalReport(parsed)
                    runOnUiThread {
                        statusView.text = "${parsed.displayName} (${parsed.sizeBytes} bytes)" +
                            if (parsed.note.isNotBlank()) "\n${parsed.note}" else ""
                        outputView.text = lastReport
                    }
                }
                .onFailure { err ->
                    runOnUiThread { statusView.text = "Failed: ${err.message}" }
                }
        }
    }

    private val saveReport = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null || lastReport.isBlank()) return@registerForActivityResult
        runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(lastReport.toByteArray(StandardCharsets.UTF_8)) }
            Toast.makeText(this, "Report exported", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(this, "Export failed: ${it.message}", Toast.LENGTH_SHORT).show() }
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
            text = "File Intelligence"
            typeface = display
            textSize = 24f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        root.addView(TextView(this).apply {
            text = "Pick PDF, DOCX, TXT, CSV, JSON, Images, or code files using Android's secure file picker (zero broad storage permission)."
            textSize = 12f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(4), 0, dp(12))
        })

        val pickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pickRow.addView(primaryBtn("Pick File") {
            openDoc.launch(arrayOf("*/*"))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.2f).apply { marginEnd = dp(6) } })
        pickRow.addView(outlinedBtn("Export Report") {
            if (lastReport.isBlank()) Toast.makeText(this, "Pick a file first", Toast.LENGTH_SHORT).show()
            else saveReport.launch("jarvis-file-report.txt")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        root.addView(pickRow)

        statusView = TextView(this).apply {
            text = "No file selected."
            textSize = 12f
            setTextColor(color(R.color.accent_silver))
            setPadding(dp(2), dp(10), dp(2), dp(6))
        }
        root.addView(statusView)

        // Search & AI actions card
        val actionCard = card()
        val actionBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        searchInput = EditText(this).apply {
            hint = "Search inside file…"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            minimumHeight = dp(48)
        }
        actionBody.addView(searchInput)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        btnRow.addView(tonalBtn("Search") { runSearch() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        btnRow.addView(tonalBtn("AI Summary") { runAi("Summarize this file clearly with key points.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        btnRow.addView(tonalBtn("Explain Code") { runAi("Explain this code's structure, purpose, and any issues clearly.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        actionBody.addView(btnRow)
        actionCard.addView(actionBody)
        root.addView(actionCard)

        val outCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        outputView = TextView(this).apply {
            text = "Preview & analysis output will appear here."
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

    private fun runSearch() {
        val file = currentFile ?: return
        val q = searchInput.text.toString().trim()
        if (q.isEmpty()) return
        val hits = FileIntelligence.searchLines(file.text, q)
        outputView.text = if (hits.isEmpty()) "No matches for \"$q\" in ${file.displayName}."
        else "Matches for \"$q\" (${hits.size}):\n\n" + hits.joinToString("\n") { (ln, txt) -> "L$ln: $txt" }
    }

    private fun runAi(instruction: String) {
        val file = currentFile ?: run {
            Toast.makeText(this, "Pick a file first", Toast.LENGTH_SHORT).show()
            return
        }
        if (file.text.isBlank()) {
            outputView.text = "No readable text available in ${file.displayName}.\n${file.note}"
            return
        }
        val profile = settings.primary() ?: run {
            outputView.text = "No AI model configured yet. Add one on the Models tab to run AI summaries."
            return
        }
        outputView.text = "Analyzing ${file.displayName} with ${profile.name}…"
        io.execute {
            runCatching {
                val session = Llm.newSession(profile.toConfig(), "You are a concise, accurate document and code analyst.", emptyList())
                val excerpt = file.text.take(8000)
                val turn = session.send("$instruction\n\nFile: ${file.displayName}\n\n$excerpt", emptyList())
                turn.text
            }.onSuccess { reply ->
                lastReport = reply
                runOnUiThread { outputView.text = reply }
            }.onFailure { err ->
                runOnUiThread { outputView.text = "Analysis failed: ${err.message}" }
            }
        }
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
        textSize = 11f
        setPadding(dp(4), 0, dp(4), 0)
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
