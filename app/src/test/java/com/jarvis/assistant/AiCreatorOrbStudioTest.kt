package com.jarvis.assistant

import android.content.Intent
import com.jarvis.assistant.orb.OrbBorderStyle
import com.jarvis.assistant.orb.OrbConfig
import com.jarvis.assistant.orb.OrbDesign
import com.jarvis.assistant.orb.OrbShape
import com.jarvis.assistant.orb.SavedOrbDesign
import com.jarvis.assistant.persona.PersonalityConfig
import com.jarvis.assistant.profiles.AiProfile
import com.jarvis.assistant.profiles.AiProfileStore
import com.jarvis.assistant.profiles.BuiltInLogo
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.ui.AiProfileEditActivity
import com.jarvis.assistant.ui.AiProfilesActivity
import com.jarvis.assistant.ui.ArcReactorView
import com.jarvis.assistant.ui.OrbStudioActivity
import com.jarvis.assistant.voice.VoiceStudioPrefs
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiCreatorOrbStudioTest {

    @Test
    fun seedsJarvisUltronAndFridayByDefault() {
        val ctx = RuntimeEnvironment.getApplication()
        val store = AiProfileStore(ctx)
        val profiles = store.profiles()

        assertTrue(profiles.size >= 3)
        assertTrue(profiles.any { it.name == "Jarvis" && it.language == PersonalityConfig.LANG_HI })
        assertTrue(profiles.any { it.name == "Ultron" && it.orbConfig.design == OrbDesign.ENERGY_CORE })
        assertTrue(profiles.any { it.name == "Friday" && it.orbConfig.design == OrbDesign.LIQUID_SPHERE })
        assertEquals("Jarvis", store.activeProfile().name)
    }

    @Test
    fun createsCustomUnrestrictedProfileSwitchesAndSyncsSubsystems() {
        val ctx = RuntimeEnvironment.getApplication()
        val store = AiProfileStore(ctx)
        val settings = Settings(ctx)
        val voicePrefs = VoiceStudioPrefs(ctx)

        val custom = AiProfile(
            name = "Atlas Prime",
            tagline = "Field Strategist",
            personalityStyle = PersonalityConfig.STYLE_DETAILED,
            language = PersonalityConfig.LANG_HINGLISH,
            voiceId = "hi_in_rohan_professional",
            greeting = "Atlas Prime ready hai.",
            systemInstructions = "Explain clearly in Hinglish.",
            logoIcon = BuiltInLogo.SHIELD,
            logoBgHex = "#101820",
            logoIconHex = "#7DD3FC",
            logoSizeScale = 0.85f,
            orbConfig = OrbConfig(
                design = OrbDesign.GALAXY,
                shape = OrbShape.PARTICLE_BASED,
                primaryHex = "#7DD3FC",
                secondaryHex = "#0EA5E9",
                glowHex = "#38BDF8",
            ),
        )
        store.save(custom, setActive = true)

        assertEquals("Atlas Prime", store.activeProfile().name)
        assertEquals("Atlas Prime", settings.assistantName)
        assertEquals(PersonalityConfig.LANG_HINGLISH, settings.responseLanguage)
        assertEquals(PersonalityConfig.STYLE_DETAILED, settings.responseStyle)
        assertEquals("hi_in_rohan_professional", voicePrefs.defaultVoiceId)

        // Chat prompt incorporates active custom profile identity & instructions.
        val prompt = JarvisService.chatPrompt("hi", PersonalityConfig.fromSettings(settings))
        assertTrue(prompt.contains("Atlas Prime"))
        assertTrue(prompt.contains("Explain clearly in Hinglish."))
    }

    @Test
    fun duplicateSetDefaultAndDeleteRespectSafetyRules() {
        val ctx = RuntimeEnvironment.getApplication()
        val store = AiProfileStore(ctx)

        val jarvis = store.profiles().first { it.name == "Jarvis" }
        val copy = store.duplicate(jarvis.id)
        assertNotNull(copy)
        assertTrue(copy!!.name.contains("Copy"))
        assertFalse(copy.isDefault)

        store.setDefault(copy.id)
        assertTrue(store.findById(copy.id)!!.isDefault)
        assertTrue(store.delete(copy.id))

        // Delete down to the last profile — store refuses to delete the final remaining one.
        while (store.profiles().size > 1) {
            assertTrue(store.delete(store.profiles().last().id))
        }
        assertFalse(store.delete(store.profiles().first().id))
    }

    @Test
    fun orbConfigRoundTripsAll16DesignsAnd7ShapesAndParsesHexSafely() {
        assertEquals(16, OrbDesign.entries.size)
        assertEquals(7, OrbShape.entries.size)
        assertEquals(5, OrbBorderStyle.entries.size)

        OrbDesign.entries.forEach { design ->
            OrbShape.entries.forEach { shape ->
                val cfg = OrbConfig(
                    design = design,
                    shape = shape,
                    primaryHex = "#abc",
                    secondaryHex = "bad-hex",
                    glowIntensity = 9.0f,
                    transparency = 0.05f,
                )
                val restored = OrbConfig.fromJson(cfg.toJson())
                assertEquals(design, restored.design)
                assertEquals(shape, restored.shape)
                assertEquals("#AABBCC", restored.primaryHex)
                assertEquals("#52525B", restored.secondaryHex)
                assertEquals(1.5f, restored.glowIntensity, 0.001f)
                assertEquals(0.25f, restored.transparency, 0.001f)
            }
        }
    }

    @Test
    fun exportsAndImportsProfilesAndSavedOrbPresetsCleanly() {
        val ctx = RuntimeEnvironment.getApplication()
        val store = AiProfileStore(ctx)
        store.saveOrbDesign("Crystal Frost", OrbConfig.AURORA_TEAL.copy(design = OrbDesign.CRYSTAL))
        val exported = store.exportJson()

        val beforeCount = store.profiles().size
        val beforeOrbs = store.savedOrbDesigns().size
        val imported = store.importJson(exported)

        assertTrue(imported.profilesImported >= 3)
        assertTrue(imported.orbsImported >= 1)
        assertEquals(beforeCount + imported.profilesImported, store.profiles().size)
        assertEquals(beforeOrbs + imported.orbsImported, store.savedOrbDesigns().size)

        // Ensure SavedOrbDesign list helper works cleanly on corrupted input.
        assertTrue(SavedOrbDesign.listFromJson("not-json").isEmpty())
    }

    @Test
    fun arcReactorAcceptsAllModesAndDesignsWithoutError() {
        val ctx = RuntimeEnvironment.getApplication()
        val view = ArcReactorView(ctx).apply {
            animate = false
            amplitude = 0.65f
        }
        OrbDesign.entries.forEach { design ->
            view.orbConfig = OrbConfig(design = design, shape = OrbShape.MULTI_LAYER)
            ArcReactorView.Mode.entries.forEach { mode ->
                view.mode = mode
                assertEquals(mode, view.mode)
            }
        }
    }

    @Test
    fun newCreatorAndOrbStudioActivitiesLaunchCleanly() {
        val ctx = RuntimeEnvironment.getApplication()
        val profilesAct = Robolectric.buildActivity(AiProfilesActivity::class.java).setup().get()
        assertNotNull(profilesAct)
        profilesAct.finish()

        val editAct = Robolectric.buildActivity(
            AiProfileEditActivity::class.java,
            Intent(ctx, AiProfileEditActivity::class.java),
        ).setup().get()
        assertNotNull(editAct)
        editAct.finish()

        val studioAct = Robolectric.buildActivity(
            OrbStudioActivity::class.java,
            OrbStudioActivity.intent(ctx),
        ).setup().get()
        assertNotNull(studioAct)
        studioAct.finish()
    }
}
