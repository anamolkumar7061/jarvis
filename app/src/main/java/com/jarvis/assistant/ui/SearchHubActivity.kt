package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.ai.Connectivity
import com.jarvis.assistant.search.SearchEngine
import com.jarvis.assistant.search.SearchResponse
import com.jarvis.assistant.voice.VoiceTypingHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Hybrid Search Hub (v0.6.0):
 * - Clear ONLINE / OFFLINE status pill
 * - Voice Typing mic on query bar
 * - Auto / Online / Offline search modes
 * - Clickable HTTPS source links & explicit distinction between local facts and web sources
 */
class SearchHubActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var statusPill: TextView
    private lateinit var queryInput: EditText
    private lateinit var metaView: TextView
    private lateinit var resultsContainer: LinearLayout
    private var mode: String = "AUTO"

    private val voiceTypingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = VoiceTypingHelper.extractBestText(res.resultCode, res.data) ?: return@registerForActivityResult
        VoiceTypingHelper.insertDictation(queryInput, spoken)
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
            text = getString(R.string.search_hub_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        statusPill = TextView(this).apply {
            typeface = mono
            textSize = 10.5f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setBackgroundResource(R.drawable.bg_pill)
        }
        header.addView(statusPill)
        root.addView(header)

        root.addView(TextView(this).apply {
            text = getString(R.string.search_hub_sub)
            textSize = 12.5f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(4), dp(4), dp(12))
        })

        // Search input + mic
        queryInput = EditText(this).apply {
            hint = "Ask in Hindi or English (e.g. Android API, मौसम, notes)…"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_command)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minimumHeight = dp(48)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    runSearch(); true
                } else false
            }
        }
        root.addView(VoiceTypingHelper.wrapWithMic(this, queryInput) {
            VoiceTypingHelper.launch(this, voiceTypingLauncher, "Speak search query in Hindi or English…")
        })

        // Mode chips
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(8))
        }
        val modes = listOf("AUTO" to "Auto", "ONLINE" to "Online Web", "OFFLINE" to "Offline Local")
        modes.forEach { (key, label) ->
            chipRow.addView(Chip(this).apply {
                text = label
                isCheckable = true
                isChecked = key == mode
                minimumHeight = dp(48)
                setTextColor(color(R.color.text))
                chipBackgroundColor = ColorStateList.valueOf(color(if (key == mode) R.color.surface_high else R.color.surface))
                chipStrokeColor = ColorStateList.valueOf(color(R.color.stroke))
                chipStrokeWidth = dp(1).toFloat()
                setOnClickListener {
                    mode = key
                    for (i in 0 until chipRow.childCount) {
                        val c = chipRow.getChildAt(i) as? Chip ?: continue
                        val active = i == modes.indexOfFirst { it.first == key }
                        c.isChecked = active
                        c.chipBackgroundColor = ColorStateList.valueOf(color(if (active) R.color.surface_high else R.color.surface))
                    }
                }
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) }
            })
        }
        root.addView(chipRow)

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow.addView(MaterialButton(this).apply {
            text = "Search"
            minimumHeight = dp(48)
            setBackgroundColor(color(R.color.accent))
            setTextColor(color(R.color.on_accent))
            cornerRadius = dp(12)
            setOnClickListener { runSearch() }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.2f).apply { marginEnd = dp(8) }
        })
        actionRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Browser Assistant"
            minimumHeight = dp(48)
            setTextColor(color(R.color.text))
            strokeColor = ColorStateList.valueOf(color(R.color.stroke))
            cornerRadius = dp(12)
            setOnClickListener { startActivity(Intent(this@SearchHubActivity, BrowserAssistantActivity::class.java)) }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        root.addView(actionRow)

        metaView = TextView(this).apply {
            text = "Facts vs. assumptions: offline results come strictly from your saved memory, command history, and tasks. Online results link directly to Wikipedia or DuckDuckGo."
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(2), dp(14), dp(2), dp(8))
        }
        root.addView(metaView)

        resultsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(resultsContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
        updateConnectivityBadge()
    }

    override fun onResume() {
        super.onResume()
        updateConnectivityBadge()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun updateConnectivityBadge() {
        val online = Connectivity.isOnline(this)
        statusPill.text = if (online) "ONLINE" else "OFFLINE"
        statusPill.setTextColor(color(if (online) R.color.ok else R.color.accent_silver))
    }

    private fun runSearch() {
        val q = queryInput.text?.toString()?.trim().orEmpty()
        if (q.isEmpty()) {
            Toast.makeText(this, "Enter a search query first.", Toast.LENGTH_SHORT).show()
            return
        }
        val online = Connectivity.isOnline(this)
        updateConnectivityBadge()
        val useOnline = when (mode) {
            "ONLINE" -> true
            "OFFLINE" -> false
            else -> online
        }
        if (useOnline && !online) {
            metaView.text = "No internet connection — live web search requires connectivity. Running honest offline local search instead."
            io.execute {
                val res = SearchEngine.searchOffline(this, q)
                runOnUiThread { renderResponse(res, fallbackNotice = true) }
            }
            return
        }
        metaView.text = if (useOnline) "Searching online (HTTPS Wikipedia + DuckDuckGo)…" else "Searching offline local memory & history…"
        resultsContainer.removeAllViews()
        io.execute {
            val res = if (useOnline) {
                val web = SearchEngine.searchOnline(q)
                val local = SearchEngine.searchOffline(this, q)
                SearchResponse(
                    query = q,
                    isOnlineModeUsed = true,
                    statusNote = web.statusNote + if (local.results.isNotEmpty()) " (+${local.results.size} local match)" else "",
                    results = local.results + web.results,
                )
            } else {
                SearchEngine.searchOffline(this, q)
            }
            runOnUiThread { renderResponse(res, fallbackNotice = false) }
        }
    }

    private fun renderResponse(response: SearchResponse, fallbackNotice: Boolean) {
        metaView.text = if (fallbackNotice) "OFFLINE FALLBACK: ${response.statusNote}" else response.statusNote
        resultsContainer.removeAllViews()
        if (response.results.isEmpty()) {
            resultsContainer.addView(TextView(this).apply {
                text = "No matching entries found."
                textSize = 13f
                setTextColor(color(R.color.text_dim))
                setPadding(dp(4), dp(12), dp(4), dp(12))
            })
            return
        }
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        response.results.forEach { item ->
            val card = MaterialCardView(this).apply {
                setCardBackgroundColor(color(R.color.surface))
                strokeColor = color(R.color.stroke)
                strokeWidth = dp(1)
                radius = dp(14).toFloat()
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            }
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }
            body.addView(TextView(this).apply {
                text = "${if (item.isOnline) "WEB" else "LOCAL"} · ${item.source.uppercase(Locale.US)}"
                typeface = mono
                textSize = 10f
                setTextColor(color(if (item.isOnline) R.color.accent_silver else R.color.ok))
            })
            body.addView(TextView(this).apply {
                text = item.title
                typeface = display
                textSize = 15f
                setTextColor(color(R.color.text))
                setPadding(0, dp(3), 0, dp(3))
            })
            body.addView(TextView(this).apply {
                text = item.snippet
                textSize = 12.5f
                setTextColor(color(R.color.text_dim))
            })
            val link = item.url
            if (link != null && link.startsWith("https://")) {
                body.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = "Open Source"
                    minimumHeight = dp(48)
                    textSize = 11.5f
                    setTextColor(color(R.color.text))
                    strokeColor = ColorStateList.valueOf(color(R.color.stroke))
                    cornerRadius = dp(10)
                    layoutParams = LinearLayout.LayoutParams(-2, dp(48)).apply { topMargin = dp(8) }
                    setOnClickListener {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                            .onFailure { Toast.makeText(this@SearchHubActivity, "Cannot open source link.", Toast.LENGTH_SHORT).show() }
                    }
                })
            }
            card.addView(body)
            resultsContainer.addView(card)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
