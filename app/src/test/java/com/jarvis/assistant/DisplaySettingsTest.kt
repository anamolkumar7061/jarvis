package com.jarvis.assistant

import androidx.appcompat.app.AppCompatDelegate
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DisplaySettingsTest {

    @Test
    fun darkThemeIsTheDefaultAndLightAndSystemAreSelectable() {
        val settings = Settings(ApplicationProvider.getApplicationContext())
        assertEquals("dark", settings.uiTheme)
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, settings.nightMode())
        settings.uiTheme = "light"
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, settings.nightMode())
        settings.uiTheme = "system"
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, settings.nightMode())
        settings.uiTheme = "unknown"
        assertEquals("dark", settings.uiTheme)
    }

    @Test
    fun displayChoicesPersist() {
        val settings = Settings(ApplicationProvider.getApplicationContext())
        settings.largeFont = true
        settings.uiLanguage = "hi"
        settings.islandSize = "large"
        settings.lowBatteryLightAnimation = false
        val again = Settings(ApplicationProvider.getApplicationContext())
        assertTrue(again.largeFont)
        assertEquals("hi", again.uiLanguage)
        assertEquals("large", again.islandSize)
        assertFalse(again.lowBatteryLightAnimation)
    }
}
