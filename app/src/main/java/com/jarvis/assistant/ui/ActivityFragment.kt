package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import android.widget.EditText
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.jarvis.assistant.R
import com.jarvis.assistant.memory.MemoryLabels
import com.jarvis.assistant.memory.MemoryStore
import com.jarvis.assistant.memory.TaskReplayDialog
import com.jarvis.assistant.service.JarvisService
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

/**
 * Activity dashboard listing every recorded task run with status, timestamp, model used,
 * duration, step count, error details, timeline replay, retry, and individual deletion.
 */
class ActivityFragment : Fragment() {
    private val io = Executors.newSingleThreadExecutor()
    private var listContainer: LinearLayout? = null
    private var emptyView: TextView? = null
    private var currentFilter = "All"
    private var currentQuery = ""
    private var cachedRecords: List<MemoryStore.TaskRecord> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(ctx.color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
        }
        scroll.addView(root)

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(ctx).apply {
            text = getString(R.string.activity_title)
            typeface = ResourcesCompat.getFont(ctx, R.font.space_grotesk)
            textSize = 26f
            setTextColor(ctx.color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.clear_history)
            textSize = 12f
            setTextColor(ctx.color(R.color.danger))
            setOnClickListener { confirmClear() }
        })
        root.addView(header)

        root.addView(TextView(ctx).apply {
            text = getString(R.string.activity_intro)
            textSize = 13f
            setTextColor(ctx.color(R.color.text_dim))
            setPadding(0, dp(4), 0, dp(14))
        })

        val searchBox = EditText(ctx).apply {
            hint = getString(R.string.history_search_hint)
            setSingleLine()
            textSize = 14f
            setTextColor(ctx.color(R.color.text))
            setHintTextColor(ctx.color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_pill)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, -2).apply {
                bottomMargin = dp(10)
            }
            doAfterTextChanged {
                currentQuery = it?.toString().orEmpty()
                render(filteredRecords())
            }
        }
        root.addView(searchBox)

        val filters = ChipGroup(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
            addChoice(getString(R.string.filter_all), "All")
            addChoice(getString(R.string.filter_completed), "Completed")
            addChoice(getString(R.string.filter_failed), "Failed")
            addChoice(getString(R.string.filter_cancelled), "Cancelled")
            select(currentFilter)
            setOnCheckedStateChangeListener { _, _ ->
                currentFilter = selectedTag ?: "All"
                load()
            }
        }
        root.addView(filters)

        emptyView = TextView(ctx).apply {
            text = getString(R.string.history_empty)
            textSize = 14f
            setTextColor(ctx.color(R.color.text_dim))
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(36), dp(16), dp(24))
            visibility = View.GONE
        }
        root.addView(emptyView)

        listContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        root.addView(listContainer)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onDestroyView() {
        listContainer = null
        emptyView = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun load() {
        val ctx = context?.applicationContext ?: return
        val filter = currentFilter
        io.execute {
            val records = runCatching { MemoryStore.get(ctx).historyDetails(limit = 100, stateFilter = filter) }
                .getOrDefault(emptyList())
            val container = listContainer ?: return@execute
            cachedRecords = records
            container.post { render(filteredRecords()) }
        }
    }

    private fun filteredRecords(): List<MemoryStore.TaskRecord> {
        val q = currentQuery.trim().lowercase()
        if (q.isEmpty()) return cachedRecords
        return cachedRecords.filter { rec ->
            rec.title.lowercase().contains(q) ||
                rec.modelName.orEmpty().lowercase().contains(q) ||
                rec.errorText.orEmpty().lowercase().contains(q) ||
                rec.state.lowercase().contains(q)
        }
    }

    private fun render(records: List<MemoryStore.TaskRecord>) {
        val ctx = context ?: return
        val container = listContainer ?: return
        container.removeAllViews()
        emptyView?.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
        val dateFmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        val mono = ResourcesCompat.getFont(ctx, R.font.jetbrains_mono)
        val display = ResourcesCompat.getFont(ctx, R.font.space_grotesk)

        records.forEach { rec ->
            val card = MaterialCardView(ctx).apply {
                setCardBackgroundColor(ctx.color(R.color.surface))
                strokeColor = ctx.color(R.color.stroke)
                strokeWidth = dp(1)
                radius = dp(16).toFloat()
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, -2).apply {
                    bottomMargin = dp(10)
                }
                setOnClickListener {
                    TaskReplayDialog.forTask(rec.toItem(dateFmt.format(Date(rec.timestamp))))
                        .show(parentFragmentManager, "task-replay")
                }
            }
            val body = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(12))
            }
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(TextView(ctx).apply {
                text = rec.title
                typeface = display
                textSize = 15f
                setTextColor(ctx.color(R.color.text))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            val statusColor = when (rec.state) {
                "Completed" -> R.color.ok
                "Failed" -> R.color.danger
                else -> R.color.accent_silver
            }
            top.addView(TextView(ctx).apply {
                text = MemoryLabels.word(ctx, rec.state)
                typeface = mono
                textSize = 10f
                setTextColor(ctx.color(statusColor))
                setBackgroundResource(R.drawable.bg_pill)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) }
            })
            body.addView(top)

            val metaParts = buildList {
                add(dateFmt.format(Date(rec.timestamp)))
                rec.durationMs?.let { add(formatDuration(it)) }
                rec.modelName?.takeIf { it.isNotBlank() }?.let(::add)
                add("${rec.stepCount} step(s)")
            }
            body.addView(TextView(ctx).apply {
                text = metaParts.joinToString(" · ")
                typeface = mono
                textSize = 11f
                setTextColor(ctx.color(R.color.text_dim))
                setPadding(0, dp(6), 0, 0)
            })

            if (!rec.errorText.isNullOrBlank()) {
                body.addView(TextView(ctx).apply {
                    text = rec.errorText
                    textSize = 12f
                    setTextColor(ctx.color(R.color.danger))
                    setPadding(0, dp(6), 0, 0)
                })
            }

            val actions = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(6), 0, 0)
            }
            actions.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = getString(R.string.retry)
                textSize = 12f
                setIconResource(R.drawable.ic_retry)
                iconTint = ColorStateList.valueOf(ctx.color(R.color.accent_silver))
                setTextColor(ctx.color(R.color.text))
                setOnClickListener {
                    if (JarvisService.start(ctx, JarvisService.ACTION_RUN, rec.title)) {
                        Toast.makeText(ctx, "Retrying: ${rec.title}", Toast.LENGTH_SHORT).show()
                        (activity as? MainActivity)?.goTo(R.id.nav_home)
                    } else {
                        Toast.makeText(ctx, R.string.needs_mic, Toast.LENGTH_SHORT).show()
                    }
                }
            })
            actions.addView(MaterialButton(ctx, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = getString(R.string.delete)
                textSize = 12f
                setTextColor(ctx.color(R.color.danger))
                setOnClickListener {
                    MaterialAlertDialogBuilder(ctx)
                        .setMessage(getString(R.string.delete_memory, rec.title))
                        .setPositiveButton(R.string.delete) { _, _ ->
                            io.execute {
                                runCatching { MemoryStore.get(ctx).delete(MemoryStore.Kind.TASK, rec.id) }
                                container.post { load() }
                            }
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            })
            body.addView(actions)
            card.addView(body)
            container.addView(card)
        }
    }

    private fun confirmClear() {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setMessage(R.string.confirm_clear_history)
            .setPositiveButton(R.string.delete) { _, _ ->
                io.execute {
                    runCatching { MemoryStore.get(ctx).clearHistory() }
                    listContainer?.post { load() }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun formatDuration(ms: Long): String = when {
        ms < 1000L -> "${ms}ms"
        ms < 60_000L -> String.format(java.util.Locale.US, "%.1fs", ms / 1000.0)
        else -> "${ms / 60_000L}m ${(ms % 60_000L) / 1000L}s"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
