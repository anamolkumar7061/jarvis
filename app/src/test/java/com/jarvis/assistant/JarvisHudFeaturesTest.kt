package com.jarvis.assistant

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.hud.FileActionService
import com.jarvis.assistant.hud.HudTelemetry
import com.jarvis.assistant.hud.ListeningMode
import com.jarvis.assistant.hud.LocalQaCache
import com.jarvis.assistant.hud.OfflineCommandEngine
import com.jarvis.assistant.hud.OfflineResult
import com.jarvis.assistant.hud.PersonalityMode
import com.jarvis.assistant.hud.PrivacyGuard
import com.jarvis.assistant.hud.ShakeDetector
import com.jarvis.assistant.hud.WhatsAppFlow
import com.jarvis.assistant.hud.WhatsAppStep
import com.jarvis.assistant.router.AppEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class JarvisHudFeaturesTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        LocalQaCache.get(app).clearAll()
        File(app.filesDir, FileActionService.WORKSPACE_DIR).deleteRecursively()
        File(app.filesDir, FileActionService.TRASH_DIR).deleteRecursively()
    }

    @Test
    fun allNinePersonalityModesHaveUniqueIdsAndVoiceProfiles() {
        val modes = PersonalityMode.entries
        assertEquals(9, modes.size)
        assertEquals(9, modes.map { it.id }.toSet().size)
        assertEquals(9, modes.map { it.greeting }.toSet().size)
        assertTrue(PersonalityMode.AFFILIATION_DISCLAIMER.contains("not affiliated", ignoreCase = true))

        assertEquals(PersonalityMode.SPIDER, PersonalityMode.parseSwitchCommand("switch to Spider mode"))
        assertEquals(PersonalityMode.DOOM, PersonalityMode.parseSwitchCommand("activate Doom mode"))
        assertEquals(PersonalityMode.MYSTIC, PersonalityMode.parseSwitchCommand("change to Mystic mode"))
        assertEquals(PersonalityMode.JARVIS, PersonalityMode.parseSwitchCommand("back to Jarvis"))
        assertEquals(PersonalityMode.ULTRON, PersonalityMode.parseSwitchCommand("activate Ultron mode"))
        assertNull(PersonalityMode.parseSwitchCommand("what time is it"))
    }

    @Test
    fun listeningModesIncludeShakeWithEightSecondWindowAndDoubleShakeDetection() {
        assertEquals(3, ListeningMode.entries.size)
        assertFalse(ListeningMode.SHAKE.idleMicActive)
        assertEquals(8_000L, ListeningMode.SHAKE_FOLLOW_UP_WINDOW_MS)

        val detector = ShakeDetector(app) {}
        assertFalse("Single shake must not trigger wake", detector.processSample(3.0, 1_000L))
        assertFalse("Too-close bounce must be debounced", detector.processSample(3.0, 1_050L))
        assertTrue("Second valid shake within window must wake", detector.processSample(2.8, 1_450L))
        assertFalse("Cooldown must prevent immediate retrigger", detector.processSample(3.0, 2_000L))
    }

    @Test
    fun whatsAppCommandParserExtractsRecipientAndRequiresConfirmation() {
        val cmd = WhatsAppFlow.parse("WhatsApp bhai: kal milte hain")
        assertNotNull(cmd)
        assertEquals("bhai", cmd!!.contactName)
        assertEquals("kal milte hain", cmd.message)

        val flow = WhatsAppFlow.startFlow(cmd)
        assertEquals(WhatsAppStep.AWAITING_CONFIRMATION, flow.step)
        assertTrue(flow.completedSteps.any { it.contains("bhai", ignoreCase = true) })
        assertTrue(flow.completedSteps.any { it.contains("kal milte hain") })
    }

    @Test
    fun offlineEngineHandlesMathNotesFuzzyMatchingAndQaCacheReplay() {
        val engine = OfflineCommandEngine(app)
        val offlineTele = HudTelemetry(online = false, batteryPercent = 72, memoryUsedPercent = 48, availableRamMb = 2100, totalRamMb = 4096)

        val math = engine.handle("what is (12 + 8) * 3", PersonalityMode.JARVIS, offlineTele)
        assertTrue(math is OfflineResult.Reply && math.text.contains("60"))

        val note = engine.handle("note: buy milk", PersonalityMode.JARVIS, offlineTele)
        assertTrue(note is OfflineResult.Reply && note.text.contains("buy milk"))
        val listed = engine.handle("show notes", PersonalityMode.JARVIS, offlineTele)
        assertTrue(listed is OfflineResult.Reply && listed.text.contains("buy milk"))

        val apps = listOf(AppEntry("WhatsApp", "com.whatsapp"), AppEntry("YouTube", "com.google.android.youtube"))
        val fuzzy = engine.handle("open watsap", PersonalityMode.JARVIS, offlineTele, installedApps = apps)
        assertTrue(fuzzy is OfflineResult.Reply && fuzzy.text.contains("Did you mean WhatsApp?"))
        assertEquals("com.whatsapp", (fuzzy as OfflineResult.Reply).suggestionApp?.packageName)

        // QA cache replay offline
        LocalQaCache.get(app).saveQa("Who built you?", "Created locally for offline assistance.")
        val cached = engine.handle("who built you", PersonalityMode.JARVIS, offlineTele)
        assertTrue(cached is OfflineResult.Reply && cached.fromCache && cached.tag == "OFFLINE CACHE")
    }

    @Test
    fun fileActionServiceSupportsDetailsCompressMoveToTrashAndRestore() {
        val svc = FileActionService(app)
        val created = svc.createTextFile("report.txt", "Hello Jarvis offline file report!")
        assertTrue(created.file.exists())

        val details = svc.getDetails(created.file)
        assertEquals("report.txt", details.displayName)
        assertTrue(details.sizeBytes > 0L)
        assertEquals("text/plain", details.mimeType)

        val zipped = svc.compressFile(created.file).getOrThrow()
        assertTrue(zipped.file.exists())
        assertTrue(zipped.displayName.endsWith(".zip"))
        assertTrue(zipped.sizeBytes > 0L)

        val trashed = svc.moveToTrash(created.file).getOrThrow()
        assertFalse(created.file.exists())
        assertTrue(svc.listTrash().any { it.trashName == trashed.trashName })

        val restored = svc.restoreFromTrash(trashed).getOrThrow()
        assertTrue(restored.file.exists())
        assertEquals("report.txt", restored.displayName)
        assertTrue(svc.listTrash().isEmpty())
    }

    @Test
    fun privacyGuardClearsClipboard() {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("secret", "token-123"))
        assertTrue(PrivacyGuard.clearClipboardNow(app))
    }
}
