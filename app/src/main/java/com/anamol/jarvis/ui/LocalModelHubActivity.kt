package com.anamol.jarvis.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.anamol.jarvis.R
import com.anamol.jarvis.runtime.GgufDownloader
import com.anamol.jarvis.runtime.LocalModelCandidate
import com.anamol.jarvis.runtime.LocalModelCatalog
import com.anamol.jarvis.runtime.LocalModelTier
import com.anamol.jarvis.runtime.ModelSupportStatus
import com.anamol.jarvis.voice.VoiceTypingHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Offline AI Model Hub (v0.6.0): evaluates all 20 candidate models with honest metadata,
 * device RAM/storage recommendation, Voice Typing search, tier filters, pause/resume GGUF
 * downloads via [GgufDownloader], checksum/header verification, deletion, and active selection.
 */
class LocalModelHubActivity : AppCompatActivity() {

    private val io = Executors.newCachedThreadPool()
    private val activeDownloaders = ConcurrentHashMap<String, GgufDownloader>()
    private val progressMap = ConcurrentHashMap<String, Pair<Int, String>>()

    private lateinit var modelsDir: File
    private lateinit var deviceSummary: TextView
    private lateinit var searchInput: EditText
    private lateinit var listContainer: LinearLayout

    private var selectedFilter: String = "ALL"
    private var totalRamMb: Long = 0L
    private var freeStorageMb: Long = 0L

    private val voiceTypingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = VoiceTypingHelper.extractBestText(res.resultCode, res.data) ?: return@registerForActivityResult
        VoiceTypingHelper.insertDictation(searchInput, spoken)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        modelsDir = LocalModelCatalog.modelsDir(this)
        totalRamMb = LocalModelCatalog.deviceTotalRamMb(this)
        freeStorageMb = LocalModelCatalog.freeStorageMb(this)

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

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_back)
            iconTint = ColorStateList.valueOf(color(R.color.text))
            contentDescription = getString(R.string.back)
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setOnClickListener { finish() }
        })
        topBar.addView(TextView(this).apply {
            text = getString(R.string.local_model_hub_title)
            typeface = display
            textSize = 22f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = getString(R.string.local_model_hub_sub)
            textSize = 12.5f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(2), dp(4), dp(12))
        })

        // Device compatibility banner
        val devCard = card()
        val devBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        deviceSummary = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setTextColor(color(R.color.accent_silver))
        }
        devBody.addView(deviceSummary)
        devCard.addView(devBody)
        root.addView(devCard)

        // Search with Voice Typing
        searchInput = EditText(this).apply {
            hint = "Search 20 models (e.g. Qwen3, Gemma, Apache, Hindi)…"
            setTextColor(color(R.color.text))
            setHintTextColor(color(R.color.text_dim))
            setBackgroundResource(R.drawable.bg_command)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minimumHeight = dp(48)
            textSize = 13f
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderModels()
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        root.addView(VoiceTypingHelper.wrapWithMic(this, searchInput) {
            VoiceTypingHelper.launch(this, voiceTypingLauncher, "Search offline models…")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        })

        // Filter Chips
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(10), 0, dp(10))
        }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val filters = listOf(
            "ALL" to "All (${LocalModelCatalog.ALL_MODELS.size})",
            LocalModelTier.LOW_RESOURCE.name to "Low Resource",
            LocalModelTier.BALANCED.name to "Balanced",
            LocalModelTier.ADVANCED.name to "Advanced",
            "DOWNLOADED" to "Downloaded",
        )
        filters.forEach { (key, label) ->
            val chip = Chip(this).apply {
                text = label
                isCheckable = true
                isChecked = key == selectedFilter
                minimumHeight = dp(48)
                setTextColor(color(R.color.text))
                chipBackgroundColor = ColorStateList.valueOf(color(if (key == selectedFilter) R.color.surface_high else R.color.surface))
                chipStrokeColor = ColorStateList.valueOf(color(R.color.stroke))
                chipStrokeWidth = dp(1).toFloat()
                setOnClickListener {
                    selectedFilter = key
                    for (i in 0 until chipRow.childCount) {
                        val c = chipRow.getChildAt(i) as? Chip ?: continue
                        val active = i == filters.indexOfFirst { it.first == key }
                        c.isChecked = active
                        c.chipBackgroundColor = ColorStateList.valueOf(color(if (active) R.color.surface_high else R.color.surface))
                    }
                    renderModels()
                }
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) }
            }
            chipRow.addView(chip)
        }
        chipScroll.addView(chipRow)
        root.addView(chipScroll)

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        setContentView(scroll)
        scroll.padForSystemBars()
        updateDeviceBanner()
        renderModels()
    }

    override fun onDestroy() {
        activeDownloaders.values.forEach { it.cancel() }
        io.shutdownNow()
        super.onDestroy()
    }

    private fun updateDeviceBanner() {
        freeStorageMb = LocalModelCatalog.freeStorageMb(this)
        val recTier = LocalModelCatalog.recommendTier(totalRamMb)
        val usedMb = LocalModelCatalog.totalDownloadedBytes(this) / (1024L * 1024L)
        val activeName = LocalModelCatalog.ALL_MODELS.firstOrNull {
            it.id == LocalModelCatalog.getActiveModelId(this)
        }?.name ?: "Default Embedded / None"
        val socNote = if (LocalModelCatalog.isSnapdragon4Gen2Class()) "\nSnapdragon 4 Gen 2 class detected: prefer Low/Balanced." else ""
        deviceSummary.text = "RAM: ${totalRamMb} MB · Free storage: ${freeStorageMb} MB · Models disk: ${usedMb} MB\n" +
            "Recommended tier: ${recTier.label} · Active: $activeName$socNote"
    }

    private fun renderModels() {
        listContainer.removeAllViews()
        val tier = LocalModelTier.entries.firstOrNull { it.name == selectedFilter }
        val onlyDl = selectedFilter == "DOWNLOADED"
        val list = LocalModelCatalog.filter(
            query = searchInput.text?.toString().orEmpty(),
            tier = tier,
            onlyDownloaded = onlyDl,
            baseDir = modelsDir,
        )
        if (list.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "No matching models in this filter."
                textSize = 13f
                setTextColor(color(R.color.text_dim))
                setPadding(dp(4), dp(16), dp(4), dp(16))
            })
            return
        }
        val activeId = LocalModelCatalog.getActiveModelId(this)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)

        list.forEach { model ->
            val downloaded = model.isDownloaded(modelsDir)
            val partFile = File(model.fileIn(modelsDir).path + ".part")
            val hasPartial = partFile.isFile && partFile.length() > 0L
            val dlProgress = progressMap[model.id]
            val isDownloading = activeDownloaders.containsKey(model.id)
            val isActive = model.id == activeId
            val compat = LocalModelCatalog.checkDeviceCompatibility(model, totalRamMb, freeStorageMb)

            val card = card()
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }

            // Title row
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(TextView(this).apply {
                text = model.name
                typeface = display
                textSize = 15.5f
                setTextColor(color(R.color.text))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            top.addView(TextView(this).apply {
                text = if (isActive) "ACTIVE" else model.status.label.uppercase(Locale.US)
                typeface = mono
                textSize = 10f
                setTextColor(color(if (isActive || downloaded) R.color.ok else R.color.accent_silver))
            })
            body.addView(top)

            // Specs
            body.addView(TextView(this).apply {
                text = "${model.tier.label} · ${model.downloadSizeMb} MB · RAM ~${model.estimatedRamMb} MB · Ctx ${model.contextLength / 1024}k\n" +
                    "Hindi: ${model.hindiRating.label} · Tools: ${model.toolCallingRating.label} · ${model.license}"
                typeface = mono
                textSize = 10.5f
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(4), 0, dp(4))
            })

            body.addView(TextView(this).apply {
                text = model.summary
                textSize = 12.5f
                setTextColor(color(R.color.text))
            })

            if (!compat.canRunComfortably && compat.warning != null) {
                body.addView(TextView(this).apply {
                    text = "⚠ ${compat.warning}"
                    textSize = 11f
                    setTextColor(color(R.color.accent_silver))
                    setPadding(0, dp(4), 0, 0)
                })
            }

            if (isDownloading || dlProgress != null) {
                val pct = dlProgress?.first ?: 0
                val phase = dlProgress?.second.orEmpty()
                body.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = pct.coerceIn(0, 100)
                    isIndeterminate = isDownloading && pct <= 0
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
                })
                body.addView(TextView(this).apply {
                    text = "$phase${if (pct > 0) " ($pct%)" else ""}"
                    typeface = mono
                    textSize = 10.5f
                    setTextColor(color(R.color.accent_silver))
                })
            }

            // Action row
            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            }
            when {
                isDownloading -> {
                    btnRow.addView(outlinedBtn("Pause") {
                        activeDownloaders[model.id]?.cancel()
                        activeDownloaders.remove(model.id)
                        progressMap[model.id] = (progressMap[model.id]?.first ?: 0) to "Paused (resumable)"
                        renderModels()
                    }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
                }
                downloaded -> {
                    btnRow.addView(primaryBtn(if (isActive) "Active Model" else "Use Model") {
                        LocalModelCatalog.setActiveModelId(this, model.id)
                        updateDeviceBanner()
                        renderModels()
                        Toast.makeText(this, "Selected ${model.name}", Toast.LENGTH_SHORT).show()
                    }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
                    btnRow.addView(outlinedBtn("Delete") {
                        confirmDelete(model)
                    }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.7f).apply { marginEnd = dp(6) } })
                }
                model.downloadUrl != null && model.status == ModelSupportStatus.SUPPORTED_GGUF -> {
                    val label = if (hasPartial) "Resume" else "Download (${model.downloadSizeMb} MB)"
                    btnRow.addView(primaryBtn(label) { startDownload(model) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.3f).apply { marginEnd = dp(6) }
                    })
                }
                else -> {
                    btnRow.addView(outlinedBtn("Open Repo") { openUrl(model.repoUrl) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.2f).apply { marginEnd = dp(6) }
                    })
                }
            }
            btnRow.addView(outlinedBtn("Details") { showDetails(model) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.75f)
            })
            body.addView(btnRow)
            card.addView(body)
            listContainer.addView(card)
        }
    }

    private fun startDownload(model: LocalModelCandidate) {
        val url = model.downloadUrl ?: return
        val dest = model.fileIn(modelsDir)
        val dl = GgufDownloader(url = url, dest = dest)
        activeDownloaders[model.id] = dl
        progressMap[model.id] = 0 to "Starting…"
        renderModels()
        io.execute {
            val result = dl.download(
                onProgress = { done, total ->
                    val pct = if (total > 0L) ((done * 100L) / total).toInt() else 0
                    progressMap[model.id] = pct to "Downloading"
                    runOnUiThread { renderModels() }
                },
                onPhase = { phase ->
                    progressMap[model.id] = (progressMap[model.id]?.first ?: 0) to phase
                    runOnUiThread { renderModels() }
                },
            )
            activeDownloaders.remove(model.id)
            runOnUiThread {
                when (result) {
                    is GgufDownloader.Result.Ok -> {
                        progressMap.remove(model.id)
                        updateDeviceBanner()
                        renderModels()
                        Toast.makeText(this, "${model.name} verified & ready", Toast.LENGTH_SHORT).show()
                    }
                    is GgufDownloader.Result.Cancelled -> {
                        renderModels()
                    }
                    is GgufDownloader.Result.Failed -> {
                        progressMap[model.id] = 0 to result.reason
                        renderModels()
                        Toast.makeText(this, result.reason, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun confirmDelete(model: LocalModelCandidate) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${model.name}?")
            .setMessage("Removes the downloaded GGUF file (~${model.downloadSizeMb} MB) from app storage.")
            .setPositiveButton("Delete") { _, _ ->
                val f = model.fileIn(modelsDir)
                f.delete()
                File(f.path + ".ok").delete()
                File(f.path + ".part").delete()
                if (LocalModelCatalog.getActiveModelId(this) == model.id) {
                    LocalModelCatalog.setActiveModelId(this, null)
                }
                progressMap.remove(model.id)
                updateDeviceBanner()
                renderModels()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun showDetails(model: LocalModelCandidate) {
        val compat = LocalModelCatalog.checkDeviceCompatibility(model, totalRamMb, freeStorageMb)
        val msg = buildString {
            append("Family: ${model.family} (${model.paramsLabel})\n")
            append("Format: ${model.format} · Quant: ${model.quantization}\n")
            append("Download Size: ${model.downloadSizeMb} MB · Est. RAM: ~${model.estimatedRamMb} MB\n")
            append("Context: ${model.contextLength} tokens\n")
            append("Hindi: ${model.hindiRating.label} · Tool Calling: ${model.toolCallingRating.label}\n")
            append("License: ${model.license}\n")
            append("Status: ${model.status.label}\n")
            append("Hardware: ${model.acceleratorNotes}\n")
            if (compat.warning != null) append("\nDevice Warning: ${compat.warning}\n")
            append("\nRepository:\n${model.repoUrl}")
        }
        AlertDialog.Builder(this)
            .setTitle(model.name)
            .setMessage(msg)
            .setPositiveButton("Open Hugging Face") { _, _ -> openUrl(model.repoUrl) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, "Cannot open browser for link.", Toast.LENGTH_SHORT).show() }
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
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
