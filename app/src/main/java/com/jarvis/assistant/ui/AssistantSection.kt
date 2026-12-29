package com.jarvis.assistant.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.Endpoints
import com.jarvis.assistant.ai.LocalServerManager
import com.jarvis.assistant.ai.ServerHealth
import com.jarvis.assistant.contacts.PermissionActivity
import com.jarvis.assistant.memory.MemoryActivity
import com.jarvis.assistant.runtime.EmbeddedRuntime
import com.jarvis.assistant.runtime.OfflineModels
import com.jarvis.assistant.voice.VoskDownloads
import com.jarvis.assistant.voice.VoskModelInfo
import com.jarvis.assistant.voice.VoskModels

/** The "Assistant" card on the Settings page: AI mode, voice language, safety and memory switches, on-phone model status. */
object AssistantSection {
    /** Adds the card to [parent] and returns a function that refreshes it (called when the page is shown). */
    fun attach(context: Context, settings: Settings, parent: ViewGroup): () -> Unit {
        val view = LayoutInflater.from(context).inflate(R.layout.view_assistant_section, parent, false)
        parent.addView(view)

        val modeChips = view.findViewById<ChipGroup>(R.id.aiModeChips)
        val modeHint = view.findViewById<TextView>(R.id.aiModeHint)
        modeChips.addChoice(context.getString(R.string.mode_auto), AiMode.AUTO.name)
        modeChips.addChoice(context.getString(R.string.mode_online), AiMode.ONLINE.name)
        modeChips.addChoice(context.getString(R.string.mode_offline), AiMode.OFFLINE.name)
        modeChips.select(settings.aiMode.name)
        modeHint.setText(modeText(settings.aiMode))
        modeChips.setOnCheckedStateChangeListener { _, _ ->
            val mode = AiMode.parse(modeChips.selectedTag)
            settings.aiMode = mode
            modeHint.setText(modeText(mode))
        }

        val langChips = view.findViewById<ChipGroup>(R.id.speechLangChips)
        val langHint = view.findViewById<TextView>(R.id.speechLangHint)
        langChips.addChoice(context.getString(R.string.lang_en), "en")
        langChips.addChoice(context.getString(R.string.lang_hi), "hi")
        langChips.select(settings.speechLanguage)
        langHint.setText(langText(settings.speechLanguage))
        langChips.setOnCheckedStateChangeListener { _, _ ->
            val lang = langChips.selectedTag ?: "en"
            settings.speechLanguage = lang
            langHint.setText(langText(lang))
        }

        view.findViewById<MaterialSwitch>(R.id.confirmSwitch).apply {
            isChecked = settings.confirmSensitive
            setOnCheckedChangeListener { _, checked -> settings.confirmSensitive = checked }
        }
        view.findViewById<MaterialSwitch>(R.id.shareMemorySwitch).apply {
            isChecked = settings.shareMemoryWithCloud
            setOnCheckedChangeListener { _, checked -> settings.shareMemoryWithCloud = checked }
        }
        view.findViewById<MaterialSwitch>(R.id.autoStartSwitch).apply {
            isChecked = settings.localServerAutoStart
            setOnCheckedChangeListener { _, checked -> settings.localServerAutoStart = checked }
        }
        view.findViewById<MaterialButton>(R.id.permissionsButton).setOnClickListener {
            context.startActivity(PermissionActivity.intent(context))
        }
        view.findViewById<MaterialButton>(R.id.memoriesButton).setOnClickListener {
            context.startActivity(Intent(context, MemoryActivity::class.java))
        }

        view.findViewById<MaterialSwitch>(R.id.rememberTasksSwitch).apply {
            isChecked = settings.rememberTasks
            setOnCheckedChangeListener { _, checked -> settings.rememberTasks = checked }
        }
        view.findViewById<MaterialSwitch>(R.id.embeddedSwitch).apply {
            isChecked = settings.embeddedRuntimeEnabled
            setOnCheckedChangeListener { _, checked -> settings.embeddedRuntimeEnabled = checked }
        }
        view.findViewById<MaterialSwitch>(R.id.mobileDownloadSwitch).apply {
            isChecked = settings.downloadModelOnMobile
            setOnCheckedChangeListener { _, checked -> settings.downloadModelOnMobile = checked }
        }
        val runtimeStatus = view.findViewById<TextView>(R.id.runtimeStatus)
        val runtimeButton = view.findViewById<MaterialButton>(R.id.runtimeButton)
        val modelChips = view.findViewById<ChipGroup>(R.id.offlineModelChips)
        val modelInfo = view.findViewById<TextView>(R.id.offlineModelInfo)
        val deleteButton = view.findViewById<MaterialButton>(R.id.deleteModelButton)
        val runtime = EmbeddedRuntime.get(context)
        OfflineModels.all.forEach {
            modelChips.addChoice(context.getString(R.string.offline_model_choice, it.name, it.downloadSizeLabel), it.id)
        }
        modelChips.select(runtime.selectedModel().id)
        modelChips.setOnCheckedStateChangeListener { _, _ ->
            val id = modelChips.selectedTag ?: return@setOnCheckedStateChangeListener
            if (id != runtime.selectedModel().id) runtime.switchModel(id)
            showModels(context, runtime, modelChips, modelInfo, deleteButton)
            showRuntime(runtime, runtimeStatus, runtimeButton)
        }
        deleteButton.setOnClickListener {
            val model = runtime.selectedModel()
            AlertDialog.Builder(context)
                .setTitle(context.getString(R.string.offline_model_delete_title, model.name))
                .setMessage(context.getString(R.string.offline_model_delete_message, model.downloadSizeLabel))
                .setPositiveButton(R.string.delete) { _, _ ->
                    runtime.deleteModel(model.id)
                    showModels(context, runtime, modelChips, modelInfo, deleteButton)
                    showRuntime(runtime, runtimeStatus, runtimeButton)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        runtimeButton.setOnClickListener {
            if (runtime.status.phase == EmbeddedRuntime.Phase.DOWNLOADING) runtime.cancelDownload()
            else runtime.downloadSelected(true) // the user pressed the button explicitly
            view.postDelayed({
                showModels(context, runtime, modelChips, modelInfo, deleteButton)
                showRuntime(runtime, runtimeStatus, runtimeButton)
            }, 600)
        }
        val voskHiStatus = view.findViewById<TextView>(R.id.voskHindiStatus)
        val voskHiButton = view.findViewById<MaterialButton>(R.id.voskHindiButton)
        val voskEnStatus = view.findViewById<TextView>(R.id.voskEnglishStatus)
        val voskEnButton = view.findViewById<MaterialButton>(R.id.voskEnglishButton)
        voskHiButton.setOnClickListener {
            VoskDownloads.start(context, VoskModels.HINDI)
            showVosk(context, VoskModels.HINDI, voskHiStatus, voskHiButton)
        }
        voskEnButton.setOnClickListener {
            VoskDownloads.start(context, VoskModels.ENGLISH)
            showVosk(context, VoskModels.ENGLISH, voskEnStatus, voskEnButton)
        }
        // While this page is open, keep the download/runtime lines up to date.
        val ticker = object : Runnable {
            override fun run() {
                showModels(context, runtime, modelChips, modelInfo, deleteButton)
                showRuntime(runtime, runtimeStatus, runtimeButton)
                showVosk(context, VoskModels.HINDI, voskHiStatus, voskHiButton)
                showVosk(context, VoskModels.ENGLISH, voskEnStatus, voskEnButton)
                if (view.isAttachedToWindow) view.postDelayed(this, 1500)
            }
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { v.post(ticker) }
            override fun onViewDetachedFromWindow(v: View) { v.removeCallbacks(ticker) }
        })

        val status = view.findViewById<TextView>(R.id.localStatus)
        return {
            refreshStatus(context, settings, view, status)
            showModels(context, runtime, modelChips, modelInfo, deleteButton)
            showRuntime(runtime, runtimeStatus, runtimeButton)
            showVosk(context, VoskModels.HINDI, voskHiStatus, voskHiButton)
            showVosk(context, VoskModels.ENGLISH, voskEnStatus, voskEnButton)
        }
    }

    private fun showVosk(context: Context, info: VoskModelInfo, status: TextView, button: MaterialButton) {
        val pct = VoskDownloads.progress(info.id)
        val installed = VoskModels.isInstalled(context, info)
        when {
            pct != null -> {
                status.text = context.getString(R.string.vosk_downloading, info.name, pct)
                button.visibility = View.GONE
            }
            installed -> {
                status.text = context.getString(R.string.vosk_installed, info.name, info.sizeLabel)
                button.visibility = View.GONE
            }
            else -> {
                val error = VoskDownloads.error(info.id)
                status.text = if (error != null) context.getString(R.string.vosk_failed, info.name, error)
                else context.getString(R.string.vosk_not_installed, info.name, info.sizeLabel)
                button.visibility = View.VISIBLE
                button.isEnabled = true
                button.text = context.getString(R.string.vosk_download, info.name, info.sizeLabel)
            }
        }
    }

    private fun deviceRam(context: Context): Pair<Long, Boolean> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L to false
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return info.totalMem to am.isLowRamDevice
    }

    private fun showModels(context: Context, rt: EmbeddedRuntime, chips: ChipGroup, info: TextView, delete: MaterialButton) {
        val model = rt.selectedModel()
        if (chips.selectedTag != model.id) chips.select(model.id)
        val (total, low) = deviceRam(context)
        val fits = OfflineModels.fits(model, total, low)
        info.text = context.getString(
            R.string.offline_model_info,
            model.summary, model.downloadSizeLabel, model.ramRequirementLabel, model.license,
            OfflineModels.formatRam(total),
            context.getString(if (fits) R.string.offline_model_fits else R.string.offline_model_tight),
        )
        delete.visibility = if (rt.hasModel(model) && !rt.isDownloading(model)) View.VISIBLE else View.GONE
    }

    private fun showRuntime(rt: EmbeddedRuntime, text: TextView, button: MaterialButton) {
        val s = rt.status
        val c = text.context
        val model = rt.selectedModel()
        val (line, label) = when {
            !rt.isSupported() -> c.getString(R.string.runtime_unsupported) to null
            s.phase == EmbeddedRuntime.Phase.DOWNLOADING ->
                (if (s.percent >= 0) c.getString(R.string.runtime_downloading_percent, s.percent, s.detail)
                else c.getString(R.string.runtime_downloading, s.detail)) to c.getString(R.string.pause_download)
            s.phase == EmbeddedRuntime.Phase.RUNNING -> c.getString(R.string.runtime_running) to null
            s.phase == EmbeddedRuntime.Phase.STARTING -> c.getString(R.string.runtime_starting) to null
            s.phase == EmbeddedRuntime.Phase.FAILED -> c.getString(R.string.runtime_failed, s.detail) to null
            rt.hasModel(model) -> c.getString(R.string.runtime_installed_model, model.name, model.downloadSizeLabel) to null
            else -> c.getString(
                R.string.runtime_not_downloaded_model, model.name, model.downloadSizeLabel,
                model.ramRequirementLabel.lowercase(), s.detail,
            ) to c.getString(R.string.download_embedded_model)
        }
        text.text = line
        button.visibility = if (label == null) View.GONE else View.VISIBLE
        if (label != null) button.text = label
    }

    private fun refreshStatus(context: Context, settings: Settings, view: View, status: TextView) {
        val profile = settings.modelsInOrder().firstOrNull { Endpoints.secure(it.baseUrl) && Endpoints.isLoopback(it.baseUrl) }
        if (profile == null) {
            status.setText(R.string.local_none)
            return
        }
        status.setText(R.string.local_checking)
        val manager = LocalServerManager(context, settings)
        Thread({
            val state = manager.health(profile.baseUrl, 1000)
            val text = when (state) {
                ServerHealth.State.OK -> context.getString(R.string.local_running, profile.name)
                ServerHealth.State.LOADING -> context.getString(R.string.local_loading, profile.name)
                ServerHealth.State.DOWN ->
                    context.getString(R.string.local_down, profile.name)
            }
            view.post { status.text = text }
        }, "jarvis-status").apply { isDaemon = true }.start()
    }

    private fun modeText(mode: AiMode) = when (mode) {
        AiMode.AUTO -> R.string.mode_auto_hint
        AiMode.ONLINE -> R.string.mode_online_hint
        AiMode.OFFLINE -> R.string.mode_offline_hint
    }

    private fun langText(lang: String) =
        if (lang == "hi") R.string.lang_hi_hint else R.string.lang_en_hint
}
