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
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.jarvis.assistant.R
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.cursor.intelligence.CursorMemoryEntry
import com.jarvis.assistant.cursor.intelligence.CursorMemoryManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * User-controlled Cursor Memory Manager screen (Part A).
 * Allows viewing, searching, editing, deleting, clearing, disabling, and exporting/importing
 * learned UI layout preferences via Storage Access Framework (SAF) with strict privacy scrubbing.
 */
class CursorMemoryActivity : AppCompatActivity() {

    private lateinit var memoryManager: CursorMemoryManager
    private lateinit var searchInput: EditText
    private lateinit var listContainer: LinearLayout
    private lateinit var statsText: TextView
    private val dateFmt = SimpleDateFormat("MMM dd, HH:mm", Locale.US)

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(memoryManager.exportJson().toByteArray(Charsets.UTF_8))
            }
            true
        }.getOrDefault(false)
        toast(if (ok) "Exported cursor memory JSON" else "Could not export cursor memory")
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val imported = runCatching {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
            memoryManager.importJson(raw, replaceExisting = false)
        }.getOrDefault(0)
        toast(if (imported > 0) "Imported $imported memory entries" else "No valid entries found")
        renderList()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        memoryManager = JarvisAccessibilityService.instance?.cursorIntelligence?.memory
            ?: CursorMemoryManager(this)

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

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Cursor Memory"
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
        })
        titleCol.addView(TextView(this).apply {
            text = "Privacy-filtered UI layout memory (no passwords, OTPs, emails, or typed text)"
            textSize = 11.5f
            setTextColor(color(R.color.text_dim))
        })
        header.addView(titleCol)
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        // Controls card
        val ctrlCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        val ctrlBody = body(ctrlCard)
        ctrlBody.addView(MaterialSwitch(this).apply {
            text = "Enable Cursor Target Memory"
            isChecked = memoryManager.memoryEnabled
            minimumHeight = dp(48)
            setTextColor(color(R.color.text))
            setOnCheckedChangeListener { _, checked ->
                memoryManager.setEnabled(checked)
                renderList()
            }
        })
        statsText = TextView(this).apply {
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            setPadding(0, dp(4), 0, dp(8))
        }
        ctrlBody.addView(statsText)

        searchInput = EditText(this).apply {
            hint = "Search by app package, label, resource ID, or type…"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            minimumHeight = dp(48)
            textSize = 13f
            doAfterTextChanged { renderList() }
        }
        ctrlBody.addView(searchInput)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        actionRow.addView(tonalBtn("Export JSON") {
            exportLauncher.launch("jarvis-cursor-memory.json")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        actionRow.addView(tonalBtn("Import JSON") {
            importLauncher.launch(arrayOf("application/json", "text/plain"))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(4) }
        })
        actionRow.addView(outlinedBtn("Clear All") {
            AlertDialog.Builder(this)
                .setTitle("Clear Cursor Memory?")
                .setMessage("This deletes all learned target layout preferences on this device.")
                .setPositiveButton("Clear") { _, _ ->
                    memoryManager.clearAll()
                    renderList()
                    toast("Cursor memory cleared")
                }
                .setNegativeButton(getString(R.string.cancel), null)
                .show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        ctrlBody.addView(actionRow)
        root.addView(ctrlCard)

        // Memory entries list
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        root.addView(listContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
        renderList()
    }

    private fun renderList() {
        val items = memoryManager.search(searchInput.text?.toString().orEmpty())
        statsText.text = "Status: ${if (memoryManager.memoryEnabled) "ENABLED" else "DISABLED"} · ${memoryManager.count()} stored target(s)"
        listContainer.removeAllViews()

        if (items.isEmpty()) {
            val emptyCard = card()
            body(emptyCard).addView(TextView(this).apply {
                text = "No matching Cursor Memory entries. Jarvis only remembers non-sensitive control layouts (never passwords, OTPs, emails, phone numbers, or message text)."
                textSize = 12f
                setTextColor(color(R.color.text_dim))
            })
            listContainer.addView(emptyCard)
            return
        }

        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        items.forEach { entry ->
            val c = card().apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            }
            val b = body(c)
            b.addView(TextView(this).apply {
                text = "${entry.normalizedLabel.ifBlank { entry.resourceId }} · ${entry.targetType.label}"
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            b.addView(TextView(this).apply {
                typeface = mono
                textSize = 10.5f
                setTextColor(color(R.color.text_dim))
                text = buildString {
                    append("pkg=${entry.packageName}  id=${entry.resourceId.ifBlank { "-" }}\n")
                    append("pos=(${"%.2f".format(entry.preferredRelX)}, ${"%.2f".format(entry.preferredRelY)})  ")
                    append("ok=${entry.successCount} fail=${entry.failureCount}  ")
                    append(dateFmt.format(Date(entry.lastUsedMs)))
                    if (entry.notes.isNotBlank()) append("\nnote=${entry.notes}")
                }
            })

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            }
            row.addView(tonalBtn("Edit") { promptEdit(entry) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
            })
            row.addView(outlinedBtn("Delete") {
                memoryManager.deleteEntry(entry.entryId)
                renderList()
                toast("Deleted entry")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
            })
            b.addView(row)
            listContainer.addView(c)
        }
    }

    private fun promptEdit(entry: CursorMemoryEntry) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(6))
        }
        val labelEt = EditText(this).apply {
            hint = "Display label"
            setText(entry.normalizedLabel)
            minimumHeight = dp(48)
        }
        val notesEt = EditText(this).apply {
            hint = "Optional non-sensitive note"
            setText(entry.notes)
            minimumHeight = dp(48)
        }
        box.addView(labelEt)
        box.addView(notesEt)

        AlertDialog.Builder(this)
            .setTitle("Edit Memory Entry")
            .setView(box)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val ok = memoryManager.updateEntry(
                    entry.entryId,
                    labelEt.text.toString(),
                    notesEt.text.toString(),
                )
                toast(if (ok) "Memory updated" else "Blocked private/sensitive text")
                renderList()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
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

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        cornerRadius = dp(12)
        textSize = 11.5f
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
        textSize = 11.5f
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
