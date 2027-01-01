package com.jarvis.assistant.ui

import android.content.Intent
import android.graphics.Color
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.jarvis.assistant.CrashReporter
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.Connectivity
import com.jarvis.assistant.databinding.FragmentHomeBinding
import com.jarvis.assistant.memory.MemoryActivity
import com.jarvis.assistant.memory.MemoryLabels
import com.jarvis.assistant.memory.MemoryStore
import androidx.activity.result.contract.ActivityResultContracts
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.service.JarvisService.Companion.Phase
import com.jarvis.assistant.voice.VoiceTypingHelper
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class HomeFragment : Fragment() {

    private var _ui: FragmentHomeBinding? = null
    private val ui get() = _ui!!
    private lateinit var settings: Settings
    private val io = Executors.newSingleThreadExecutor()
    private val voiceTypingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = VoiceTypingHelper.extractBestText(res.resultCode, res.data) ?: return@registerForActivityResult
        if (_ui != null) VoiceTypingHelper.insertDictation(ui.commandInput, spoken)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _ui = FragmentHomeBinding.inflate(inflater, container, false)
        settings = Settings(requireContext())

        ui.powerButton.setOnClickListener {
            if (JarvisService.running) JarvisService.stop(requireContext()) else startJarvis()
            ui.root.postDelayed({ if (_ui != null) refresh() }, 350)
        }
        ui.brandHeader.setOnClickListener {
            startActivity(Intent(requireContext(), AiProfilesActivity::class.java))
        }
        ui.reactor.setOnClickListener {
            when {
                !JarvisService.running -> startJarvis(JarvisService.ACTION_LISTEN)
                JarvisService.phase == Phase.LISTENING -> startJarvis(JarvisService.ACTION_STOP_TASK)
                JarvisService.phase == Phase.WORKING -> startJarvis(JarvisService.ACTION_STOP_TASK)
                else -> startJarvis(JarvisService.ACTION_LISTEN)
            }
        }
        ui.reactor.setOnLongClickListener {
            startActivity(Intent(requireContext(), OrbStudioActivity::class.java))
            true
        }
        ui.pauseResumeButton.setOnClickListener {
            if (JarvisService.running) {
                val action = if (JarvisService.paused) JarvisService.ACTION_RESUME_TASK else JarvisService.ACTION_PAUSE_TASK
                startJarvis(action)
                ui.root.postDelayed({ if (_ui != null) refresh() }, 200)
            }
        }
        ui.abortButton.setOnClickListener { if (JarvisService.running) startJarvis(JarvisService.ACTION_STOP_TASK) }
        ui.talkButton.setOnClickListener { startJarvis(JarvisService.ACTION_LISTEN) }
        ui.talkButton.setOnLongClickListener {
            VoiceTypingHelper.launch(requireContext(), voiceTypingLauncher, "Dictate command in Hindi or English…")
            true
        }
        ui.routinesButton.setOnClickListener { startActivity(Intent(requireContext(), RoutinesActivity::class.java)) }
        ui.memoryQuickButton.setOnClickListener { startActivity(Intent(requireContext(), MemoryActivity::class.java)) }
        ui.securityQuickButton.setOnClickListener { startActivity(Intent(requireContext(), SecurityActivity::class.java)) }
        ui.callAssistantQuickButton.setOnClickListener { startActivity(Intent(requireContext(), CallAssistantActivity::class.java)) }
        ui.connectorsQuickButton.setOnClickListener { startActivity(Intent(requireContext(), SkillsStoreActivity::class.java)) }
        ui.historyButton.setOnClickListener { (activity as? MainActivity)?.goTo(R.id.nav_activity) }
        ui.networkPill.setOnClickListener { startActivity(Intent(requireContext(), OfflineActivity::class.java)) }
        ui.hudTelemetryBar.setOnClickListener { showSystemBriefingDialog() }
        ui.hudBriefing.setOnClickListener { showSystemBriefingDialog() }
        ui.sendButton.setOnClickListener { runTypedCommand() }
        ui.commandInput.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) { runTypedCommand(); true } else false
        }
        ui.crashShare.setOnClickListener {
            val report = CrashReporter.pending(requireContext()) ?: return@setOnClickListener
            startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Jarvis crash report")
                    .putExtra(Intent.EXTRA_TEXT, report),
                getString(R.string.crash_share_title),
            ))
            CrashReporter.dismiss(requireContext())
            refresh()
        }
        ui.crashDismiss.setOnClickListener { CrashReporter.dismiss(requireContext()); refresh() }
        ui.modelPill.setOnClickListener { (activity as? MainActivity)?.goTo(R.id.nav_models) }
        ui.setupBanner.setOnClickListener {
            val needsModel = settings.primary() == null
            val needsPermissions = Setup.remaining(requireContext()).any { it.required }
            (activity as? MainActivity)?.goTo(if (needsModel && !needsPermissions) R.id.nav_models else R.id.nav_settings)
        }
        return ui.root
    }

    override fun onResume() {
        super.onResume()
        if (_ui == null) return
        ui.reactor.animate = !settings.lowPowerMode
        JarvisService.statusListener = { if (_ui != null) refresh() }
        refresh()
        loadRecentTasks()
    }

    override fun onPause() {
        super.onPause()
        JarvisService.statusListener = null
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _ui = null
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() {
        val ctx = requireContext()
        val profileStore = com.jarvis.assistant.profiles.AiProfileStore(ctx)
        val activeProfile = profileStore.activeProfile()
        ui.brandTitle.text = activeProfile.name.uppercase()
        val customAvatar = if (activeProfile.logoType == com.jarvis.assistant.profiles.LogoType.IMAGE) {
            profileStore.avatarFile(activeProfile.logoImagePath)?.let { f ->
                runCatching { android.graphics.BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
            }
        } else null
        if (customAvatar != null) {
            ui.brandMark.setImageBitmap(customAvatar)
        } else {
            ui.brandMark.setImageResource(R.drawable.jarvis_brand_mark)
        }
        ui.wakeExample.text = getString(R.string.wake_example, settings.wakePromptPhrase)
        val running = JarvisService.running
        val phase = if (running) JarvisService.phase else Phase.OFF
        val statusTextNow = if (running) JarvisService.status else ""
        val isSpeaking = running && JarvisService.speaking
        val isPaused = running && JarvisService.paused
        val isThinking = phase == Phase.WORKING && statusTextNow.contains("Thinking", ignoreCase = true)
        val offlineForced = settings.aiMode == AiMode.OFFLINE

        val activeModel = settings.profiles().firstOrNull { it.name == JarvisService.activeModel } ?: settings.primary()
        val providerId = if (offlineForced) "offline" else activeModel?.providerId ?: "auto"
        val orbModelName = if (offlineForced) com.jarvis.assistant.runtime.EmbeddedRuntime.get(ctx).activeModelName() else activeModel?.model
        val modelOrb = activeProfile.orbConfig.withProviderAccent(providerId, orbModelName)
        ui.reactor.orbConfig = modelOrb
        ui.reactor.animate = !settings.lowPowerMode && !modelOrb.disableAnimations
        ui.modelIdentity.text = if (offlineForced) "CORE / LOCAL" else activeModel?.let {
            "CORE / ${it.providerId.uppercase()} · ${it.model.uppercase().take(18)}"
        } ?: "CORE / AUTO"
        ui.reactor.amplitude = JarvisService.audioLevel
        ui.reactor.mode = when {
            !running || phase == Phase.OFF -> ArcReactorView.Mode.OFF
            isPaused -> ArcReactorView.Mode.PAUSED
            isSpeaking -> ArcReactorView.Mode.SPEAKING
            phase == Phase.LISTENING -> ArcReactorView.Mode.LISTENING
            isThinking -> ArcReactorView.Mode.THINKING
            phase == Phase.WORKING -> ArcReactorView.Mode.EXECUTING
            else -> ArcReactorView.Mode.IDLE
        }
        ui.statusLabel.text = when {
            !running || phase == Phase.OFF -> getString(R.string.phase_off)
            isPaused -> getString(R.string.phase_paused)
            isSpeaking -> getString(R.string.phase_speaking)
            phase == Phase.LISTENING -> getString(R.string.phase_listening)
            isThinking -> getString(R.string.phase_thinking)
            phase == Phase.WORKING -> getString(R.string.phase_executing)
            else -> getString(R.string.phase_ready)
        }
        ui.statusText.text = if (running) statusTextNow else getString(R.string.home_off_status)

        val last = JarvisService.lastResult
        ui.lastResult.visibility = if (last != null && phase != Phase.WORKING) View.VISIBLE else View.GONE
        ui.lastResult.text = getString(R.string.last_task, last)

        val showControls = phase == Phase.WORKING
        ui.taskControlsRow.visibility = if (showControls) View.VISIBLE else View.GONE
        ui.pauseResumeButton.text = getString(if (isPaused) R.string.resume else R.string.pause)
        ui.pauseResumeButton.setIconResource(if (isPaused) R.drawable.ic_play else R.drawable.ic_pause)

        ui.powerButton.text = getString(if (running) R.string.turn_off else R.string.turn_on)
        ui.powerButton.backgroundTintList = ColorStateList.valueOf(ctx.color(if (running) R.color.surface_high else R.color.accent))
        val fg = ctx.color(if (running) R.color.text else R.color.on_accent)
        ui.powerButton.setTextColor(fg)
        ui.powerButton.iconTint = ColorStateList.valueOf(fg)

        ui.crashCard.visibility = if (CrashReporter.pending(ctx) != null) View.VISIBLE else View.GONE

        val online = Connectivity.isOnline(ctx)
        ui.networkPill.text = when {
            offlineForced -> getString(R.string.mode_offline)
            online -> getString(R.string.status_online)
            else -> getString(R.string.status_offline)
        }
        ui.networkPill.setTextColor(ctx.color(if (online && !offlineForced) R.color.ok else R.color.accent_silver))

        val activeName = if (running) JarvisService.activeModel else null
        val primary = settings.primary()
        ui.modelPill.text = when {
            offlineForced -> com.jarvis.assistant.runtime.EmbeddedRuntime.get(ctx).activeModelName()
            activeName != null -> activeName
            else -> primary?.name ?: getString(R.string.add_a_model)
        }

        val missing = Setup.remaining(ctx).filter { it.required }.map { getString(it.title).lowercase() } +
            (if (primary == null && !offlineForced) listOf(getString(R.string.setup_needs_model)) else emptyList())
        ui.setupBanner.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
        ui.setupBannerText.text = getString(R.string.setup_banner, missing.joinToString(", "))

        updateHudTelemetry(ctx, offlineForced)
    }


    /** Keep Orb Studio geometry while assigning every configured model a stable color identity. */
    private fun com.jarvis.assistant.orb.OrbConfig.withProviderAccent(provider: String, modelName: String?): com.jarvis.assistant.orb.OrbConfig {
        val baseHue = when (provider.lowercase()) {
            "anthropic" -> 32f
            "openai" -> 154f
            "gemini" -> 218f
            "openrouter" -> 292f
            "deepseek" -> 202f
            "groq" -> 18f
            "ollama", "lmstudio", "offline" -> 174f
            else -> 260f
        }
        val seed = "$provider:${modelName.orEmpty()}".hashCode()
        val hue = (baseHue + kotlin.math.abs(seed % 360)).rem(360f)
        fun hex(offset: Float, saturation: Float, value: Float): String {
            val color = Color.HSVToColor(floatArrayOf((hue + offset).rem(360f), saturation, value))
            return String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        }
        return copy(
            primaryHex = hex(0f, 0.68f, 0.96f),
            secondaryHex = hex(34f, 0.62f, 0.88f),
            glowHex = hex(-18f, 0.76f, 0.98f),
        ).normalized()
    }

    private fun updateHudTelemetry(ctx: android.content.Context, offlineForced: Boolean) {
        val bm = ctx.getSystemService(android.content.Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val bat = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        ui.hudBattery.text = if (bat != null) "PWR $bat%" else "PWR --%"
        ui.hudBattery.setTextColor(ctx.color(when {
            bat == null -> R.color.text_dim
            bat <= 20 -> R.color.danger
            bat <= 40 -> R.color.warn
            else -> R.color.ok
        }))

        val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val memInfo = android.app.ActivityManager.MemoryInfo()
        val ramPct = if (am != null) {
            am.getMemoryInfo(memInfo)
            if (memInfo.totalMem > 0L) {
                (((memInfo.totalMem - memInfo.availMem) * 100L) / memInfo.totalMem).toInt().coerceIn(0, 100)
            } else null
        } else null
        ui.hudRam.text = if (ramPct != null) "MEM $ramPct%" else "MEM --%"
        ui.hudRam.setTextColor(ctx.color(when {
            ramPct == null -> R.color.text_dim
            ramPct >= 88 -> R.color.danger
            ramPct >= 72 -> R.color.warn
            else -> R.color.accent_silver
        }))

        val modeLabel = when {
            offlineForced -> "LOCAL"
            settings.aiMode == AiMode.ONLINE -> "CLOUD"
            else -> "AUTO"
        }
        ui.hudMode.text = "CORE $modeLabel"
    }

    private fun showSystemBriefingDialog() {
        val ctx = context ?: return
        val bm = ctx.getSystemService(android.content.Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val bat = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val memInfo = android.app.ActivityManager.MemoryInfo()
        val ramLine = if (am != null) {
            am.getMemoryInfo(memInfo)
            val freeMb = memInfo.availMem / (1024L * 1024L)
            val totalMb = memInfo.totalMem / (1024L * 1024L)
            "$freeMb MB free / $totalMb MB total"
        } else "Unavailable"
        val online = Connectivity.isOnline(ctx)
        val modelName = ui.modelPill.text?.toString().orEmpty()
        val mode = settings.aiMode.name
        val unread = runCatching { com.jarvis.assistant.notifications.NotificationLog.unreadCount(ctx) }.getOrDefault(0)
        val latestNote = runCatching { com.jarvis.assistant.notifications.NotificationLog.all(ctx).firstOrNull() }.getOrNull()
        val connected = runCatching { com.jarvis.assistant.connectors.ConnectorAccountStore(ctx).connectedConnectorIds() }.getOrDefault(emptySet())
        val calConnected = connected.contains("google_calendar") || connected.contains("ms_calendar")
        val gmailConnected = connected.contains("gmail")
        val summary = buildString {
            appendLine("• Power: ${bat?.let { "$it%" } ?: "N/A"}")
            appendLine("• Memory: $ramLine")
            appendLine("• Network: ${if (online) "Online" else "Offline"}")
            appendLine("• AI Core: $mode ($modelName)")
            appendLine("• Service: ${if (JarvisService.running) "Active" else "Standby"}")
            appendLine("• Notifications: $unread unread")
            appendLine("• Connectors: Calendar ${if (calConnected) "connected" else "not connected"} · Gmail ${if (gmailConnected) "connected" else "not connected"}")
            append("• Latest alert: ${latestNote?.let { "${it.title}${if (it.detail.isNotBlank()) " — ${it.detail}" else ""}" } ?: "None"}")
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle("JARVIS Morning Digest")
            .setMessage(summary)
            .setPositiveButton("Run Digest") { _, _ ->
                val prompt = buildString {
                    append("Give me a concise JARVIS morning digest. ")
                    append("System: battery ${bat ?: "unknown"}%, memory $ramLine, network ${if (online) "online" else "offline"}, AI core $mode ($modelName), service ${if (JarvisService.running) "active" else "standby"}. ")
                    append("Notifications: $unread unread. ")
                    if (latestNote != null) append("Latest alert: ${latestNote.title}. ${latestNote.detail}. ")
                    if (calConnected) append("Google/Microsoft calendar is connected; mention checking next events. ") else append("Calendar not connected. ")
                    if (gmailConnected) append("Gmail is connected; mention checking unread mail if relevant. ") else append("Gmail not connected. ")
                    append("Keep it short, actionable, in Hindi+English mix, and end with 2 suggested next actions.")
                }
                if (startJarvis(JarvisService.ACTION_RUN, prompt)) {
                    activity?.moveTaskToBack(true)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun loadRecentTasks() {
        val ctx = context?.applicationContext ?: return
        io.execute {
            val recent = runCatching { MemoryStore.get(ctx).historyDetails(limit = 3) }.getOrDefault(emptyList())
            val view = _ui?.recentList ?: return@execute
            view.post {
                val binding = _ui ?: return@post
                binding.recentList.removeAllViews()
                val dateFmt = DateFormat.getTimeInstance(DateFormat.SHORT)
                if (recent.isEmpty()) {
                    binding.recentList.addView(TextView(binding.root.context).apply {
                        text = getString(R.string.no_recent_tasks)
                        setTextColor(context.color(R.color.text_dim))
                        textSize = 13f
                    })
                    return@post
                }
                recent.forEachIndexed { idx, record ->
                    val row = LinearLayout(binding.root.context).apply {
                        orientation = LinearLayout.VERTICAL
                        val padV = (8 * resources.displayMetrics.density).toInt()
                        setPadding(0, if (idx == 0) 0 else padV, 0, if (idx == recent.lastIndex) 0 else padV)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { (activity as? MainActivity)?.goTo(R.id.nav_activity) }
                    }
                    row.addView(TextView(row.context).apply {
                        text = record.title
                        setTextColor(context.color(R.color.text))
                        textSize = 14f
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    val meta = buildList {
                        add(MemoryLabels.word(row.context, record.state))
                        record.modelName?.takeIf { it.isNotBlank() }?.let(::add)
                        add(dateFmt.format(Date(record.timestamp)))
                    }.joinToString(" · ")
                    row.addView(TextView(row.context).apply {
                        text = meta
                        setTextColor(context.color(R.color.text_dim))
                        textSize = 11f
                    })
                    binding.recentList.addView(row)
                    if (idx < recent.lastIndex) {
                        binding.recentList.addView(View(row.context).apply {
                            setBackgroundColor(context.color(R.color.stroke))
                            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
                        })
                    }
                }
            }
        }
    }

    private fun runTypedCommand() {
        val task = ui.commandInput.text.toString().trim()
        if (task.isEmpty()) return
        if (startJarvis(JarvisService.ACTION_RUN, task)) {
            ui.commandInput.setText("")
            requireActivity().moveTaskToBack(true)
        }
    }

    private fun startJarvis(action: String? = null, task: String? = null): Boolean {
        val started = JarvisService.start(requireContext(), action, task)
        if (!started) {
            Toast.makeText(requireContext(), getString(R.string.needs_mic), Toast.LENGTH_LONG).show()
            requireActivity().requestPermissions(Setup.PERMISSIONS, 1)
        }
        return started
    }
}
