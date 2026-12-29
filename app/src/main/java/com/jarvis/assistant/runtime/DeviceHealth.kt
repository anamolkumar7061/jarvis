package com.jarvis.assistant.runtime

/**
 * Short, spoken heads-ups about the phone itself: a low battery that isn't charging, and an on-device model that is
 * too heavy for this phone's RAM. Pure logic (thresholds, throttling and wording), unit-tested on the JVM; the
 * service supplies the battery and memory readings.
 */
object DeviceHealth {
    /** At or below this percentage, and not charging, Jarvis mentions the battery when woken. */
    const val LOW_BATTERY_PERCENT = 15

    /** At or below this percentage the wording is urgent. */
    const val CRITICAL_BATTERY_PERCENT = 5

    /** Do not repeat the battery heads-up for the same charge level more often than this. */
    const val BATTERY_WARN_INTERVAL_MS = 10 * 60 * 1000L

    /** Drop of at least this many percent since the last warning is worth mentioning again right away. */
    const val BATTERY_REWARN_DROP = 5

    /** Remind about a too-heavy offline model at most once a day. */
    const val RAM_NOTICE_INTERVAL_MS = 24 * 60 * 60 * 1000L

    /**
     * The battery heads-up to say now, or null when the battery is fine, charging, or was already mentioned recently.
     * [lastWarnLevel] is -1 and [lastWarnAt] is 0 when nothing has been said yet.
     */
    fun batteryWarning(
        level: Int,
        charging: Boolean,
        lastWarnLevel: Int,
        lastWarnAt: Long,
        now: Long,
        intervalMs: Long = BATTERY_WARN_INTERVAL_MS,
        language: String = "en",
    ): String? {
        if (charging || level < 0 || level > LOW_BATTERY_PERCENT) return null
        val elapsed = if (lastWarnAt in 1..now) now - lastWarnAt else Long.MAX_VALUE
        val droppedALot = lastWarnLevel < 0 || (lastWarnLevel - level) >= BATTERY_REWARN_DROP
        if (elapsed < intervalMs && !droppedALot) return null
        val critical = level <= CRITICAL_BATTERY_PERCENT
        return if (language == "hi") {
            if (critical) "बैटरी बहुत कम है, $level प्रतिशत। कृपया तुरंत चार्जर लगाएँ।"
            else "बैटरी कम है, $level प्रतिशत। कृपया चार्जर लगाएँ।"
        } else {
            if (critical) "Battery is critically low at $level percent. Connect the charger now."
            else "Battery is low at $level percent. Please connect the charger."
        }
    }

    /**
     * A heads-up when [model] needs more memory than this phone has. Null when the model fits, the RAM is unknown,
     * or the same advice was given within [intervalMs]. When the smaller model still fits, it is suggested by name.
     */
    fun ramNotice(
        model: OfflineModel,
        totalRamBytes: Long,
        lowRamDevice: Boolean,
        lastNoticeAt: Long,
        now: Long,
        intervalMs: Long = RAM_NOTICE_INTERVAL_MS,
        language: String = "en",
    ): String? {
        if (!lowRamDevice && OfflineModels.fits(model, totalRamBytes, lowRamDevice)) return null
        if (lastNoticeAt in 1..now && now - lastNoticeAt < intervalMs) return null
        val ram = OfflineModels.formatRam(totalRamBytes)
        val better = OfflineModels.recommended(totalRamBytes, lowRamDevice)
        val suggestOther = better.id != model.id && OfflineModels.fits(better, totalRamBytes, lowRamDevice)
        return if (language == "hi") {
            if (suggestOther) "इस फ़ोन में $ram RAM है, जो ${model.name} के लिए कम है। सेटिंग्स में ${better.name} चुनें।"
            else "इस फ़ोन में $ram RAM है, जो ${model.name} के लिए कम पड़ सकती है। जवाब थोड़ा धीमा हो सकता है।"
        } else {
            if (suggestOther) "This phone has $ram RAM, which is tight for ${model.name}. Pick ${better.name} in Settings."
            else "This phone has $ram RAM, which may be tight for ${model.name}. Replies on the phone may be slow."
        }
    }
}
