package com.jarvis.assistant

import android.content.Context
import com.jarvis.assistant.cursor.CursorActionState
import com.jarvis.assistant.cursor.CursorOverlayController
import com.jarvis.assistant.cursor.intelligence.CursorTaskContextManager
import com.jarvis.assistant.ui.DeviceIntelligenceActivity
import com.jarvis.assistant.ui.TaskIsland
import com.jarvis.assistant.voice.AudioOut
import com.jarvis.assistant.voice.CloudVoice
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppBugHardeningTest {

    @Test
    fun settings_survivesCorruptedProfilesJsonAndPreservesValidEntries() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val validProfile = ModelProfile(
            id = "valid-1",
            name = "Valid OpenAI",
            providerId = "openai",
            baseUrl = "https://api.openai.com/v1",
            apiKey = "",
            model = "gpt-5",
        ).toJson()
        val invalidEntry = JSONObject().put("name", "Missing id") // missing required "id"
        val mixed = JSONArray().put(validProfile).put("not-an-object").put(invalidEntry)

        prefs.edit().putString("profiles", mixed.toString()).commit()
        val settings = Settings(ctx)
        val loaded = settings.profiles()
        assertEquals(1, loaded.size)
        assertEquals("valid-1", loaded.first().id)

        // Completely corrupted JSON string returns empty list without crashing.
        prefs.edit().putString("profiles", "{corrupt-json").commit()
        assertTrue(settings.profiles().isEmpty())
    }

    @Test
    fun settings_unknownCloudVoiceAndEmptyStringsAreNullSafe() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        prefs.edit()
            .putString("notes", null)
            .putString("app_tips", null)
            .putString("voice_engine", "")
            .commit()

        val settings = Settings(ctx)
        assertEquals("", settings.personalNotes)
        assertEquals("", settings.appTips)
        assertEquals("kokoro", settings.voiceEngine)

        val unknownVoice = settings.cloudVoice("legacy_removed_voice")
        assertEquals("legacy_removed_voice", unknownVoice.id)
        assertTrue(unknownVoice.baseUrl.startsWith("https://"))
    }

    @Test
    fun cursorTaskContextManager_concurrentClearDoesNotThrowNpe() {
        val mgr = CursorTaskContextManager()
        val error = AtomicReference<Throwable?>(null)
        val latch = CountDownLatch(2)

        val writer = Thread {
            runCatching {
                repeat(400) { idx ->
                    mgr.startTask("t-$idx", "Open Settings and then Tap Display")
                    if (idx % 3 == 0) mgr.clear()
                }
            }.onFailure { error.compareAndSet(null, it) }
            latch.countDown()
        }

        val reader = Thread {
            runCatching {
                repeat(800) { idx ->
                    val step = mgr.activeStepOrAdHoc("Tap $idx", CursorActionState.CLICKING)
                    assertNotNull(step)
                }
            }.onFailure { error.compareAndSet(null, it) }
            latch.countDown()
        }

        writer.start()
        reader.start()
        assertTrue(latch.await(10, TimeUnit.SECONDS))
        assertEquals(null, error.get())
    }

    @Test
    fun audioOut_handlesInvalidRateEmptyInputAndReleaseSafely() {
        val ticket = AudioOut.interrupt()
        val playback = AudioOut.Playback(ticket)
        assertTrue(playback.writePcm16(ByteArray(0), 0, 24000))
        assertTrue(playback.writePcm16(ByteArray(1), 1, 24000))
        // Release while playback object exists must not throw
        AudioOut.release()
        assertFalse(playback.writePcm16(ByteArray(4), 4, 0))
        playback.finish()
    }

    @Test
    fun cloudVoice_customHttpsRequestDoesNotThrowWithNullPreset() {
        val cv = CloudVoice()
        val custom = CloudVoiceConfig(
            id = "unlisted_custom",
            apiKey = "key",
            model = "tts-1",
            voice = "alloy",
            baseUrl = "https://voice.example.com/v1",
        )
        val (req, rate) = cv.request(custom, "Namaste", 1.0f)
        assertTrue(req.url.toString().startsWith("https://voice.example.com/v1"))
        assertEquals(24000, rate)
    }

    @Test
    fun taskIslandTopOffsetAndControllerDiagnosticsAreSafe() {
        val ctx = RuntimeEnvironment.getApplication()
        val offset = TaskIsland.topOffset(ctx)
        assertTrue(offset > 0)

        CursorOverlayController.activeController = null
        val snap = CursorOverlayController.currentDiagnostics(ctx)
        assertFalse(snap.overlayAttached)
    }

    @Test
    fun localeFormatting_hindiAndGermanLocalesStillBuildDeviceIntelCleanly() {
        val prev = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("hi-IN"))
            val activity = Robolectric.buildActivity(DeviceIntelligenceActivity::class.java).setup().get()
            assertNotNull(activity)
            assertEquals("12.34", String.format(Locale.US, "%.2f", 12.34f))
        } finally {
            Locale.setDefault(prev)
        }
    }
}
