package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import androidx.activity.result.contract.ActivityResultContracts
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.agent.Llm
import com.jarvis.assistant.ai.Endpoints
import com.jarvis.assistant.voice.VoiceTypingHelper
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Browser Intelligence Assistant:
 * - Search the web safely in the user's browser
 * - Fetch & extract readable text from public HTTPS URLs (rejects private/loopback targets)
 * - Summarize pages or compare two sources using the user's configured AI model
 */
class BrowserAssistantActivity : AppCompatActivity() {
    private lateinit var settings: Settings
    private lateinit var outputText: TextView
    private var voiceTarget: EditText? = null
    private val voiceTypingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = VoiceTypingHelper.extractBestText(res.resultCode, res.data) ?: return@registerForActivityResult
        voiceTarget?.let { VoiceTypingHelper.insertDictation(it, text) }
    }
    private val io = Executors.newSingleThreadExecutor()
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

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
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }
        scroll.addView(root)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.browser_intel_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = "Safe browsing: Jarvis never submits payments, logins, or sensitive forms without your explicit approval."
            typeface = mono
            textSize = 11f
            setTextColor(color(R.color.accent_silver))
            setPadding(dp(4), 0, dp(4), dp(12))
        })

        // Search card
        val searchCard = card()
        val sb = body(searchCard)
        sb.addView(label("Search the web or documentation"))
        val searchInput = EditText(this).apply {
            hint = "e.g. Android AccessibilityService docs"
            setSingleLine()
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
        }
        sb.addView(VoiceTypingHelper.wrapWithMic(this, searchInput) {
            voiceTarget = searchInput
            VoiceTypingHelper.launch(this, voiceTypingLauncher, "Search query in Hindi or English…")
        })
        sb.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Open web search"
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener {
                val q = searchInput.text.toString().trim()
                if (q.isEmpty()) return@setOnClickListener
                val url = "https://www.google.com/search?q=${URLEncoder.encode(q, "UTF-8")}"
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { Toast.makeText(context, "No browser app available.", Toast.LENGTH_SHORT).show() }
            }
        })
        root.addView(searchCard)

        // Summarize / Extract / Compare card
        val urlCard = card()
        val ub = body(urlCard)
        ub.addView(label("Webpage URL (HTTPS only)"))
        val urlInput = EditText(this).apply {
            hint = "https://example.com/article"
            setSingleLine()
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
        }
        ub.addView(urlInput)
        ub.addView(label("Second URL to compare (optional)"))
        val compareInput = EditText(this).apply {
            hint = "https://example.com/other-source"
            setSingleLine()
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
        }
        ub.addView(compareInput)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        btnRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Extract text"
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }
            setOnClickListener { analyzeUrl(urlInput.text.toString().trim(), compareInput.text.toString().trim(), summarize = false) }
        })
        btnRow.addView(MaterialButton(this).apply {
            text = "AI summarize"
            isAllCaps = false
            backgroundTintList = ColorStateList.valueOf(color(R.color.accent))
            setTextColor(color(R.color.on_accent))
            cornerRadius = dp(12)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) }
            setOnClickListener { analyzeUrl(urlInput.text.toString().trim(), compareInput.text.toString().trim(), summarize = true) }
        })
        ub.addView(btnRow)
        root.addView(urlCard)

        // Output card
        val outCard = card()
        val ob = body(outCard)
        ob.addView(label("Output"))
        outputText = TextView(this).apply {
            text = "Enter a query or public HTTPS URL above."
            textSize = 13f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(color(R.color.text))
            setTextIsSelectable(true)
        }
        ob.addView(outputText)
        root.addView(outCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun analyzeUrl(rawUrl: String, secondUrl: String, summarize: Boolean) {
        if (rawUrl.isEmpty()) {
            outputText.text = "Please enter an HTTPS URL first."
            return
        }
        outputText.text = if (summarize) "Fetching and summarizing…" else "Extracting readable text…"
        io.execute {
            val result = runCatching {
                val firstText = fetchReadableText(rawUrl)
                val secondText = if (secondUrl.isNotEmpty()) fetchReadableText(secondUrl) else null
                if (!summarize) {
                    buildString {
                        append("Source 1:\n").append(firstText.take(2000))
                        if (secondText != null) append("\n\nSource 2:\n").append(secondText.take(2000))
                    }
                } else {
                    val model = settings.primary() ?: error("No AI model configured yet. Add one on the Models tab.")
                    val cfg = model.toConfig()
                    if (cfg.preset.needsKey && cfg.apiKey.isBlank()) error("${model.name} has no API key.")
                    if (cfg.runtimeClient == null && !Endpoints.secure(cfg.baseUrl)) error("Use HTTPS for your AI model endpoint.")
                    val prompt = if (secondText == null) {
                        "Summarize this webpage concisely with key takeaways:\n\n$firstText"
                    } else {
                        "Compare these two sources clearly, highlighting agreements, differences, and key takeaways.\n\nSOURCE 1 ($rawUrl):\n$firstText\n\nSOURCE 2 ($secondUrl):\n$secondText"
                    }
                    Llm.newSession(cfg, "You are a helpful research assistant. Be clear, factual, and concise.", emptyList())
                        .send(prompt, emptyList()).text.ifBlank { "No summary returned by ${model.name}." }
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                outputText.text = result.getOrElse { "Error: ${it.message ?: "Could not load page"}" }
            }
        }
    }

    private fun fetchReadableText(rawUrl: String): String {
        val uri = URI(rawUrl)
        require(uri.scheme.equals("https", ignoreCase = true)) { "Only public HTTPS URLs are allowed." }
        val host = uri.host ?: error("Invalid URL host.")
        // Prevent SSRF to loopback/private network addresses.
        val addrs = InetAddress.getAllByName(host)
        for (addr in addrs) {
            require(!addr.isLoopbackAddress && !addr.isSiteLocalAddress && !addr.isLinkLocalAddress && !addr.isAnyLocalAddress) {
                "Private or local network URLs are blocked for safety."
            }
        }
        val req = Request.Builder()
            .url(rawUrl)
            .header("User-Agent", "AnamolJarvisAI/0.2.0")
            .build()
        val body = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} from $host")
            resp.body?.string().orEmpty()
        }
        val cleanedHtml = body
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
        val plain = Html.fromHtml(cleanedHtml, Html.FROM_HTML_MODE_LEGACY).toString()
            .replace(Regex("\\s+"), " ")
            .trim()
        return plain.take(6000).ifEmpty { "No readable text found on $host." }
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }

    private fun body(card: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        card.addView(this)
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        typeface = ResourcesCompat.getFont(context, R.font.space_grotesk)
        textSize = 12f
        setTextColor(color(R.color.text_dim))
        setPadding(0, dp(6), 0, dp(4))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
}
