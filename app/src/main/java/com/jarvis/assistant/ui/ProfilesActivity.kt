package com.jarvis.assistant.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.setPadding
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.jarvis.assistant.CLOUD_VOICES
import com.jarvis.assistant.R
import com.jarvis.assistant.Settings
import com.jarvis.assistant.databinding.ActivityProfilesBinding
import com.jarvis.assistant.profile.AssistantProfile
import com.jarvis.assistant.profile.OrbConfig
import com.jarvis.assistant.profile.OrbStyle
import com.jarvis.assistant.profile.ProfileStore
import com.jarvis.assistant.profile.WakePieces
import com.jarvis.assistant.service.JarvisService

/** Create, edit, copy, delete and switch assistant profiles and their groups. */
class ProfilesActivity : AppCompatActivity() {

    private lateinit var ui: ActivityProfilesBinding
    private lateinit var settings: Settings
    private var shownGroup: String? = null // null = all

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityProfilesBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ui.root.padForSystemBars()
        settings = Settings(this)
        ui.profilesBack.setOnClickListener { finish() }
        ui.addProfileButton.setOnClickListener { editProfile(null) }
        ui.addGroupButton.setOnClickListener { addGroup() }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val data = settings.profileData
        ui.groupChips.removeAllViews()
        ui.groupChips.addChoice(getString(R.string.all), "all")
        data.groups.forEach { g -> ui.groupChips.addChoice(g.name, g.id) }
        val selected = shownGroup?.takeIf { id -> data.groups.any { it.id == id } } ?: "all"
        ui.groupChips.select(selected)
        ui.groupChips.setOnCheckedStateChangeListener { _, _ ->
            shownGroup = ui.groupChips.selectedTag?.takeUnless { it == "all" }
            renderList()
        }
        renderList()
    }

    private fun renderList() {
        val data = settings.profileData
        ui.profileList.removeAllViews()
        val shown = data.profiles.filter { shownGroup == null || it.groupId == shownGroup }
        if (shown.isEmpty()) {
            ui.profileList.addView(TextView(this).apply {
                text = getString(R.string.profiles_intro)
                setTextColor(color(R.color.text_dim))
                textSize = 14f
                setPadding(0, 12, 0, 12)
            })
            return
        }
        shown.forEach { profile ->
            val active = profile.id == data.activeId
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 14, 0, 14)
            }
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val dot = View(this).apply {
                val size = (14 * resources.displayMetrics.density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = 12 }
                setBackgroundColor(profile.colorArgb)
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(profile.colorArgb)
                }
            }
            val title = TextView(this).apply {
                text = profile.name + if (active) "  ·  ${getString(R.string.active)}" else ""
                textSize = 16f
                setTextColor(color(if (active) R.color.text else R.color.text))
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            head.addView(dot)
            head.addView(title)
            row.addView(head)

            val meta = TextView(this).apply {
                text = "${profile.wakeWord}  ·  ${ProfileStore.TONES.firstOrNull { it.first == profile.tone }?.second ?: profile.tone}  ·  " +
                    "${data.groups.firstOrNull { it.id == profile.groupId }?.name ?: profile.groupId}  ·  ${profile.orb.style.name}"
                textSize = 12f
                setTextColor(color(R.color.text_dim))
                setPadding(0, 4, 0, 10)
            }
            row.addView(meta)

            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun action(label: String, click: () -> Unit) {
                actions.addView(TextView(this).apply {
                    text = label
                    textSize = 13f
                    setTextColor(color(if (label == getString(R.string.select)) R.color.accent else R.color.text_dim))
                    setPadding(0, 8, 32, 8)
                    setOnClickListener { click() }
                })
            }
            if (!active) action(getString(R.string.select)) { select(profile) }
            action(getString(R.string.edit)) { editProfile(profile) }
            action(getString(R.string.copy)) { copyProfile(profile) }
            action(getString(R.string.delete)) { deleteProfile(profile) }
            row.addView(actions)
            ui.profileList.addView(row)
        }
    }

    /** Makes the profile active: wake word, voice and orb follow it immediately. */
    fun select(profile: AssistantProfile) {
        applyProfile(this, settings, profile)
        renderList()
        Toast.makeText(this, getString(R.string.active).plus(": ${profile.name}"), Toast.LENGTH_SHORT).show()
    }

    private fun addGroup() {
        val field = EditText(this).apply {
            hint = getString(R.string.group_name)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        AlertDialog.Builder(this).setTitle(R.string.add_group).setView(field)
            .setPositiveButton(R.string.save, null).setNegativeButton(R.string.cancel, null).show()
            .getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { dialog ->
                val name = ProfileStore.sanitizeName(field.text.toString())
                val data = settings.profileData
                val id = ProfileStore.sanitizeId(name, data.groups.map { it.id })
                if (name.isEmpty()) { field.error = getString(R.string.group_name); return@setOnClickListener }
                if (data.groups.any { it.name.equals(name, true) }) {
                    Toast.makeText(this, getString(R.string.group_exists), Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                settings.saveProfileData(data.copy(groups = data.groups + com.jarvis.assistant.profile.ProfileGroup(id, name)))
                shownGroup = id
                (dialog as AlertDialog).dismiss()
                render()
            }
    }

    private fun copyProfile(source: AssistantProfile) {
        val data = settings.profileData
        val name = ProfileStore.sanitizeName("${source.name} Copy").take(32)
        val id = ProfileStore.sanitizeId(name, data.profiles.map { it.id })
        val wake = source.wakeWord
        val copy = source.copy(
            id = id, name = name, wakeWord = if (WakePieces.check(this, wake).ok) wake else "Hey Jarvis",
            builtIn = false,
        )
        settings.saveProfileData(data.copy(profiles = data.profiles + copy))
        renderList()
    }

    private fun deleteProfile(profile: AssistantProfile) {
        val data = settings.profileData
        if (data.profiles.size <= 1) {
            Toast.makeText(this, getString(R.string.profile_delete_last), Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete) + " ${profile.name}?")
            .setPositiveButton(R.string.delete) { _, _ ->
                val next = settings.profileData
                val remaining = next.profiles.filter { it.id != profile.id }
                val active = if (next.activeId == profile.id) remaining.first().id else next.activeId
                settings.saveProfileData(next.copy(profiles = remaining, activeId = active))
                if (active != next.activeId) JarvisService.start(this, JarvisService.ACTION_WAKE_SETTINGS)
                render()
            }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun editProfile(existing: AssistantProfile?) {
        val data = settings.profileData
        val ctx = this
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 8, 20, 4)
        }
        val name = EditText(this).apply {
            hint = getString(R.string.profile_name)
            setText(existing?.name.orEmpty())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val wake = EditText(this).apply {
            hint = "Hey Nova"
            setText(existing?.wakeWord ?: "Hey Jarvis")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val wakeError = TextView(this).apply {
            textSize = 12f
            setTextColor(color(R.color.danger))
            visibility = View.GONE
        }
        val toneChips = com.google.android.material.chip.ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        ProfileStore.TONES.forEach { (key, label) -> toneChips.addChoice(label, key) }
        toneChips.select(existing?.tone ?: "calm")

        val voiceChips = com.google.android.material.chip.ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        voiceChips.addChoice("Piper Hindi", "piper")
        voiceChips.addChoice("Kokoro English", "kokoro")
        voiceChips.addChoice("Android", "system")
        CLOUD_VOICES.forEach { voiceChips.addChoice(it.name, it.id) }
        voiceChips.select(existing?.voiceEngine ?: "piper")

        val styleChips = com.google.android.material.chip.ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        OrbStyle.entries.forEach { s -> styleChips.addChoice(prettyStyle(s), s.name) }
        styleChips.select((existing?.orb?.style ?: OrbStyle.GLOW).name)

        val colorChips = com.google.android.material.chip.ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        OrbConfig.COLORS.forEachIndexed { i, c -> colorChips.addColorChip(i.toString(), c) }
        val initialColor = existing?.colorArgb ?: OrbConfig.DEFAULT_COLOR
        val colorIdx = OrbConfig.COLORS.indexOf(initialColor).takeIf { it >= 0 } ?: 0
        colorChips.select(colorIdx.toString())

        val groupChips = com.google.android.material.chip.ChipGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        data.groups.forEach { g -> groupChips.addChoice(g.name, g.id) }
        groupChips.select(existing?.groupId ?: data.groups.first().id)

        listOf(name, wake, wakeError, toneChips, label(getString(R.string.voice)), voiceChips,
            label(getString(R.string.orb_style_label)), styleChips, label("Orb colour"), colorChips,
            label(getString(R.string.group_label)), groupChips).forEach { form.addView(it, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) getString(R.string.add_profile) else getString(R.string.edit) + " ${existing.name}")
            .setView(form)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null).show()

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val cleanName = ProfileStore.sanitizeName(name.text.toString())
            if (cleanName.isEmpty()) { name.error = getString(R.string.profile_name_required); return@setOnClickListener }
            val phrase = com.jarvis.assistant.profile.WakeWordCheck.normalize(wake.text.toString())
            val check = if (phrase.isEmpty()) com.jarvis.assistant.profile.WakeWordResult(true)
                else WakePieces.check(ctx, phrase)
            if (!check.ok) {
                wakeError.text = check.reason ?: getString(R.string.wake_unsupported)
                wakeError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            val style = runCatching { OrbStyle.valueOf(styleChips.selectedTag ?: "GLOW") }.getOrDefault(OrbStyle.GLOW)
            val colorIndex = colorChips.selectedTag?.toIntOrNull() ?: 0
            val color = OrbConfig.COLORS.getOrElse(colorIndex) { OrbConfig.DEFAULT_COLOR }
            val orb = (existing?.orb ?: OrbConfig.DEFAULT).copy(style = style, colorArgb = color).sanitized()
            val engine = voiceChips.selectedTag ?: "piper"
            val current = settings.profileData
            val id = existing?.id ?: ProfileStore.sanitizeId(cleanName, current.profiles.map { it.id })
            val profile = AssistantProfile(
                id = id, name = cleanName,
                wakeWord = phrase.ifEmpty { ProfileStore.JARVIS.wakeWord },
                voiceEngine = engine,
                voiceId = if (engine == "piper") settings.piperVoiceId else "",
                tone = toneChips.selectedTag ?: "calm",
                colorArgb = color, orb = orb,
                groupId = groupChips.selectedTag ?: ProfileStore.DEFAULT_GROUP,
                builtIn = existing?.builtIn ?: false,
            )
            val list = if (existing == null) current.profiles + profile
                else current.profiles.map { if (it.id == existing.id) profile else it }
            settings.saveProfileData(current.copy(profiles = list))
            if (id == settings.profileData.activeId) applyProfile(ctx, settings, profile)
            dialog.dismiss()
            render()
        }
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(color(R.color.text_dim))
        setPadding(0, 14, 0, 4)
    }

    private fun prettyStyle(s: OrbStyle) = when (s) {
        OrbStyle.GLOW -> "Glow orb"
        OrbStyle.RINGS -> "Rings"
        OrbStyle.WAVEFORM -> "Waveform"
        OrbStyle.PARTICLES -> "Particles"
        OrbStyle.ARC -> "Arc reactor"
    }

    private fun ChipGroup.addColorChip(tag: String, argb: Int) {
        addView(Chip(context).apply {
            text = "●"
            textSize = 20f
            setTextColor(Color.argb(255, Color.red(argb), Color.green(argb), Color.blue(argb)))
            this.tag = tag
            id = View.generateViewId()
            isCheckable = true
            isCheckedIconVisible = false
        })
    }

    companion object {
        /** Applies a profile's wake word and voice to the running app. */
        fun applyProfile(context: Context, settings: Settings, profile: AssistantProfile) {
            settings.saveProfileData(settings.profileData.copy(activeId = profile.id))
            settings.voiceEngine = profile.voiceEngine
            if (profile.voiceEngine == "piper" && profile.voiceId.isNotBlank()) settings.piperVoiceId = profile.voiceId
            if (JarvisService.running) {
                runCatching { context.startService(Intent(context, JarvisService::class.java).setAction(JarvisService.ACTION_WAKE_SETTINGS)) }
            }
        }
    }
}
