package com.jarvis.assistant.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStoreTest {
    @Test
    fun defaultsContainJarvisAndUltronWithDistinctWakeWordsAndLooks() {
        val data = ProfileStore.defaultData()
        assertEquals(2, data.profiles.size)
        assertEquals("Jarvis", data.profiles[0].name)
        assertEquals("Hey Jarvis", data.profiles[0].wakeWord)
        assertEquals("Ultron", data.profiles[1].name)
        assertEquals("Hey Ultron", data.profiles[1].wakeWord)
        assertNotEquals(data.profiles[0].orb.style, data.profiles[1].orb.style)
        assertEquals(listOf("Work", "Home"), data.groups.map { it.name })
    }

    @Test
    fun encodeDecodeRoundTripPreservesEverythingIncludingHindiAndSpecialCharacters() {
        val orb = OrbConfig(
            style = OrbStyle.WAVEFORM, colorArgb = 0xFF74E3A6.toInt(), sizeDp = 210,
            glow = 0.42f, speed = 1.35f,
            stateStyles = mapOf(OrbState.LISTENING to OrbStyle.PARTICLES, OrbState.SPEAKING to OrbStyle.GLOW),
        )
        val custom = AssistantProfile(
            id = "my-assistant", name = "मेरा सहायक | & = +", wakeWord = "Hey Nova",
            voiceEngine = "piper", voiceId = "pratham", tone = "brief",
            colorArgb = 0xFF74E3A6.toInt(), orb = orb, groupId = "home",
        )
        val data = ProfileData(ProfileStore.defaults() + custom, ProfileStore.DEFAULT_GROUPS, custom.id)
        val decoded = ProfileStore.decode(ProfileStore.encode(data))
        assertEquals(data.activeId, decoded.activeId)
        assertEquals(data.profiles.size, decoded.profiles.size)
        val back = decoded.profiles.last()
        assertEquals(custom.name, back.name)
        assertEquals(custom.wakeWord, back.wakeWord)
        assertEquals(custom.voiceId, back.voiceId)
        assertEquals(custom.tone, back.tone)
        assertEquals(custom.groupId, back.groupId)
        assertEquals(custom.colorArgb, back.colorArgb)
        assertEquals(orb.style, back.orb.style)
        assertEquals(orb.colorArgb, back.orb.colorArgb)
        assertEquals(orb.sizeDp, back.orb.sizeDp)
        assertEquals(orb.glow, back.orb.glow, 0.001f)
        assertEquals(orb.speed, back.orb.speed, 0.001f)
        assertEquals(orb.stateStyles, back.orb.stateStyles)
    }

    @Test
    fun emptyOrCorruptDataFallsBackToDefaults() {
        assertEquals(2, ProfileStore.decode("").profiles.size)
        assertEquals(2, ProfileStore.decode("broken text").profiles.size)
        assertEquals(2, ProfileStore.decode("V1\nA|missing").profiles.size)
    }

    @Test
    fun idsAreUniqueAndNamesAreTrimmed() {
        assertEquals("Work Bot", ProfileStore.sanitizeName("  Work   Bot  "))
        val existing = mutableListOf("nova")
        val a = ProfileStore.sanitizeId("Hey Nova!", existing)
        existing += a
        val b = ProfileStore.sanitizeId("Hey Nova!", existing)
        assertEquals("hey-nova", a)
        assertEquals("hey-nova-2", b)
    }

    @Test
    fun orbConfigClampsValuesAndLightModeSoftensGlowAndSpeed() {
        val wild = OrbConfig(sizeDp = 999, glow = 4f, speed = 0.01f).sanitized()
        assertEquals(280, wild.sizeDp)
        assertEquals(1f, wild.glow, 0.001f)
        assertEquals(0.4f, wild.speed, 0.001f)
        val light = wild.lightMode()
        assertTrue(light.glow < wild.glow)
        assertTrue(light.speed < wild.speed)
        assertEquals(OrbStyle.RINGS, OrbConfig.DEFAULT.styleFor(OrbState.LISTENING))
        assertEquals(OrbStyle.GLOW, OrbConfig.DEFAULT.styleFor(OrbState.IDLE))
        assertFalse(OrbConfig.DEFAULT.sanitized().stateStyles.containsKey(OrbState.OFF))
    }
}
