package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PiperSettingsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun clear() {
        ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun hindiAndPiperHindiAreTheDefaults() {
        val settings = Settings(ctx)
        assertEquals("hi", settings.speechLanguage)
        assertEquals("piper", settings.voiceEngine)
        assertEquals("priyamvada", settings.piperVoiceId)
    }

    @Test
    fun piperVoiceSelectionIsPersistedAndUnknownIdsFallBack() {
        val settings = Settings(ctx)
        assertEquals("priyamvada", settings.piperVoiceId)

        settings.piperVoiceId = "rohan"
        assertEquals("rohan", Settings(ctx).piperVoiceId)

        settings.piperVoiceId = "does-not-exist"
        assertEquals("priyamvada", Settings(ctx).piperVoiceId)

        settings.voiceEngine = "piper"
        assertEquals("piper", Settings(ctx).voiceEngine)
    }

    @Test
    fun offlineModelSelectionIsPersistedAndInvalidIdsAreIgnored() {
        val settings = Settings(ctx)
        settings.offlineModelId = "qwen3.5-0.8b"
        assertEquals("qwen3.5-0.8b", Settings(ctx).offlineModelId)
        settings.offlineModelId = "not-a-model"
        assertEquals("qwen3.5-2b", Settings(ctx).offlineModelId)
    }
}
