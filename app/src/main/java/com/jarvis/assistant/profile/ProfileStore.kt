package com.jarvis.assistant.profile

import java.net.URLDecoder
import java.net.URLEncoder

/** One assistant identity: name, wake word, voice, speaking style, colour and orb appearance. */
data class AssistantProfile(
    val id: String,
    val name: String,
    val wakeWord: String,
    val voiceEngine: String,
    val voiceId: String,
    val tone: String,
    val colorArgb: Int,
    val orb: OrbConfig,
    val groupId: String = ProfileStore.DEFAULT_GROUP,
    val builtIn: Boolean = false,
) {
    fun withOrb(next: OrbConfig) = copy(orb = next.sanitized())
}

/** A group such as "Work" or "Home". Profiles can be filtered by group in the UI. */
data class ProfileGroup(val id: String, val name: String)

/** The whole profile database, kept in SharedPreferences as a small escaped text document. */
data class ProfileData(
    val profiles: List<AssistantProfile>,
    val groups: List<ProfileGroup>,
    val activeId: String,
)

/**
 * Pure-Kotlin codec and defaults for assistant profiles. No Android types, so every rule is
 * unit-testable on the JVM. The text format is line-based and percent-encodes all user text,
 * which keeps names, Hinglish and punctuation safe without new dependencies.
 */
object ProfileStore {
    const val DEFAULT_GROUP = "work"
    val DEFAULT_GROUPS = listOf(ProfileGroup("work", "Work"), ProfileGroup("home", "Home"))

    val TONES = listOf(
        "calm" to "Calm and precise",
        "warm" to "Warm and friendly",
        "brief" to "Brief and direct",
        "formal" to "Formal and composed",
    )

    val JARVIS = AssistantProfile(
        id = "jarvis", name = "Jarvis", wakeWord = "Hey Jarvis",
        voiceEngine = "piper", voiceId = "priyamvada", tone = "calm",
        colorArgb = OrbConfig.DEFAULT_COLOR, orb = OrbConfig.DEFAULT,
        groupId = DEFAULT_GROUP, builtIn = true,
    )

    val ULTRON = AssistantProfile(
        id = "ultron", name = "Ultron", wakeWord = "Hey Ultron",
        voiceEngine = "piper", voiceId = "rohan", tone = "formal",
        colorArgb = 0xFFF2B45C.toInt(),
        orb = OrbConfig(style = OrbStyle.RINGS, colorArgb = 0xFFF2B45C.toInt(), glow = 0.8f),
        groupId = DEFAULT_GROUP, builtIn = true,
    )

    fun defaults(): List<AssistantProfile> = listOf(JARVIS, ULTRON)

    fun defaultData(): ProfileData = ProfileData(defaults(), DEFAULT_GROUPS, JARVIS.id)

    fun sanitizeName(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(32)

    fun sanitizeId(name: String, existing: Collection<String>): String {
        val base = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24).ifEmpty { "assistant" }
        var id = base
        var n = 2
        while (existing.contains(id)) { id = "$base-$n"; n++ }
        return id
    }

    fun encode(data: ProfileData): String = buildString {
        append("V1\n")
        append("A|").append(enc(data.activeId)).append('\n')
        for (g in data.groups) append("G|").append(enc(g.id)).append('|').append(enc(g.name)).append('\n')
        for (p in data.profiles) {
            append("P|")
            listOf(
                enc(p.id), enc(p.name), enc(p.wakeWord), enc(p.voiceEngine), enc(p.voiceId),
                enc(p.tone), "%08X".format(p.colorArgb), p.orb.style.name,
                p.orb.sizeDp.toString(), p.orb.glow.toString(), p.orb.speed.toString(),
                enc(p.groupId), if (p.builtIn) "1" else "0",
                p.orb.stateStyles.entries.sortedBy { it.key.name }
                    .joinToString(",") { "${it.key.name}:${it.value.name}" },
            ).forEach { append(it).append('|') }
            append('\n')
        }
    }

    fun decode(text: String): ProfileData {
        val lines = text.lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.firstOrNull() != "V1") return defaultData()
        var active = JARVIS.id
        val groups = mutableListOf<ProfileGroup>()
        val profiles = mutableListOf<AssistantProfile>()
        for (line in lines.drop(1)) {
            val f = line.split('|')
            when (f[0]) {
                "A" -> if (f.size > 1) active = dec(f[1])
                "G" -> if (f.size > 2) groups += ProfileGroup(dec(f[1]), dec(f[2]))
                "P" -> if (f.size >= 15) {
                    runCatching {
                        val color = f[7].toLong(16).toInt()
                        val styles = f[14].split(',').filter { it.isNotBlank() }.mapNotNull { pair ->
                            val (s, v) = pair.split(':', limit = 2)
                            runCatching { OrbState.valueOf(s) to OrbStyle.valueOf(v) }.getOrNull()
                        }.toMap()
                        val orb = OrbConfig(
                            style = OrbStyle.valueOf(f[8]),
                            colorArgb = color,
                            sizeDp = f[9].toInt(),
                            glow = f[10].toFloat(),
                            speed = f[11].toFloat(),
                            stateStyles = styles.ifEmpty { OrbConfig.DEFAULT_STATE_STYLES },
                        ).sanitized()
                        profiles += AssistantProfile(
                            id = dec(f[1]), name = dec(f[2]), wakeWord = dec(f[3]),
                            voiceEngine = dec(f[4]), voiceId = dec(f[5]), tone = dec(f[6]),
                            colorArgb = color, orb = orb,
                            groupId = dec(f[12]), builtIn = f[13] == "1",
                        )
                    }
                }
            }
        }
        if (profiles.isEmpty()) return defaultData()
        val cleanGroups = groups.ifEmpty { DEFAULT_GROUPS }
        val activeId = profiles.firstOrNull { it.id == active }?.id ?: profiles.first().id
        return ProfileData(profiles, cleanGroups, activeId)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
}
