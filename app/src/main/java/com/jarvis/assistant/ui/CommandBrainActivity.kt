package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.brain.CommandBrain
import com.jarvis.assistant.brain.CommandPackManager
import com.jarvis.assistant.perf.ExecutionMode
import com.jarvis.assistant.perf.PerformanceEngine
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Local Command Brain Manager (v0.5.0):
 * Shows learned frequent commands, RAM preload stats, 3-path hybrid execution mode selector,
 * and SHA-256-verified Offline Command Pack management (install/update/rollback/delete).
 */
class CommandBrainActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var brain: CommandBrain
    private lateinit var packManager: CommandPackManager
    private lateinit var statsText: TextView
    private lateinit var packText: TextView
    private lateinit var learnedContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        brain = CommandBrain.get(this)
        packManager = CommandPackManager(this)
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
            text = getString(R.string.cmd_brain_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Preload & Brain Status Card
        val statCard = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) } }
        val statBody = body(statCard)
        statsText = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        statBody.addView(statsText)
        val statBtns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        statBtns.addView(tonalBtn("Preload Top Commands") {
            val n = brain.preloadFrequentCommands(40)
            Toast.makeText(this, "Preloaded $n frequent command(s) into RAM cache", Toast.LENGTH_SHORT).show()
            refresh()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        statBtns.addView(outlinedBtn("Command History") {
            startActivity(Intent(this, CommandHistoryActivity::class.java))
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        statBody.addView(statBtns)
        root.addView(statCard)

        // Execution Mode
        root.addView(sectionHeader("Execution Routing Mode"))
        val modeCard = card()
        val modeBody = body(modeCard)
        val modeChips = ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        val curMode = PerformanceEngine.getExecutionMode(this)
        ExecutionMode.entries.forEach { m ->
            modeChips.addView(Chip(this).apply {
                text = m.label
                isCheckable = true
                isChecked = curMode == m
                setOnClickListener {
                    PerformanceEngine.setExecutionMode(this@CommandBrainActivity, m)
                    refresh()
                }
            })
        }
        modeBody.addView(modeChips)
        root.addView(modeCard)

        // Offline Command Pack Card
        root.addView(sectionHeader("Offline Command Recognition Pack"))
        val packCard = card()
        val packBody = body(packCard)
        packText = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.text))
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        packBody.addView(packText)

        val pRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        pRow1.addView(primaryBtn("Install Core HI/EN Pack") {
            packManager.installBuiltInCorePack()
                .onSuccess { info ->
                    Toast.makeText(this, "Installed v${info.version} (${info.aliasCount} aliases)", Toast.LENGTH_SHORT).show()
                    refresh()
                }
                .onFailure { Toast.makeText(this, "Failed: ${it.message}", Toast.LENGTH_SHORT).show() }
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.3f).apply { marginEnd = dp(6) } })
        pRow1.addView(tonalBtn("Custom URL") { promptPackDownload() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f)
        })
        packBody.addView(pRow1)

        val pRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        pRow2.addView(outlinedBtn("Rollback") {
            packManager.rollback()
                .onSuccess {
                    Toast.makeText(this, "Rolled back to v${it.version}", Toast.LENGTH_SHORT).show()
                    refresh()
                }
                .onFailure { Toast.makeText(this, it.message ?: "No backup pack", Toast.LENGTH_SHORT).show() }
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
        pRow2.addView(outlinedBtn("Delete Pack") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Delete Offline Command Pack?")
                .setMessage("Removes cached alias pack files from device storage.")
                .setPositiveButton(R.string.delete) { _, _ ->
                    packManager.deletePack()
                    refresh()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f) })
        packBody.addView(pRow2)
        root.addView(packCard)

        // Learned Commands List
        root.addView(sectionHeader("Learned Frequent Commands"))
        learnedContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(learnedContainer)

        root.addView(outlinedBtn("Clear All Learned Commands") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Clear Command Brain Data?")
                .setMessage("Deletes all learned command statistics and command history from SQLite.")
                .setPositiveButton(R.string.delete) { _, _ ->
                    brain.clearAll()
                    refresh()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) } })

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

    private fun promptPackDownload() {
        val urlInput = EditText(this).apply { hint = "https://example.com/command-pack.json" }
        val shaInput = EditText(this).apply { hint = "Optional SHA-256 checksum" }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(urlInput)
            addView(shaInput)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Download Verified Command Pack")
            .setView(wrap)
            .setPositiveButton("Download") { _, _ ->
                val url = urlInput.text.toString().trim()
                val sha = shaInput.text.toString().trim().ifEmpty { null }
                packText.text = "Downloading command pack…"
                io.execute {
                    val res = packManager.downloadAndInstall(url, sha)
                    runOnUiThread {
                        res.onSuccess {
                            Toast.makeText(this, "Installed v${it.version}", Toast.LENGTH_SHORT).show()
                        }.onFailure {
                            Toast.makeText(this, "Error: ${it.message}", Toast.LENGTH_LONG).show()
                        }
                        refresh()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun refresh() {
        val learned = brain.queryTopLearned(50)
        val execMode = PerformanceEngine.getExecutionMode(this)
        statsText.text = buildString {
            append("Execution Mode: ${execMode.label}\n")
            append("Learned Entries: ${learned.size}\n")
            append("Preloaded Cache: ${brain.preloadCount} hot command(s)\n")
            append("Pack Aliases:    ${brain.activeAliasCount()} active")
        }

        val info = packManager.activeInfo()
        val kb = packManager.storageBytes() / 1024.0
        packText.text = if (info == null) {
            "No offline command pack installed.\nStorage used: 0.0 KB\nTap 'Install Core HI/EN Pack' to enable instant Hinglish/Hindi alias resolution offline."
        } else {
            buildString {
                append("Pack: ${info.id} · v${info.version}\n")
                append("Aliases: ${info.aliasCount} · Storage: ${String.format(Locale.US, "%.1f KB", kb)}\n")
                append("SHA-256: ${info.sha256.take(18)}…\n")
                append("Rollback Available: ${if (packManager.canRollback()) "Yes (v${packManager.previousVersion})" else "No"}")
            }
        }

        learnedContainer.removeAllViews()
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        if (learned.isEmpty()) {
            val emptyCard = card()
            body(emptyCard).addView(TextView(this).apply {
                text = "No commands learned yet. Run voice or typed commands to build your offline command frequency profile."
                textSize = 12.5f
                setTextColor(color(R.color.text_dim))
            })
            learnedContainer.addView(emptyCard)
            return
        }
        learned.forEach { item ->
            val c = card().apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) } }
            val b = body(c)
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(this).apply {
                text = item.normalizedCommand
                textSize = 14f
                setTextColor(color(R.color.text))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            top.addView(outlinedBtn("Forget") {
                brain.deleteLearned(item.normalizedCommand)
                refresh()
            })
            b.addView(top)
            b.addView(TextView(this).apply {
                text = String.format(
                    Locale.US,
                    "%dx · %d%% ok · avg %.0f ms · %s · %s",
                    item.executionCount, item.successRatePct, item.avgExecutionMs, item.userLanguage.uppercase(Locale.US), item.executionMethod,
                )
                typeface = mono
                textSize = 10.5f
                setTextColor(color(R.color.accent_silver))
                setPadding(0, dp(4), 0, 0)
            })
            learnedContainer.addView(c)
        }
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@CommandBrainActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(2), dp(16), dp(2), dp(6))
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
    }

    private fun body(c: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        c.addView(this)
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
}
