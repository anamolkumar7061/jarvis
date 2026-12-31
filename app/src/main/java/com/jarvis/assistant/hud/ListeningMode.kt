package com.jarvis.assistant.hud

/**
 * Three power- and privacy-aware listening modes controlling microphone activation.
 */
enum class ListeningMode(
    val id: String,
    val label: String,
    val shortDescription: String,
    val idleMicActive: Boolean,
    val batteryPolicy: String,
) {
    ON(
        id = "on",
        label = "ON",
        shortDescription = "Always listening for wake phrase with battery-aware throttling.",
        idleMicActive = true,
        batteryPolicy = "Throttles polling under 20% battery or Battery Saver.",
    ),
    QUIET(
        id = "quiet",
        label = "QUIET",
        shortDescription = "Audio/voice-activity gated listening — wakes only on sustained voice.",
        idleMicActive = true,
        batteryPolicy = "Skips STT recognition during silence to reduce CPU and drain.",
    ),
    SHAKE(
        id = "shake",
        label = "SHAKE",
        shortDescription = "Double-shake accelerometer wake with zero mic while idle.",
        idleMicActive = false,
        batteryPolicy = "Zero microphone use at rest; 8s follow-up window after wake.",
    );

    companion object {
        const val SHAKE_FOLLOW_UP_WINDOW_MS = 8_000L

        fun fromId(id: String?): ListeningMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) }
                ?: SHAKE
    }
}
