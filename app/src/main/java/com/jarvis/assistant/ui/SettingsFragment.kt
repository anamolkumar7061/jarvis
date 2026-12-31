package com.jarvis.assistant.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import com.google.android.material.card.MaterialCardView
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings

/**
 * Clean, categorized Settings Hub organizing every Jarvis capability into 12 focused sections
 * instead of a single crowded scroll page.
 */
class SettingsFragment : Fragment() {
    private lateinit var settings: Settings
    private var listContainer: LinearLayout? = null

    private data class Entry(
        val icon: Int,
        val title: Int,
        val subtitle: Int,
        val meta: () -> String? = { null },
        val onClick: () -> Unit,
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val ctx = requireContext()
        settings = Settings(ctx)

        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(ctx.color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
        }
        scroll.addView(root)

        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }
        headerRow.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.jarvis_brand_mark)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.splash_logo_desc)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) }
        })
        val headerTitles = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        headerTitles.addView(TextView(ctx).apply {
            text = getString(R.string.settings_title)
            typeface = ResourcesCompat.getFont(ctx, R.font.space_grotesk)
            textSize = 26f
            setTextColor(ctx.color(R.color.text))
        })
        headerTitles.addView(TextView(ctx).apply {
            text = "Jarvis · Organized by capability"
            textSize = 13f
            setTextColor(ctx.color(R.color.text_dim))
        })
        headerRow.addView(headerTitles)
        root.addView(headerRow)

        listContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroyView() {
        listContainer = null
        super.onDestroyView()
    }

    private fun render() {
        val ctx = context ?: return
        val container = listContainer ?: return
        container.removeAllViews()

        val groups = listOf(
            "Intelligence" to listOf(
                Entry(R.drawable.ic_star_outline, R.string.ai_creator_title, R.string.ai_creator_subtitle, {
                    com.jarvis.assistant.profiles.AiProfileStore(ctx).activeProfile().name
                }) {
                    startActivity(Intent(ctx, AiProfilesActivity::class.java))
                },
                Entry(R.drawable.ic_bolt, R.string.agents_hub_title, R.string.agents_hub_sub, {
                    "${com.jarvis.assistant.agent.AgentRole.entries.size} agents"
                }) {
                    startActivity(Intent(ctx, AgentsHubActivity::class.java))
                },
                Entry(R.drawable.ic_wave, R.string.orb_studio_title, R.string.orb_studio_sub, {
                    com.jarvis.assistant.profiles.AiProfileStore(ctx).activeProfile().orbConfig.design.displayName
                }) {
                    startActivity(Intent(ctx, OrbStudioActivity::class.java))
                },
                Entry(R.drawable.ic_star_outline, R.string.personality_title, R.string.personality_sub, { settings.assistantName }) {
                    startActivity(Intent(ctx, PersonalityActivity::class.java))
                },
                Entry(R.drawable.ic_memory, R.string.model_hub_title, R.string.model_hub_sub, {
                    "${com.jarvis.assistant.PROVIDERS.size} providers"
                }) {
                    startActivity(Intent(ctx, OnlineModelHubActivity::class.java))
                },
                Entry(R.drawable.ic_offline, R.string.local_model_hub_title, R.string.local_model_hub_sub, {
                    "${com.jarvis.assistant.runtime.LocalModelCatalog.ALL_MODELS.size} models"
                }) {
                    startActivity(Intent(ctx, LocalModelHubActivity::class.java))
                },
                Entry(R.drawable.ic_bolt, R.string.runtime_manager_title, R.string.runtime_manager_sub, {
                    val srv = com.jarvis.assistant.runtime.LocalAgentServer.get(ctx)
                    if (srv.isRunning) ":${srv.port}" else "Setup"
                }) {
                    startActivity(Intent(ctx, RuntimeManagerActivity::class.java))
                },
                Entry(R.drawable.ic_memory, R.string.cat_models, R.string.cat_models_sub, { settings.primary()?.name }) {
                    (activity as? MainActivity)?.goTo(R.id.nav_models)
                },
                Entry(R.drawable.ic_apps, R.string.connector_hub_title, R.string.connector_hub_sub, {
                    val conn = com.jarvis.assistant.connectors.ConnectorAccountStore(ctx).connectedConnectorIds().size
                    val skills = com.jarvis.assistant.skills.SkillStore(ctx).installedEnabled().size
                    if (conn > 0) "$conn conn · $skills skills" else "$skills active"
                }) {
                    startActivity(Intent(ctx, SkillsStoreActivity::class.java))
                },
                Entry(R.drawable.ic_search, R.string.file_intel_title, R.string.file_intel_sub) {
                    startActivity(Intent(ctx, FileIntelligenceActivity::class.java))
                },
                Entry(R.drawable.ic_search, R.string.search_hub_title, R.string.search_hub_sub, {
                    if (com.jarvis.assistant.ai.Connectivity.isOnline(ctx)) "Online" else "Offline"
                }) {
                    startActivity(Intent(ctx, SearchHubActivity::class.java))
                },
                Entry(R.drawable.ic_search, R.string.browser_intel_title, R.string.browser_intel_sub) {
                    startActivity(Intent(ctx, BrowserAssistantActivity::class.java))
                },
                Entry(R.drawable.ic_offline, R.string.offline_center, R.string.offline_intro, { settings.aiMode.name }) {
                    startActivity(Intent(ctx, OfflineActivity::class.java))
                },
                Entry(R.drawable.ic_bolt, R.string.cmd_brain_title, R.string.cmd_brain_sub, {
                    val brain = com.jarvis.assistant.brain.CommandBrain.get(ctx)
                    "${brain.preloadCount} hot · ${brain.activeAliasCount()} alias"
                }) {
                    startActivity(Intent(ctx, CommandBrainActivity::class.java))
                },
                Entry(R.drawable.ic_history, R.string.cmd_history_title, R.string.cmd_history_sub) {
                    startActivity(Intent(ctx, CommandHistoryActivity::class.java))
                },
                Entry(R.drawable.ic_voice, R.string.cat_voice, R.string.cat_voice_sub, { "Studio" }) {
                    startActivity(Intent(ctx, VoiceStudioActivity::class.java))
                },
                Entry(R.drawable.ic_voice, R.string.custom_voice_api_title, R.string.custom_voice_api_sub, {
                    "${com.jarvis.assistant.voice.VoiceProviderManager.get(ctx).allProfiles().size} prof"
                }) {
                    startActivity(Intent(ctx, CustomVoiceApiActivity::class.java))
                },
                Entry(R.drawable.ic_wave, R.string.cat_wake, R.string.cat_wake_sub, { if (settings.wakeWordEnabled) "ON" else "OFF" }) {
                    openCategory(SettingsCategoryActivity.CAT_WAKE)
                },
            ),
            "Device Control & Automation" to listOf(
                Entry(R.drawable.ic_voice, R.string.call_assistant_title, R.string.call_assistant_sub, {
                    val cp = com.jarvis.assistant.call.CallPreferences(ctx)
                    if (cp.enabled) cp.mode.shortLabel else "Off"
                }) {
                    startActivity(Intent(ctx, CallAssistantActivity::class.java))
                },
                Entry(R.drawable.ic_touch, R.string.cursor_studio_title, R.string.cursor_studio_sub, {
                    val cfg = com.jarvis.assistant.cursor.CursorStore(ctx).load()
                    if (cfg.masterEnabled) cfg.style.displayName else "OFF"
                }) {
                    startActivity(Intent(ctx, CursorStudioActivity::class.java))
                },
                Entry(R.drawable.ic_touch, R.string.multi_cursor_monitor_title, R.string.multi_cursor_monitor_sub, {
                    val active = com.jarvis.assistant.tasks.TaskOrchestrator.activeCursorDescriptors().size
                    if (active > 0) "$active active" else "Idle"
                }) {
                    startActivity(Intent(ctx, MultiCursorMonitorActivity::class.java))
                },
                Entry(R.drawable.ic_settings, R.string.cursor_settings_title, R.string.cursor_settings_sub, { "A–K" }) {
                    startActivity(Intent(ctx, CursorSettingsActivity::class.java))
                },
                Entry(R.drawable.ic_bolt, R.string.cursor_lab_title, R.string.cursor_lab_sub) {
                    startActivity(Intent(ctx, CursorTestingLabActivity::class.java))
                },
                Entry(R.drawable.ic_play, R.string.cursor_recording_title, R.string.cursor_recording_sub) {
                    startActivity(Intent(ctx, CursorRecordingReplayActivity::class.java))
                },
                Entry(R.drawable.ic_history, R.string.cursor_history_title, R.string.cursor_history_sub) {
                    startActivity(Intent(ctx, CursorTaskHistoryActivity::class.java))
                },
                Entry(R.drawable.ic_bolt, R.string.task_orchestrator_title, R.string.task_orchestrator_sub, {
                    val total = com.jarvis.assistant.tasks.TaskOrchestrator.snapshot().size
                    if (total > 0) "$total tasks" else "Ready"
                }) {
                    startActivity(Intent(ctx, TaskOrchestratorActivity::class.java))
                },
                Entry(R.drawable.ic_search, R.string.screen_intel_title, R.string.screen_intel_sub) {
                    startActivity(Intent(ctx, ScreenIntelActivity::class.java))
                },
                Entry(R.drawable.ic_touch, R.string.cat_automation, R.string.cat_automation_sub, {
                    if (Setup.isDone(ctx, Setup.Item.PHONE_CONTROL)) "Active" else "Off"
                }) { openCategory(SettingsCategoryActivity.CAT_AUTOMATION) },
                Entry(R.drawable.ic_bolt, R.string.routines, R.string.cat_automation_sub) {
                    startActivity(Intent(ctx, RoutinesActivity::class.java))
                },
                Entry(R.drawable.ic_apps, R.string.app_manager_title, R.string.app_manager_sub) {
                    startActivity(Intent(ctx, AppManagerActivity::class.java))
                },
                Entry(R.drawable.ic_battery, R.string.device_intel_title, R.string.device_intel_sub) {
                    startActivity(Intent(ctx, DeviceIntelligenceActivity::class.java))
                },
                Entry(R.drawable.ic_bolt, R.string.cat_bubble, R.string.cat_bubble_sub, { if (settings.showBubble) "ON" else "OFF" }) {
                    openCategory(SettingsCategoryActivity.CAT_BUBBLE)
                },
                Entry(R.drawable.ic_play, R.string.cat_island, R.string.cat_island_sub, { if (settings.showIsland) "ON" else "OFF" }) {
                    openCategory(SettingsCategoryActivity.CAT_ISLAND)
                },
            ),
            "Developer & Data" to listOf(
                Entry(R.drawable.ic_bolt, R.string.agent_console_title, R.string.agent_console_sub, { "Allowlist" }) {
                    startActivity(Intent(ctx, AgentTaskConsoleActivity::class.java))
                },
                Entry(R.drawable.ic_bolt, R.string.dev_mode_title, R.string.dev_mode_sub) {
                    startActivity(Intent(ctx, DeveloperWorkspaceActivity::class.java))
                },
                Entry(R.drawable.ic_history, R.string.cat_memory, R.string.cat_memory_sub, {
                    if (settings.shareMemoryWithCloud) "Cloud shared" else "Local only"
                }) { openCategory(SettingsCategoryActivity.CAT_MEMORY) },
                Entry(R.drawable.ic_settings, R.string.notif_center_title, R.string.notif_center_sub, {
                    val unread = com.jarvis.assistant.notifications.NotificationLog.unreadCount(ctx)
                    if (unread > 0) "$unread new" else null
                }) { startActivity(Intent(ctx, NotificationCenterActivity::class.java)) },
                Entry(R.drawable.ic_settings, R.string.cat_notifications, R.string.cat_notifications_sub) {
                    openCategory(SettingsCategoryActivity.CAT_NOTIFICATIONS)
                },
                Entry(R.drawable.ic_shield, R.string.cat_security, R.string.cat_security_sub, {
                    "${settings.savedKeyCount()} key(s)"
                }) { startActivity(Intent(ctx, SecurityActivity::class.java)) },
            ),
            "System" to listOf(
                Entry(R.drawable.ic_battery, R.string.perf_center_title, R.string.perf_center_sub, {
                    com.jarvis.assistant.cursor.CursorStore(ctx).performanceMode.label
                }) { startActivity(Intent(ctx, PerformanceCenterActivity::class.java)) },
                Entry(R.drawable.ic_battery, R.string.cat_performance, R.string.cat_performance_sub, {
                    if (settings.lowPowerMode) "Low power" else "Standard"
                }) { openCategory(SettingsCategoryActivity.CAT_PERFORMANCE) },
                Entry(R.drawable.ic_star_outline, R.string.cat_appearance, R.string.cat_appearance_sub, {
                    settings.themeMode.replaceFirstChar(Char::uppercase)
                }) { openCategory(SettingsCategoryActivity.CAT_APPEARANCE) },
                Entry(R.drawable.ic_bolt, R.string.updates_title, R.string.updates_entry_sub, {
                    val cached = com.jarvis.assistant.update.UpdatePrefs(ctx).cachedLatestTag
                    if (cached.isNotBlank()) cached else "Check"
                }) { startActivity(Intent(ctx, UpdateActivity::class.java)) },
                Entry(R.drawable.ic_settings, R.string.storage_manage_title, R.string.storage_manage_sub) {
                    startActivity(Intent(ctx, StorageDownloadsActivity::class.java))
                },
                Entry(R.drawable.ic_shield, R.string.legal_privacy_title, R.string.legal_privacy_sub) {
                    startActivity(LegalInfoActivity.intent(ctx, LegalInfoActivity.SECTION_PRIVACY))
                },
                Entry(R.drawable.ic_home, R.string.cat_about, R.string.cat_about_sub, {
                    val (vName, _) = com.jarvis.assistant.update.GitHubReleaseChecker.installedVersion(ctx)
                    "v$vName"
                }) {
                    openCategory(SettingsCategoryActivity.CAT_ABOUT)
                },
            ),
        )

        val display = ResourcesCompat.getFont(ctx, R.font.space_grotesk)
        val mono = ResourcesCompat.getFont(ctx, R.font.jetbrains_mono)

        groups.forEach { (sectionTitle, entries) ->
            container.addView(TextView(ctx).apply {
                text = sectionTitle.uppercase()
                typeface = display
                textSize = 11f
                letterSpacing = 0.12f
                setTextColor(ctx.color(R.color.text_dim))
                setPadding(dp(4), dp(14), dp(4), dp(8))
            })

            val card = MaterialCardView(ctx).apply {
                setCardBackgroundColor(ctx.color(R.color.surface))
                strokeColor = ctx.color(R.color.stroke)
                strokeWidth = dp(1)
                radius = dp(16).toFloat()
            }
            val groupBody = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            entries.forEachIndexed { idx, entry ->
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(64)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { entry.onClick() }
                }
                row.addView(ImageView(ctx).apply {
                    setImageResource(entry.icon)
                    imageTintList = ColorStateList.valueOf(ctx.color(R.color.accent_silver))
                    setBackgroundResource(R.drawable.bg_icon_circle)
                    setPadding(dp(9), dp(9), dp(9), dp(9))
                    layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
                    contentDescription = getString(entry.title)
                })
                val textCol = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12); marginEnd = dp(8) }
                }
                textCol.addView(TextView(ctx).apply {
                    text = getString(entry.title)
                    typeface = display
                    textSize = 14f
                    setTextColor(ctx.color(R.color.text))
                })
                textCol.addView(TextView(ctx).apply {
                    text = getString(entry.subtitle)
                    textSize = 12f
                    setTextColor(ctx.color(R.color.text_dim))
                })
                row.addView(textCol)
                entry.meta()?.takeIf { it.isNotBlank() }?.let { badge ->
                    row.addView(TextView(ctx).apply {
                        text = badge
                        typeface = mono
                        textSize = 10f
                        setTextColor(ctx.color(R.color.accent_silver))
                        setPadding(0, 0, dp(4), 0)
                    })
                }
                row.addView(ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron)
                    imageTintList = ColorStateList.valueOf(ctx.color(R.color.text_dim))
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
                groupBody.addView(row)
                if (idx < entries.lastIndex) {
                    groupBody.addView(View(ctx).apply {
                        setBackgroundColor(ctx.color(R.color.stroke))
                        layoutParams = LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(64) }
                    })
                }
            }
            card.addView(groupBody)
            container.addView(card)
        }
    }

    private fun openCategory(cat: String) {
        startActivity(SettingsCategoryActivity.intent(requireContext(), cat))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
