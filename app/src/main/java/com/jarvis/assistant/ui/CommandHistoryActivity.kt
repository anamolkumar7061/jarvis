package com.jarvis.assistant.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.doAfterTextChanged
import com.jarvis.assistant.R
import com.jarvis.assistant.brain.CommandBrain
import com.jarvis.assistant.brain.RoutingPath
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Searchable & filterable local command history recorded by [CommandBrain]. */
class CommandHistoryActivity : AppCompatActivity() {

    private lateinit var brain: CommandBrain
    private lateinit var listBox: LinearLayout
    private var query = ""
    private var filterPath: RoutingPath? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        brain = CommandBrain.get(this)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)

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
            text = getString(R.string.cmd_history_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        val search = EditText(this).apply {
            hint = "Search commands or results…"
            setSingleLine()
            textSize = 13f
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_command)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
            doAfterTextChanged {
                query = it?.toString().orEmpty()
                render()
            }
        }
        root.addView(search)

        val chips = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(8) }
        }
        listOf(null to "All Paths", RoutingPath.LOCAL_FAST to "Local Fast", RoutingPath.LOCAL_AI to "Local AI", RoutingPath.CLOUD_AI to "Cloud AI")
            .forEach { (p, label) ->
                chips.addView(Chip(this).apply {
                    text = label
                    isCheckable = true
                    isChecked = filterPath == p
                    setOnClickListener {
                        filterPath = p
                        render()
                    }
                })
            }
        root.addView(chips)

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)

        root.addView(outlinedBtn("Clear History") {
            brain.clearHistory()
            render()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) } })

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        listBox.removeAllViews()
        val entries = brain.queryHistory(query, filterPath, 150)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        val fmt = SimpleDateFormat("MMM d, HH:mm:ss", Locale.US)

        if (entries.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "No matching command history."
                textSize = 13f
                setTextColor(color(R.color.text_dim))
                setPadding(dp(8), dp(24), dp(8), dp(24))
            })
            return
        }

        entries.forEach { entry ->
            val card = MaterialCardView(this).apply {
                setCardBackgroundColor(color(R.color.surface))
                strokeColor = color(R.color.stroke)
                strokeWidth = dp(1)
                radius = dp(14).toFloat()
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            }
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            body.addView(TextView(this).apply {
                text = entry.rawCommand
                textSize = 14f
                setTextColor(color(R.color.text))
            })
            if (entry.resultSummary.isNotBlank()) {
                body.addView(TextView(this).apply {
                    text = entry.resultSummary
                    textSize = 12f
                    setTextColor(color(R.color.text_dim))
                    setPadding(0, dp(2), 0, 0)
                })
            }
            body.addView(TextView(this).apply {
                val status = if (entry.success) "OK" else "FAIL"
                text = "${entry.executionPath.label} · ${entry.durationMs} ms · $status · ${fmt.format(Date(entry.timestampMs))}"
                typeface = mono
                textSize = 10.5f
                setTextColor(color(if (entry.success) R.color.ok else R.color.danger))
                setPadding(0, dp(4), 0, 0)
            })
            card.addView(body)
            listBox.addView(card)
        }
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
