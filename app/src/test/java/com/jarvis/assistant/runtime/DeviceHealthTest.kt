package com.jarvis.assistant.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceHealthTest {
    @Test
    fun batteryWarningOnlyWhenLowAndUnplugged() {
        val warn = DeviceHealth.batteryWarning(12, charging = false, lastWarnLevel = -1, lastWarnAt = 0, now = 1_000, language = "en")
        assertEquals("Battery is low at 12 percent. Please connect the charger.", warn)
        assertNull(DeviceHealth.batteryWarning(12, charging = true, lastWarnLevel = -1, lastWarnAt = 0, now = 1_000))
        assertNull(DeviceHealth.batteryWarning(40, charging = false, lastWarnLevel = -1, lastWarnAt = 0, now = 1_000))
        assertNull(DeviceHealth.batteryWarning(15 + 1, charging = false, lastWarnLevel = -1, lastWarnAt = 0, now = 1_000))
        assertNotNull(DeviceHealth.batteryWarning(15, charging = false, lastWarnLevel = -1, lastWarnAt = 0, now = 1_000))
        assertNull(DeviceHealth.batteryWarning(-1, charging = false, lastWarnLevel = -1, lastWarnAt = 0, now = 1_000)) // unknown reading
    }

    @Test
    fun criticalBatteryIsWordedUrgentlyInBothLanguages() {
        assertEquals(
            "Battery is critically low at 4 percent. Connect the charger now.",
            DeviceHealth.batteryWarning(4, false, -1, 0, 1_000, language = "en"),
        )
        assertEquals(
            "बैटरी बहुत कम है, 5 प्रतिशत। कृपया तुरंत चार्जर लगाएँ।",
            DeviceHealth.batteryWarning(5, false, -1, 0, 1_000, language = "hi"),
        )
        assertEquals(
            "बैटरी कम है, 14 प्रतिशत। कृपया चार्जर लगाएँ।",
            DeviceHealth.batteryWarning(14, false, -1, 0, 1_000, language = "hi"),
        )
    }

    @Test
    fun batteryWarningIsThrottledButRepeatsWhenChargeDropsALot() {
        val interval = 600_000L
        // Warned at 12% a minute ago: not again at 12% or 10%.
        assertNull(DeviceHealth.batteryWarning(12, false, 12, 1_000, 61_000, interval))
        assertNull(DeviceHealth.batteryWarning(10, false, 12, 1_000, 61_000, interval))
        // A drop of 5 percent is worth another warning even within the throttle window.
        assertNotNull(DeviceHealth.batteryWarning(7, false, 12, 1_000, 61_000, interval))
        // After the interval it is mentioned again.
        assertNotNull(DeviceHealth.batteryWarning(12, false, 12, 1_000, 1_000 + interval, interval))
        // Once charging, no warning.
        assertNull(DeviceHealth.batteryWarning(7, true, 12, 1_000, 61_000, interval))
    }

    @Test
    fun ramNoticeSuggestsSmallerModelOnWeakPhones() {
        val fourGb = 3_700_000_000L
        val notice = DeviceHealth.ramNotice(OfflineModels.QWEN_35_2B, fourGb, lowRamDevice = false, lastNoticeAt = 0, now = 1_000, language = "en")
        assertEquals("This phone has 3.7 GB RAM, which is tight for Qwen3.5-2B. Pick Qwen3.5-0.8B in Settings.", notice)
        val hi = DeviceHealth.ramNotice(OfflineModels.QWEN_35_2B, fourGb, lowRamDevice = false, lastNoticeAt = 0, now = 1_000, language = "hi")
        assertTrue(hi!!.contains("Qwen3.5-0.8B"))
        assertTrue(hi.contains("3.7 GB"))

        // The small model fits a 4 GB phone, and a 2 GB phone gets an honest "may be slow" notice instead.
        assertNull(DeviceHealth.ramNotice(OfflineModels.QWEN_35_08B, fourGb, false, 0, 1_000))
        val tiny = DeviceHealth.ramNotice(OfflineModels.QWEN_35_08B, 1_900_000_000L, false, 0, 1_000, language = "en")
        assertTrue(tiny!!.contains("may be slow"))
        assertTrue(tiny.contains("Qwen3.5-0.8B"))

        // A 6 GB phone fits the 2B model; unknown RAM is not guessed about.
        assertNull(DeviceHealth.ramNotice(OfflineModels.QWEN_35_2B, 6_200_000_000L, false, 0, 1_000))
        assertNull(DeviceHealth.ramNotice(OfflineModels.QWEN_35_2B, 0L, false, 0, 1_000))
        // A phone flagged low-RAM gets the advice even if total memory looks large.
        assertNotNull(DeviceHealth.ramNotice(OfflineModels.QWEN_35_2B, 8_000_000_000L, true, 0, 1_000))
    }

    @Test
    fun ramNoticeIsShownOncePerInterval() {
        val day = DeviceHealth.RAM_NOTICE_INTERVAL_MS
        assertNull(DeviceHealth.ramNotice(OfflineModels.QWEN_35_2B, 3_700_000_000L, false, 5_000, 10_000))
        assertNull(DeviceHealth.ramNotice(OfflineModels.QWEN_35_2B, 3_700_000_000L, false, 5_000, 5_000 + day - 1))
        assertNotNull(DeviceHealth.ramNotice(OfflineModels.QWEN_35_2B, 3_700_000_000L, false, 5_000, 5_000 + day))
    }
}
