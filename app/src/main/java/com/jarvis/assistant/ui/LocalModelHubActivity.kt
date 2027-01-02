package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.runtime.CompatibilityLevel
import com.jarvis.assistant.runtime.EmbeddedRuntime
import com.jarvis.assistant.runtime.GgufDownloader
import com.jarvis.assistant.runtime.LocalModelCandidate
import com.jarvis.assistant.runtime.LocalModelCatalog
import com.jarvis.assistant.runtime.LocalModelTier
import com.jarvis.assistant.runtime.ModelCategory
import com.jarvis.assistant.runtime.ModelDownloadQueue
import com.jarvis.assistant.runtime.ModelSupportStatus
import com.jarvis.assistant.voice.VoiceTypingHelper
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Offline AI Model Hub: evaluates 20 local model candidates with honest metadata,
 * hardware compatibility labels, category filters, bounded [ModelDownloadQueue],
 * real-time %, speed, ETA progress via targeted row updates (zero full-list rebuilds),
 * Pause/Resume/Cancel, verification, load/unload, and full BottomSheet Model Details.
 */
class LocalModelHubActivity : AppCompatActivity() {

    private class RowViews(
        val statusBadge: TextView,
        val progressBox: LinearLayout,
        val progressBar: ProgressBar,
        val progressText: TextView,
        val actionRow: LinearLayout,
    )

    private val worker = Executors.newSingleThreadExecutor()
    private val rowHandles = HashMap<String, RowViews>()

    private lateinit var queue: ModelDownloadQueue
    private lateinit var runtime: EmbeddedRuntime
    private lateinit var modelsDir: File
    private lateinit var deviceSummary: TextView
    private lateinit var queueToggleBtn: MaterialButton
    private lateinit var searchInput: EditText
    private lateinit var listContainer: LinearLayout

    private var selectedFilter: String = "ALL"
    private var totalRamMb: Long = 0L
    private var freeStorageMb: Long = 0L

    private val queueListener: (String, ModelDownloadQueue.ItemSnapshot) -> Unit = { modelId, snap ->
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            updateRowForSnapshot(modelId, snap)
            if (snap.state == ModelDownloadQueue.State.COMPLETED ||
                snap.state == ModelDownloadQueue.State.CANCELLED ||
                snap.state == ModelDownloadQueue.State.FAILED
            ) {
                updateDeviceBanner()
            }
        }
    }

    private val voiceTypingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = VoiceTypingHelper.extractBestText(res.resultCode, res.data) ?: return@registerForActivityResult
        VoiceTypingHelper.insertDictation(searchInput, spoken)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        queue = ModelDownloadQueue.get(this)
        runtime = EmbeddedRuntime.get(this)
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
            setPadding(dp(20), dp(14), dp(20), dp(36))
        }
        scroll.addView(root)

        // Header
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
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) }
        })
        topBar.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
            setIconResource(R.drawable.ic_more_vert)
            iconTint = ColorStateList.valueOf(color(R.color.text_dim))
            contentDescription = "Model Hub Options"
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setOnClickListener { showHubMenu(it) }
        })
        root.addView(topBar)

        root.addView(TextView(this).apply {
            text = getString(R.string.local_model_hub_sub)
            textSize = 12.5f
            setTextColor(color(R.color.text_dim))
            setPadding(dp(4), dp(2), dp(4), dp(12))
        })

        // Compact dashboard card
        val devCard = card()
        val devBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        deviceSummary = TextView(this).apply {
            typeface = mono
            textSize = 11.5f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(color(R.color.text))
        }
        devBody.addView(deviceSummary)

        val dashControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        queueToggleBtn = outlinedBtn("Queue: ${queue.getMaxConcurrent()}x") {
            val next = if (queue.getMaxConcurrent() == 1) 2 else 1
            queue.setMaxConcurrent(next)
            queueToggleBtn.text = "Queue: ${next}x"
            Toast.makeText(this, "Max simultaneous downloads: $next", Toast.LENGTH_SHORT).show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        }
        dashControls.addView(queueToggleBtn)
        dashControls.addView(outlinedBtn(getString(R.string.legal_model_policy_title).substringBefore(" &")) {
            startActivity(LegalInfoActivity.intent(this, LegalInfoActivity.SECTION_MODEL_POLICY))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        })
        devBody.addView(dashControls)
        devCard.addView(devBody)
        root.addView(devCard)

        // Search
        searchInput = EditText(this).apply {
            hint = "Search models, language, license…"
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

        // Category & Tier Chips
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(10), 0, dp(10))
        }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val filters = listOf(
            "ALL" to "All (${LocalModelCatalog.ALL_MODELS.size})",
            "DOWNLOADED" to "Installed",
            LocalModelTier.LOW_RESOURCE.name to "Lightweight",
            LocalModelTier.BALANCED.name to "Balanced",
            LocalModelTier.ADVANCED.name to "Advanced",
            "CAT_${ModelCategory.HINDI_MULTILINGUAL.name}" to "Hindi / Multi",
            "CAT_${ModelCategory.CODING.name}" to "Coding",
            "CAT_${ModelCategory.REASONING.name}" to "Reasoning",
            "CAT_${ModelCategory.EXPERIMENTAL.name}" to "Experimental",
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

    override fun onStart() {
        super.onStart()
        queue.addListener(queueListener)
        updateDeviceBanner()
        queue.allSnapshots().forEach { (id, snap) -> updateRowForSnapshot(id, snap) }
    }

    override fun onStop() {
        queue.removeListener(queueListener)
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun showHubMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, "Download History")
            menu.add(0, 2, 1, getString(R.string.legal_model_policy_title))
            menu.add(0, 3, 2, getString(R.string.offline_center))
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> showHistoryDialog()
                    2 -> startActivity(LegalInfoActivity.intent(this@LocalModelHubActivity, LegalInfoActivity.SECTION_MODEL_POLICY))
                    3 -> startActivity(Intent(this@LocalModelHubActivity, OfflineActivity::class.java))
                }
                true
            }
            show()
        }
    }

    private fun showHistoryDialog() {
        val entries = queue.history(20)
        val df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        val msg = if (entries.isEmpty()) {
            "No model downloads recorded yet."
        } else {
            entries.joinToString("\n\n") { e ->
                val sizeStr = if (e.bytes > 0L) " · ${formatBytes(e.bytes)}" else ""
                "${e.modelName} [${e.outcome}]$sizeStr\n${df.format(Date(e.timestampMs))}${if (e.note.isNotBlank()) " · ${e.note}" else ""}"
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Download History")
            .setMessage(msg)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun updateDeviceBanner() {
        freeStorageMb = LocalModelCatalog.freeStorageMb(this)
        val recTier = LocalModelCatalog.recommendTier(totalRamMb)
        val installedCount = LocalModelCatalog.ALL_MODELS.count { it.isDownloaded(modelsDir) }
        val usedMb = LocalModelCatalog.totalDownloadedBytes(this) / (1024L * 1024L)
        val activeName = runtime.activeModelName()
        val activeState = runtime.engineState().label
        val dlCount = queue.activeOrQueuedCount()
        deviceSummary.text =
            "Installed: $installedCount/${LocalModelCatalog.ALL_MODELS.size} · Queue: $dlCount · Disk: $usedMb MB\n" +
            "RAM: $totalRamMb MB · Free: $freeStorageMb MB · Rec: ${recTier.label}\n" +
            "Active: $activeName ($activeState)"
    }

    private fun renderModels() {
        listContainer.removeAllViews()
        rowHandles.clear()

        val tier = LocalModelTier.entries.firstOrNull { it.name == selectedFilter }
        val category = if (selectedFilter.startsWith("CAT_")) {
            ModelCategory.entries.firstOrNull { "CAT_${it.name}" == selectedFilter }
        } else null
        val onlyDl = selectedFilter == "DOWNLOADED"

        val list = LocalModelCatalog.filter(
            query = searchInput.text?.toString().orEmpty(),
            tier = tier,
            onlyDownloaded = onlyDl,
            baseDir = modelsDir,
            category = category,
        )
        if (list.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "No matching models for this filter."
                textSize = 13f
                setTextColor(color(R.color.text_dim))
                setPadding(dp(4), dp(20), dp(4), dp(20))
            })
            return
        }

        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        list.forEach { model ->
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
            val badge = TextView(this).apply {
                typeface = mono
                textSize = 10f
            }
            top.addView(badge)
            body.addView(top)

            // Concise spec & speed line
            body.addView(TextView(this).apply {
                text = "Speed: ${model.tokPerSecEstimate} (${model.speedLabel}) · Hindi: ${model.hindiRating.label}\n" +
                    "${model.developer} · ${model.downloadSizeMb} MB · RAM ~${model.estimatedRamMb} MB · ${model.contextLength / 1024}k ctx\n" +
                    "${compat.level.label} · ${model.license}"
                typeface = mono
                textSize = 10.5f
                setLineSpacing(dp(2).toFloat(), 1f)
                setTextColor(color(R.color.text_dim))
                setPadding(0, dp(4), 0, dp(4))
            })

            body.addView(TextView(this).apply {
                text = model.summary
                textSize = 12.5f
                setTextColor(color(R.color.text))
            })

            // Vector warning row (replaces emoji)
            if (compat.level == CompatibilityLevel.LIMITED_PERFORMANCE ||
                compat.level == CompatibilityLevel.NOT_RECOMMENDED ||
                compat.level == CompatibilityLevel.UNSUPPORTED
            ) {
                compat.warning?.let { warnText ->
                    val warnRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.TOP
                        setPadding(0, dp(6), 0, 0)
                    }
                    warnRow.addView(ImageView(this).apply {
                        setImageResource(R.drawable.ic_warning)
                        imageTintList = ColorStateList.valueOf(color(R.color.warn))
                        contentDescription = "Compatibility warning"
                        layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply {
                            topMargin = dp(2)
                            marginEnd = dp(6)
                        }
                    })
                    warnRow.addView(TextView(this).apply {
                        text = warnText
                        textSize = 11f
                        setTextColor(color(R.color.text_dim))
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    })
                    body.addView(warnRow)
                }
            }

            // Progress container (updated in place without rebuilding the list!)
            val progressBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(0, dp(8), 0, 0)
            }
            val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = 0
                layoutParams = LinearLayout.LayoutParams(-1, -2)
            }
            val progressText = TextView(this).apply {
                typeface = mono
                textSize = 10.5f
                setTextColor(color(R.color.accent_silver))
                setPadding(0, dp(3), 0, 0)
            }
            progressBox.addView(progressBar)
            progressBox.addView(progressText)
            body.addView(progressBox)

            val actionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            }
            body.addView(actionRow)

            card.addView(body)
            listContainer.addView(card)

            val handle = RowViews(badge, progressBox, progressBar, progressText, actionRow)
            rowHandles[model.id] = handle
            bindRowDynamicState(model, handle, queue.snapshot(model.id))
        }
    }

    private fun updateRowForSnapshot(modelId: String, snap: ModelDownloadQueue.ItemSnapshot) {
        val handle = rowHandles[modelId] ?: return
        val model = LocalModelCatalog.ALL_MODELS.firstOrNull { it.id == modelId } ?: return
        bindRowDynamicState(model, handle, snap)
    }

    private fun bindRowDynamicState(
        model: LocalModelCandidate,
        handle: RowViews,
        snap: ModelDownloadQueue.ItemSnapshot?,
    ) {
        val downloaded = model.isDownloaded(modelsDir)
        val hasPartial = File(model.fileIn(modelsDir).path + ".part").let { it.isFile && it.length() > 0L }
        val activeId = LocalModelCatalog.getActiveModelId(this)
        val isActive = model.id == activeId || (activeId == null && runtime.activeModelId() == model.id && downloaded)
        val isBusy = snap?.state == ModelDownloadQueue.State.QUEUED ||
            snap?.state == ModelDownloadQueue.State.DOWNLOADING ||
            snap?.state == ModelDownloadQueue.State.VERIFYING

        handle.statusBadge.text = when {
            isBusy -> snap!!.state.name
            isActive -> "ACTIVE"
            downloaded -> "INSTALLED"
            else -> model.status.label.uppercase(Locale.US)
        }
        handle.statusBadge.setTextColor(
            color(if (isActive || downloaded) R.color.ok else R.color.accent_silver)
        )

        // Update progress bar & metrics in place
        if (snap != null && snap.state != ModelDownloadQueue.State.COMPLETED && snap.state != ModelDownloadQueue.State.CANCELLED) {
            handle.progressBox.visibility = View.VISIBLE
            handle.progressBar.isIndeterminate =
                snap.state == ModelDownloadQueue.State.QUEUED ||
                    (snap.state == ModelDownloadQueue.State.DOWNLOADING && snap.percent <= 0)
            handle.progressBar.progress = snap.percent.coerceIn(0, 100)
            handle.progressText.text = when (snap.state) {
                ModelDownloadQueue.State.QUEUED -> "Waiting in download queue…"
                ModelDownloadQueue.State.DOWNLOADING -> buildString {
                    append("${snap.percent}%")
                    if (snap.totalBytes > 0L) append(" · ${formatBytes(snap.doneBytes)} / ${formatBytes(snap.totalBytes)}")
                    if (snap.bytesPerSecond > 0L) append(" · ${formatBytes(snap.bytesPerSecond)}/s")
                    if (snap.etaSeconds >= 0L) append(" · ETA ${GgufDownloader.formatEta(snap.etaSeconds)}")
                    if (snap.supportsRange) append(" · Resumable")
                }
                ModelDownloadQueue.State.VERIFYING -> "Verifying GGUF header & integrity…"
                ModelDownloadQueue.State.PAUSED -> "Paused at ${snap.percent}% (resumable)"
                ModelDownloadQueue.State.FAILED -> "Error: ${snap.errorMessage.ifBlank { "Download failed" }}"
                else -> ""
            }
        } else {
            handle.progressBox.visibility = View.GONE
        }

        // Rebuild only this row's action buttons when state changes
        val stateKey = "$isBusy|$downloaded|$isActive|$hasPartial|${snap?.state}"
        if (handle.actionRow.tag == stateKey) return
        handle.actionRow.tag = stateKey
        handle.actionRow.removeAllViews()

        when {
            snap?.state == ModelDownloadQueue.State.QUEUED ||
                snap?.state == ModelDownloadQueue.State.DOWNLOADING ||
                snap?.state == ModelDownloadQueue.State.VERIFYING -> {
                handle.actionRow.addView(outlinedBtn("Pause") {
                    queue.pause(model.id)
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
                handle.actionRow.addView(outlinedBtn("Cancel") {
                    queue.cancelAndRemovePartial(model)
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) } })
            }
            snap?.state == ModelDownloadQueue.State.PAUSED || (hasPartial && !downloaded) -> {
                handle.actionRow.addView(primaryBtn("Resume") {
                    queue.enqueue(model)
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.1f).apply { marginEnd = dp(6) } })
                handle.actionRow.addView(outlinedBtn("Cancel") {
                    queue.cancelAndRemovePartial(model)
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.9f).apply { marginEnd = dp(6) } })
            }
            downloaded -> {
                handle.actionRow.addView(primaryBtn(if (isActive) "Active" else "Use Model") {
                    runtime.switchActiveModel(model.id)
                    updateDeviceBanner()
                    renderModels()
                    Toast.makeText(this, "Active model: ${model.name}", Toast.LENGTH_SHORT).show()
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.1f).apply { marginEnd = dp(6) } })
                handle.actionRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonStyle).apply {
                    setIconResource(R.drawable.ic_more_vert)
                    iconTint = ColorStateList.valueOf(color(R.color.text))
                    contentDescription = "More actions for ${model.name}"
                    minimumWidth = dp(48)
                    minimumHeight = dp(48)
                    setOnClickListener { showModelOverflow(it, model) }
                    layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(2) }
                })
            }
            model.downloadUrl != null && model.status == ModelSupportStatus.SUPPORTED_GGUF -> {
                val label = if (snap?.state == ModelDownloadQueue.State.FAILED) "Retry" else "Download"
                handle.actionRow.addView(primaryBtn(label) {
                    queue.enqueue(model)
                }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.2f).apply { marginEnd = dp(6) } })
            }
            else -> {
                handle.actionRow.addView(outlinedBtn("Open Repo") { openUrl(model.repoUrl) }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.2f).apply { marginEnd = dp(6) }
                })
            }
        }
        handle.actionRow.addView(outlinedBtn("Details") { showDetailsSheet(model) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.85f)
        })
    }

    private fun showModelOverflow(anchor: View, model: LocalModelCandidate) {
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, "Load into RAM")
            menu.add(0, 2, 1, "Unload from RAM")
            menu.add(0, 3, 2, "Verify File Integrity")
            menu.add(0, 4, 3, "Re-download")
            menu.add(0, 5, 4, "Delete Model")
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> {
                        runtime.switchActiveModel(model.id)
                        Toast.makeText(this@LocalModelHubActivity, "Loading ${model.name}…", Toast.LENGTH_SHORT).show()
                        worker.execute {
                            val ok = runtime.ensureRunning(explicitUserStart = true)
                            runOnUiThread {
                                updateDeviceBanner()
                                Toast.makeText(
                                    this@LocalModelHubActivity,
                                    if (ok) getString(R.string.offline_model_loaded_toast)
                                    else getString(R.string.offline_model_load_failed_toast, runtime.status.detail),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }
                    2 -> {
                        runtime.unload()
                        updateDeviceBanner()
                        Toast.makeText(this@LocalModelHubActivity, "Model unloaded to free RAM.", Toast.LENGTH_SHORT).show()
                    }
                    3 -> {
                        val (ok, msg) = queue.verifyModel(model)
                        Toast.makeText(this@LocalModelHubActivity, if (ok) "OK: $msg" else "Failed: $msg", Toast.LENGTH_LONG).show()
                    }
                    4 -> {
                        queue.deleteModel(model)
                        queue.enqueue(model)
                        renderModels()
                    }
                    5 -> confirmDelete(model)
                }
                true
            }
            show()
        }
    }

    private fun confirmDelete(model: LocalModelCandidate) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${model.name}?")
            .setMessage("Removes the downloaded GGUF file (~${model.downloadSizeMb} MB) from app storage.")
            .setPositiveButton("Delete") { _, _ ->
                queue.deleteModel(model)
                updateDeviceBanner()
                renderModels()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun showDetailsSheet(model: LocalModelCandidate) {
        val compat = LocalModelCatalog.checkDeviceCompatibility(model, totalRamMb, freeStorageMb)
        val sheet = BottomSheetDialog(this)
        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.surface))
            setPadding(dp(20), dp(18), dp(20), dp(28))
        }
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(this, R.font.jetbrains_mono)

        box.addView(TextView(this).apply {
            text = model.name
            typeface = display
            textSize = 20f
            setTextColor(color(R.color.text))
        })
        box.addView(TextView(this).apply {
            text = "${model.developer} · ${compat.level.label}"
            typeface = mono
            textSize = 11.5f
            setTextColor(color(if (compat.canRunComfortably) R.color.ok else R.color.accent_silver))
            setPadding(0, dp(4), 0, dp(10))
        })
        box.addView(TextView(this).apply {
            text = model.summary
            textSize = 13f
            setTextColor(color(R.color.text))
            setPadding(0, 0, 0, dp(12))
        })

        val rows = listOf(
            "Family / Size" to "${model.family} (${model.paramsLabel})",
            "Est. Speed" to "${model.tokPerSecEstimate} (${model.speedLabel} · device dependent)",
            "Format / Quant" to "${model.format} · ${model.quantization}",
            "Download Size" to "${model.downloadSizeMb} MB",
            "Storage Needed" to "~${model.storageRequiredMb} MB free",
            "Estimated RAM" to "~${model.estimatedRamMb} MB",
            "Context Window" to "${model.contextLength} tokens",
            "Languages" to model.supportedLanguages,
            "Hindi / Tools" to "${model.hindiRating.label} / ${model.toolCallingRating.label}",
            "License" to model.license,
            "Availability" to model.status.label,
            "Checksum" to (model.expectedSha256 ?: "Checked via server header if published"),
            "Verification" to model.lastVerifiedDate,
            "Hardware Notes" to model.acceleratorNotes,
        )
        rows.forEach { (k, v) ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(4), 0, dp(4))
            }
            r.addView(TextView(this).apply {
                text = k
                textSize = 11.5f
                setTextColor(color(R.color.text_dim))
                layoutParams = LinearLayout.LayoutParams(dp(116), -2)
            })
            r.addView(TextView(this).apply {
                text = v
                textSize = 12f
                setTextColor(color(R.color.text))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            box.addView(r)
        }

        compat.warning?.let { w ->
            box.addView(TextView(this).apply {
                text = "Compatibility Note: $w"
                textSize = 12f
                setTextColor(color(R.color.warn))
                setPadding(0, dp(10), 0, 0)
            })
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        }
        btnRow.addView(primaryBtn("Open Hugging Face") {
            sheet.dismiss()
            openUrl(model.repoUrl)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) } })
        btnRow.addView(outlinedBtn("Close") { sheet.dismiss() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 0.7f)
        })
        box.addView(btnRow)

        scroll.addView(box)
        sheet.setContentView(scroll)
        sheet.show()
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, "Cannot open browser for link.", Toast.LENGTH_SHORT).show() }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
        else -> "$bytes B"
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
        isAllCaps = false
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
        isAllCaps = false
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
