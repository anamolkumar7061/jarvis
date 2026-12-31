package com.jarvis.assistant.memory

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ui.addChoice
import com.jarvis.assistant.ui.padForSystemBars
import com.jarvis.assistant.ui.select
import com.jarvis.assistant.ui.selectedTag
import com.jarvis.assistant.voice.VoiceTypingHelper
import java.util.concurrent.Executors

/**
 * Upgraded local Memory Manager with live search, category filtering,
 * add/edit preferences and notes, teach custom commands, and privacy disclosure.
 * Also supports EXTRA_HISTORY mode for legacy callers.
 */
class MemoryActivity : AppCompatActivity() {
    private val historyOnly by lazy { intent.getBooleanExtra(EXTRA_HISTORY, false) }
    private lateinit var store: MemoryStore
    private lateinit var settings: Settings
    private lateinit var listContainer: LinearLayout
    private lateinit var empty: TextView
    private var query = ""
    private var category = "All"
    private var voiceTarget: EditText? = null
    private val voiceTypingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = VoiceTypingHelper.extractBestText(res.resultCode, res.data) ?: return@registerForActivityResult
        voiceTarget?.let { VoiceTypingHelper.insertDictation(it, text) }
    }
    private val io = Executors.newSingleThreadExecutor()

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        io.execute {
            val result = runCatching {
                val json = store.exportJson()
                contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(
                    this,
                    if (result.isSuccess) "Memories exported safely." else "Export failed.",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        io.execute {
            val result = runCatching {
                val text = contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }.orEmpty()
                store.importJson(text)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { count ->
                    Toast.makeText(this, "Imported $count memories.", Toast.LENGTH_SHORT).show()
                    refresh()
                }.onFailure {
                    Toast.makeText(this, "Import failed: invalid JSON file.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = MemoryStore.get(this)
        settings = Settings(this)

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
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
            text = getString(if (historyOnly) R.string.task_history else R.string.memories)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        if (!historyOnly) {
            topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_add)
                iconTint = ColorStateList.valueOf(color(R.color.accent))
                contentDescription = getString(R.string.add_memory)
                setOnClickListener { showAddDialog() }
            })
        }
        root.addView(topBar)

        val sharingState = if (settings.shareMemoryWithCloud) "ON" else "OFF"
        root.addView(TextView(this).apply {
            text = if (historyOnly) getString(R.string.history_intro)
            else getString(R.string.memory_privacy_note, sharingState) + "\n" + getString(R.string.temp_context_badge)
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
            setPadding(dp(4), dp(8), dp(4), dp(10))
        })

        if (!historyOnly) {
            val transferRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(10))
            }
            transferRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = getString(R.string.export_memory)
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }
                setOnClickListener { exportLauncher.launch("anamol-jarvis-memories.json") }
            })
            transferRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = getString(R.string.import_memory)
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) }
                setOnClickListener { importLauncher.launch(arrayOf("application/json", "text/*")) }
            })
            root.addView(transferRow)
        }

        if (!historyOnly) {
            val search = EditText(this).apply {
                hint = getString(R.string.search_memories_hint)
                setSingleLine()
                setBackgroundResource(R.drawable.bg_command)
                setTextColor(color(R.color.text))
                setHintTextColor(color(R.color.text_dim))
                textSize = 14f
                setPadding(dp(16), dp(12), dp(16), dp(12))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: Editable?) {
                        query = s?.toString().orEmpty()
                        refresh()
                    }
                })
            }
            root.addView(
                VoiceTypingHelper.wrapWithMic(this, search) {
                    voiceTarget = search
                    VoiceTypingHelper.launch(this, voiceTypingLauncher, "Speak to search memories…")
                },
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) },
            )

            val chips = ChipGroup(this).apply {
                isSingleSelection = true
                isSelectionRequired = true
                addChoice(getString(R.string.filter_all), "All")
                addChoice(getString(R.string.filter_preferences), "Preferences")
                addChoice(getString(R.string.filter_notes), "Notes")
                addChoice(getString(R.string.filter_apps), "Apps & Commands")
                select("All")
                setOnCheckedStateChangeListener { _, _ ->
                    category = selectedTag ?: "All"
                    refresh()
                }
            }
            root.addView(chips)
        }

        empty = TextView(this).apply {
            text = getString(if (historyOnly) R.string.history_empty else R.string.memories_empty)
            setTextColor(color(R.color.text_dim))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(32), dp(16), dp(24))
            visibility = View.GONE
        }
        root.addView(empty)

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        root.addView(listContainer)

        root.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(if (historyOnly) R.string.clear_history else R.string.delete_everything)
            setTextColor(color(R.color.danger))
            setOnClickListener { confirmClear() }
        })

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun refresh() {
        if (isFinishing || isDestroyed) return
        val q = query
        val cat = category
        io.execute {
            val result = runCatching { if (historyOnly) store.history() else store.memories(q, cat) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val loaded = result.getOrElse {
                    Toast.makeText(this, R.string.load_failed, Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                render(loaded)
            }
        }
    }

    private fun render(items: List<MemoryStore.Item>) {
        listContainer.removeAllViews()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        items.forEach { item ->
            val card = MaterialCardView(this).apply {
                setCardBackgroundColor(color(R.color.surface))
                strokeColor = color(R.color.stroke)
                strokeWidth = dp(1)
                radius = dp(14).toFloat()
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, -2).apply {
                    bottomMargin = dp(8)
                }
                setOnClickListener { edit(item) }
                setOnLongClickListener { confirmDelete(item); true }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(8), dp(12))
            }
            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = MemoryLabels.title(this@MemoryActivity, item)
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            textCol.addView(TextView(this).apply {
                text = MemoryLabels.detail(this@MemoryActivity, item)
                typeface = mono
                textSize = 11f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(3), 0, 0)
            })
            row.addView(textCol)
            row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                setIconResource(R.drawable.ic_delete)
                iconTint = ColorStateList.valueOf(color(R.color.text_dim))
                contentDescription = getString(R.string.delete)
                setOnClickListener { confirmDelete(item) }
            })
            card.addView(row)
            listContainer.addView(card)
        }
    }

    private fun showAddDialog() {
        val options = arrayOf("Add preference or note", "Teach custom command or correction")
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.add_memory)
            .setItems(options) { _, which ->
                if (which == 0) showAddNoteDialog() else showTeachCommandDialog()
            }
            .show()
    }

    private fun showAddNoteDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val input = EditText(this).apply { hint = getString(R.string.add_note_hint) }
        val isPref = MaterialCheckBox(this).apply { text = getString(R.string.save_as_preference) }
        container.addView(input)
        container.addView(isPref)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.add_memory)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val text = input.text.toString().trim()
                if (text.length >= 3) {
                    updateStore { store.addFact(text, isPref.isChecked) }
                    Toast.makeText(this, R.string.memory_saved, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showTeachCommandDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        val heard = EditText(this).apply { hint = getString(R.string.teach_heard_hint) }
        val means = EditText(this).apply { hint = getString(R.string.teach_means_hint) }
        container.addView(heard)
        container.addView(means)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.teach_phrase_label)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val h = heard.text.toString().trim()
                val m = means.text.toString().trim()
                if (h.isNotEmpty() && m.isNotEmpty()) {
                    updateStore { store.addPhraseCorrection(h, m) }
                    Toast.makeText(this, R.string.memory_saved, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun edit(item: MemoryStore.Item) {
        if (item.kind == MemoryStore.Kind.TASK) {
            TaskReplayDialog.forTask(item).show(supportFragmentManager, "task-replay")
            return
        }
        if (item.kind != MemoryStore.Kind.FACT) {
            confirmDelete(item)
            return
        }
        val input = EditText(this).apply { setText(item.title); setSelection(text.length) }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.edit_note)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                updateStore { store.updateFact(item.id, input.text.toString()) }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDelete(item: MemoryStore.Item) {
        MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.delete_memory, MemoryLabels.title(this, item)))
            .setPositiveButton(R.string.delete) { _, _ -> updateStore { store.delete(item.kind, item.id) } }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setMessage(if (historyOnly) R.string.confirm_clear_history else R.string.confirm_clear_all)
            .setPositiveButton(R.string.delete) { _, _ ->
                updateStore { if (historyOnly) store.clearHistory() else store.clearAll() }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun updateStore(change: () -> Unit) {
        io.execute {
            val result = runCatching(change)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (result.isSuccess) refresh()
                else Toast.makeText(this, R.string.update_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object { const val EXTRA_HISTORY = "task_history" }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
