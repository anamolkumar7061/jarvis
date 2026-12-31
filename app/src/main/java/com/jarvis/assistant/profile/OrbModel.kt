package com.jarvis.assistant.profile

/** The five original orb drawing styles the user can pick from. */
enum class OrbStyle { GLOW, RINGS, WAVEFORM, PARTICLES, ARC }

/** The states the orb can show. SPEAKING is separate from WORKING so voice movement is distinct. */
enum class OrbState { OFF, IDLE, LISTENING, THINKING, WORKING, SPEAKING }

/**
 * Everything that controls how the orb looks and moves. Stored per assistant profile, so switching
 * profiles switches the orb too. Pure data: no Android types, fully unit-testable.
 */
data class OrbConfig(
    val style: OrbStyle = OrbStyle.GLOW,
    val colorArgb: Int = DEFAULT_COLOR,
    val sizeDp: Int = 180,
    /** 0 = no halo, 1 = full halo. */
    val glow: Float = 0.7f,
    /** 0.4 = slow, 2.0 = fast. */
    val speed: Float = 1.0f,
    /** Optional per-state style override; falls back to [style]. */
    val stateStyles: Map<OrbState, OrbStyle> = DEFAULT_STATE_STYLES,
) {
    fun styleFor(state: OrbState): OrbStyle = stateStyles[state] ?: style

    fun sanitized(): OrbConfig = copy(
        sizeDp = sizeDp.coerceIn(96, 280),
        glow = glow.coerceIn(0f, 1f),
        speed = speed.coerceIn(0.4f, 2f),
        stateStyles = stateStyles.filterKeys { it != OrbState.OFF },
    )

    /** Low-battery mode: fewer moving elements and a softer glow, driven by [OrbRenderer]. */
    fun lightMode(): OrbConfig = sanitized().copy(glow = glow * 0.45f, speed = speed * 0.55f)

    companion object {
        const val DEFAULT_COLOR = 0xFF64D8FF.toInt()
        /** Original, abstract palette; no film or brand colours. */
        val COLORS = listOf(
            0xFF64D8FF.toInt(), // cyan
            0xFFF2B45C.toInt(), // amber
            0xFF74E3A6.toInt(), // mint
            0xFFC59BFF.toInt(), // violet
            0xFFF47C91.toInt(), // coral
        )

        val DEFAULT_STATE_STYLES: Map<OrbState, OrbStyle> = mapOf(
            OrbState.LISTENING to OrbStyle.RINGS,
            OrbState.THINKING to OrbStyle.ARC,
            OrbState.WORKING to OrbStyle.PARTICLES,
            OrbState.SPEAKING to OrbStyle.WAVEFORM,
        )

        val DEFAULT = OrbConfig()
        val RESET_STATE_STYLES = DEFAULT_STATE_STYLES
    }
}
