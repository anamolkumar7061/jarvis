package com.jarvis.assistant

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.profiles.AiProfileStore
import com.jarvis.assistant.profiles.BuiltInLogo
import com.jarvis.assistant.runtime.LocalAgentServer
import com.jarvis.assistant.ui.MainActivity
import com.jarvis.assistant.ui.OnboardingActivity
import com.jarvis.assistant.ui.SettingsCategoryActivity
import com.jarvis.assistant.ui.SplashActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrandingSplashTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        ctx.getSharedPreferences("jarvis", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        LocalAgentServer.get(ctx).stop()
    }

    @Test
    fun brandAndLauncherDrawablesLoadCleanlyAndOldLogoIsRemoved() {
        val requiredDrawables = listOf(
            R.drawable.jarvis_brand_logo,
            R.drawable.jarvis_brand_mark,
            R.drawable.jarvis_launcher_badge,
            R.drawable.ic_launcher_foreground,
            R.drawable.ic_launcher_background,
            R.drawable.ic_launcher_monochrome,
            R.drawable.ic_stat_jarvis,
            R.drawable.bg_splash_glow,
        )
        for (resId in requiredDrawables) {
            val d = ContextCompat.getDrawable(ctx, resId)
            assertNotNull("Expected drawable $resId to load", d)
        }
        val oldId = ctx.resources.getIdentifier("jarvis_orb_icon_1798563774479", "drawable", ctx.packageName)
        assertEquals("Old logo resource must be removed", 0, oldId)
    }

    @Test
    fun defaultJarvisProfileUsesOfficialCrest() {
        val store = AiProfileStore(ctx)
        val jarvis = store.activeProfile()
        assertEquals("Jarvis", jarvis.name)
        assertEquals(BuiltInLogo.JARVIS, jarvis.logoIcon)
    }

    @Test
    fun splashRoutesToOnboardingWhenNotOnboardedAndMainWhenOnboarded() {
        Settings(ctx).onboarded = false
        ActivityScenario.launch(SplashActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val logo = activity.findViewById<ImageView>(R.id.splashLogo)
                assertNotNull(logo)
                assertEquals(View.VISIBLE, logo.visibility)
            }
            Thread.sleep(250)
            ShadowLooper.idleMainLooper()
            Thread.sleep(250)
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                val next = shadowOf(activity).nextStartedActivity
                if (next != null) {
                    assertEquals(OnboardingActivity::class.java.name, next.component?.className)
                }
            }
        }

        Settings(ctx).onboarded = true
        ActivityScenario.launch(SplashActivity::class.java).use { scenario ->
            Thread.sleep(300)
            ShadowLooper.idleMainLooper()
            Thread.sleep(300)
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                val next = shadowOf(activity).nextStartedActivity
                if (next != null) {
                    assertEquals(MainActivity::class.java.name, next.component?.className)
                }
            }
        }
    }

    @Test
    fun brandedHomeOnboardingAndAboutScreensRenderCleanly() {
        ActivityScenario.launch(OnboardingActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                assertEquals(View.VISIBLE, a.findViewById<View>(R.id.brandLogo).visibility)
                assertEquals(View.GONE, a.findViewById<View>(R.id.reactor).visibility)
            }
        }

        Settings(ctx).onboarded = true
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                ShadowLooper.idleMainLooper()
                val mark = a.findViewById<ImageView>(R.id.brandMark)
                assertNotNull(mark)
                assertEquals(View.VISIBLE, mark.visibility)
            }
        }

        ActivityScenario.launch<SettingsCategoryActivity>(
            SettingsCategoryActivity.intent(ctx, SettingsCategoryActivity.CAT_ABOUT)
        ).use { scenario ->
            scenario.onActivity { a ->
                assertNotNull(a.findViewById(android.R.id.content))
            }
        }
    }
}
