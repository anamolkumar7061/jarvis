package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.ui.VoiceStudioActivity
import com.jarvis.assistant.voice.PiperTts
import com.jarvis.assistant.voice.SpeakingMode
import com.jarvis.assistant.voice.VoiceCatalog
import com.jarvis.assistant.voice.VoiceEngineType
import com.jarvis.assistant.voice.VoiceGender
import com.jarvis.assistant.voice.VoiceStudioPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceStudioTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var studio: VoiceStudioPrefs
    private lateinit var settings: Settings

    @Before
    fun setUp() {
        ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE).edit().clear().commit()
        studio = VoiceStudioPrefs(ctx)
        settings = Settings(ctx)
    }

    @Test
    fun defaultVoiceIsHindiMaleDeepCommand() {
        val def = VoiceCatalog.defaultVoice()
        assertEquals("hi-IN", def.languageCode)
        assertEquals(VoiceGender.MALE, def.gender)
        assertEquals(VoiceEngineType.PIPER_SHERPA, def.engine)
        assertEquals(VoiceCatalog.DEFAULT_VOICE_ID, studio.defaultVoiceId)
        assertTrue(studio.pitch < 1.0f) // naturally deep default
        assertTrue(studio.speed >= 1.0f) // medium to slightly fast default
        assertTrue(VoiceCatalog.SAMPLE_HINDI.contains("नमस्ते अनमोल"))
    }

    @Test
    fun catalogIncludesMaleFemaleHindiEnglishVoicesAndFiltersCleanly() {
        val males = VoiceCatalog.filter(gender = VoiceGender.MALE)
        val females = VoiceCatalog.filter(gender = VoiceGender.FEMALE)
        assertTrue(males.size >= 10)
        assertTrue(females.size >= 7)

        val hindiVoices = VoiceCatalog.filter(language = "hi-IN")
        assertTrue(hindiVoices.isNotEmpty())
        assertTrue(hindiVoices.all { it.languageCode == "hi-IN" })

        val recommended = VoiceCatalog.filter(recommendedOnly = true)
        assertTrue(recommended.isNotEmpty())
        assertTrue(VoiceCatalog.filter(query = "Pratham").any { it.id == VoiceCatalog.DEFAULT_VOICE_ID })
        assertTrue(VoiceCatalog.filter(query = "Priyamvada").any { it.gender == VoiceGender.FEMALE })
    }

    @Test
    fun prefsPersistVoiceSwitchingPronunciationRenamingAndReset() {
        studio.defaultVoiceId = "en_gb_george_calm"
        assertEquals("kokoro", settings.voiceEngine)
        assertEquals(9, settings.kokoroSpeaker)

        studio.backupVoiceId = "hi_in_rohan_professional"
        studio.speakingMode = SpeakingMode.NARRATION
        studio.speed = 1.2f
        studio.pitch = 0.88f
        studio.volume = 0.8f
        studio.pauseDurationMs = 420
        studio.setCustomName("hi_in_pratham_command", "Boss Jarvis")
        assertEquals("Boss Jarvis", studio.customNameFor("hi_in_pratham_command"))

        val formatted = studio.formatTextForSpeech("नमस्ते, मैं Jarvis AI हूँ", "hi-IN")
        assertTrue(formatted.contains("जार्विस"))
        assertTrue(formatted.contains("A I"))

        studio.resetToDefaults()
        assertEquals(VoiceCatalog.DEFAULT_VOICE_ID, studio.defaultVoiceId)
        assertEquals(VoiceCatalog.DEFAULT_BACKUP_ID, studio.backupVoiceId)
        assertEquals(SpeakingMode.COMMAND, studio.speakingMode)
        assertEquals(VoiceStudioPrefs.DEFAULT_PITCH, studio.pitch, 0.001f)
    }

    @Test
    fun piperTtsChecksInstallationAndDeletesModelsSafely() {
        val modelId = "test-model-temp"
        assertFalse(PiperTts.isInstalled(ctx, modelId))
        val dir = PiperTts.modelDir(ctx, modelId).apply { mkdirs() }
        File(dir, "model.onnx").writeBytes(ByteArray(150_000))
        File(dir, "tokens.txt").writeText("a 0\n")
        assertTrue(PiperTts.isInstalled(ctx, modelId))
        assertTrue(PiperTts.storageBytes(ctx, modelId) > 100_000L)
        assertTrue(PiperTts.deleteModel(ctx, modelId))
        assertFalse(PiperTts.isInstalled(ctx, modelId))
    }

    @Test
    fun voiceStudioActivityLaunchesCleanly() {
        ActivityScenario.launch(VoiceStudioActivity::class.java).use { scenario ->
            scenario.onActivity { assertNotNull(it.findViewById(android.R.id.content)) }
        }
    }
}
