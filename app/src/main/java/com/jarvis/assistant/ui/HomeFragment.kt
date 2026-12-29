package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.jarvis.assistant.CrashReporter
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.memory.MemoryActivity
import com.jarvis.assistant.databinding.FragmentHomeBinding
import com.jarvis.assistant.profile.OrbState
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.service.JarvisService.Companion.Phase

class HomeFragment : Fragment() {

    private var _ui: FragmentHomeBinding? = null
    private val ui get() = _ui!!
    private lateinit var settings: Settings

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _ui = FragmentHomeBinding.inflate(inflater, container, false)
        settings = Settings(requireContext())
        ui.powerButton.setOnClickListener {
            if (JarvisService.running) JarvisService.stop(requireContext()) else startJarvis()
            ui.root.postDelayed({ if (_ui != null) refresh() }, 400)
        }
        ui.abortButton.setOnClickListener { if (JarvisService.running) startJarvis(JarvisService.ACTION_STOP_TASK) }
        ui.talkButton.setOnClickListener { startJarvis(JarvisService.ACTION_LISTEN) }
        ui.routinesButton.setOnClickListener { startActivity(Intent(requireContext(), RoutinesActivity::class.java)) }
        ui.historyButton.setOnClickListener {
            startActivity(Intent(requireContext(), MemoryActivity::class.java).putExtra(MemoryActivity.EXTRA_HISTORY, true))
        }
        ui.sendButton.setOnClickListener { runTypedCommand() }
        ui.commandInput.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) { runTypedCommand(); true } else false
        }
        ui.crashShare.setOnClickListener {
            val report = CrashReporter.pending(requireContext()) ?: return@setOnClickListener
            startActivity(android.content.Intent.createChooser(
                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "Jarvis crash report")
                    .putExtra(android.content.Intent.EXTRA_TEXT, report),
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
        ui.reactor.animate = true
        JarvisService.statusListener = { if (_ui != null) refresh() }
        JarvisService.liveListener = { if (_ui != null) refresh() }
        refresh()
    }

    override fun onPause() {
        super.onPause()
        JarvisService.statusListener = null
        JarvisService.liveListener = null
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _ui = null
    }

    private fun refresh() {
        val ctx = requireContext()
        val orb = settings.activeOrb
        val live = JarvisService.live
        val running = JarvisService.running
        val phase = if (running) live.phase else Phase.OFF
        val status = if (running) JarvisService.status else getString(R.string.home_off_status)
        val thinking = phase == Phase.WORKING && status.startsWith("Thinking")

        ui.appTitle.text = settings.activeProfile.name
        ui.reactor.config = orb.copy(colorArgb = settings.activeProfile.colorArgb)
        ui.reactor.lowBattery = live.lowBattery
        ui.reactor.orbState = when (phase) {
            Phase.OFF -> OrbState.OFF
            Phase.IDLE -> OrbState.IDLE
            Phase.LISTENING -> OrbState.LISTENING
            Phase.WORKING -> if (thinking) OrbState.THINKING else OrbState.WORKING
            Phase.SPEAKING -> OrbState.SPEAKING
        }
        ui.reactor.level = if (phase == Phase.LISTENING || phase == Phase.SPEAKING) live.level() else null
        val size = (orb.sizeDp * ctx.resources.displayMetrics.density).toInt()
        ui.reactor.layoutParams = ui.reactor.layoutParams.apply { width = size; height = size }

        ui.statusLabel.text = when (phase) {
            Phase.OFF -> getString(R.string.phase_off)
            Phase.IDLE -> getString(R.string.phase_ready)
            Phase.LISTENING -> getString(R.string.orb_listening)
            Phase.WORKING -> if (thinking) getString(R.string.orb_thinking) else getString(R.string.orb_working)
            Phase.SPEAKING -> getString(R.string.orb_speaking)
        }
        ui.statusText.text = status
        // Live spoken words under the orb: partial recognition, final command, or the spoken reply.
        val words = live.words.trim()
        ui.liveWords.visibility = if (words.isNotEmpty() && phase != Phase.OFF) View.VISIBLE else View.GONE
        ui.liveWords.text = words

        val steps = live.steps
        ui.stepsCard.visibility = if (steps.isNotEmpty() && phase != Phase.OFF) View.VISIBLE else View.GONE
        if (steps.isNotEmpty()) {
            ui.stepsList.removeAllViews()
            steps.forEach { step ->
                ui.stepsList.addView(TextView(ctx).apply {
                    text = step
                    textSize = 13f
                    setTextColor(ctx.color(R.color.text))
                    setPadding(0, 4, 0, 4)
                })
            }
        }

        ui.wakeExample.text = getString(R.string.wake_example, settings.wakePromptPhrase)
        val last = JarvisService.lastResult
        ui.lastResult.visibility = if (last != null && phase != Phase.WORKING && words.isEmpty()) View.VISIBLE else View.GONE
        ui.lastResult.text = getString(R.string.last_task, last)
        ui.abortButton.visibility = if (phase == Phase.WORKING) View.VISIBLE else View.GONE

        ui.powerButton.text = getString(if (running) R.string.turn_off else R.string.turn_on)
        ui.powerButton.backgroundTintList = ColorStateList.valueOf(ctx.color(if (running) R.color.surface_high else R.color.accent))
        val fg = ctx.color(if (running) R.color.text else R.color.on_accent)
        ui.powerButton.setTextColor(fg)
        ui.powerButton.iconTint = ColorStateList.valueOf(fg)

        ui.crashCard.visibility = if (CrashReporter.pending(ctx) != null) View.VISIBLE else View.GONE

        val primary = settings.primary()
        ui.modelPill.text = primary?.name ?: getString(R.string.add_a_model)
        val online = com.jarvis.assistant.ai.Connectivity.isOnline(ctx)
        val mode = when (settings.aiMode) {
            com.jarvis.assistant.ai.AiMode.AUTO -> getString(R.string.mode_auto)
            com.jarvis.assistant.ai.AiMode.ONLINE -> getString(R.string.mode_online)
            com.jarvis.assistant.ai.AiMode.OFFLINE -> getString(R.string.mode_offline)
        }
        val runtime = com.jarvis.assistant.runtime.EmbeddedRuntime.get(ctx)
        val local = when (runtime.status.phase) {
            com.jarvis.assistant.runtime.EmbeddedRuntime.Phase.RUNNING -> getString(R.string.home_state_running)
            com.jarvis.assistant.runtime.EmbeddedRuntime.Phase.STARTING -> getString(R.string.home_state_starting)
            com.jarvis.assistant.runtime.EmbeddedRuntime.Phase.DOWNLOADING -> getString(R.string.home_state_downloading)
            com.jarvis.assistant.runtime.EmbeddedRuntime.Phase.STOPPED -> getString(R.string.home_state_installed)
            else -> getString(R.string.home_state_not_downloaded)
        }
        ui.connectionPill.text = listOf(
            mode,
            getString(if (online) R.string.status_online else R.string.status_offline),
            "${runtime.modelName()}: $local",
        ).joinToString(" · ")

        val missing = Setup.remaining(ctx).filter { it.required }.map { getString(it.title).lowercase() } +
            (if (primary == null) listOf(getString(R.string.setup_needs_model)) else emptyList())
        ui.setupBanner.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
        ui.setupBannerText.text = getString(R.string.setup_banner, missing.joinToString(", "))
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
