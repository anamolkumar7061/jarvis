package com.anamol.jarvis.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.anamol.jarvis.R
import com.anamol.jarvis.config.AppLinks
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.util.Locale

/**
 * Displays Privacy Policy, Terms & Conditions, Open Source Licenses, Permissions Explanation,
 * and Official Contact / Support links using centralized [AppLinks].
 */
class LegalInfoActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val section = intent.getStringExtra(EXTRA_SECTION) ?: SECTION_PRIVACY
        val display = ResourcesCompat.getFont(this, R.font.space_grotesk)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(color(R.color.bg))
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(36))
        }
        scroll.addView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = titleFor(section)
            typeface = display
            textSize = 21f
            setTextColor(color(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(outlinedBtn(getString(R.string.back)) { finish() })
        root.addView(header)

        val contentCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        }
        val bodyLayout = body(contentCard)
        bodyLayout.addView(TextView(this).apply {
            text = contentFor(section)
            textSize = 13f
            setLineSpacing(dp(4).toFloat(), 1f)
            setTextColor(color(R.color.text))
        })
        root.addView(contentCard)

        // Official clickable links card
        root.addView(sectionHeader(getString(R.string.legal_links_header)))
        val linksCard = card()
        val lb = body(linksCard)
        addLinkButton(lb, getString(R.string.link_official_website), AppLinks.websiteUrl)
        addLinkButton(lb, getString(R.string.link_privacy_policy), AppLinks.privacyPolicyUrl)
        addLinkButton(lb, getString(R.string.link_terms), AppLinks.termsUrl)
        addLinkButton(lb, getString(R.string.link_github_repo), AppLinks.githubRepoUrl)
        addLinkButton(lb, getString(R.string.link_github_releases), AppLinks.githubReleasesUrl)
        addLinkButton(lb, getString(R.string.link_support), AppLinks.supportUrl)
        lb.addView(outlinedBtn(getString(R.string.link_upstream_notice)) {
            AppLinks.openHttps(this, AppLinks.UPSTREAM_LICENSE_REF)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        })
        if (AppLinks.isEmailConfigured) {
            lb.addView(tonalBtn("${getString(R.string.link_contact_email)}: ${AppLinks.CONTACT_EMAIL}") {
                AppLinks.openEmail(this)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
            })
        }
        root.addView(linksCard)

        setContentView(scroll)
        scroll.padForSystemBars()
    }

    private fun addLinkButton(parent: LinearLayout, label: String, url: String) {
        parent.addView(outlinedBtn(label) {
            if (!AppLinks.openHttps(this, url)) {
                Toast.makeText(this, getString(R.string.link_not_configured), Toast.LENGTH_SHORT).show()
            }
        }.apply {
            isEnabled = AppLinks.isSafeHttpsUrl(url)
            alpha = if (isEnabled) 1f else 0.55f
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) }
        })
    }

    private fun titleFor(section: String): String = getString(
        when (section) {
            SECTION_TERMS -> R.string.legal_terms_title
            SECTION_LICENSES -> R.string.legal_licenses_title
            SECTION_PERMISSIONS -> R.string.legal_permissions_title
            SECTION_SUPPORT -> R.string.legal_support_title
            SECTION_MODEL_POLICY -> R.string.legal_model_policy_title
            else -> R.string.legal_privacy_title
        }
    )

    private fun contentFor(section: String): String = when (section) {
        SECTION_TERMS -> buildString {
            append("Anamol Jarvis AI is provided under GPL-3.0-only (see LICENSE and NOTICE).\n\n")
            append("1. User Responsibility: You control which permissions, accessibility automation, overlay, AI providers, API keys, and workflows you enable.\n\n")
            append("2. Third-Party Services & Fan-Inspired Modes: If you configure cloud AI providers, search, WhatsApp handoff, or GitHub Releases updates, your traffic is subject to those services' terms. The 8 HUD personality presets are fan-inspired UI styles and are not affiliated with, endorsed by, or sponsored by Marvel.\n\n")
            append("3. Warranty Disclaimer: This software is provided as-is without warranty of any kind. Always review sensitive actions (calls, WhatsApp drafts, deletions) before confirming.\n\n")
            append("4. Updates: APK updates are installed only after your explicit confirmation through Android's standard Package Installer.")
        }
        SECTION_LICENSES -> buildString {
            append("• Jarvis — GNU General Public License v3.0 (GPL-3.0-only). Earlier versions up to commit 746f3a4 were released under the MIT License (see NOTICE).\n\n")
            append("• Jetpack Compose, Material 3, Lifecycle, DataStore & WorkManager (AndroidX) — Apache-2.0\n")
            append("• AndroidX Core / AppCompat & Material Components — Apache-2.0\n")
            append("• OkHttp — Apache-2.0\n")
            append("• sherpa-onnx (on-device wake word, ASR & Kokoro TTS) — Apache-2.0\n")
            append("• anthropic-java SDK — MIT\n")
            append("• Apache Commons Compress — Apache-2.0\n")
            append("• Space Grotesk, Inter & JetBrains Mono fonts — SIL Open Font License 1.1\n\n")
            append("Upstream notice & commercial license info: ${AppLinks.UPSTREAM_LICENSE_REF}")
        }
        SECTION_PERMISSIONS -> buildString {
            append("Jarvis requests only permissions needed for features you choose to use:\n\n")
            append("• Microphone (RECORD_AUDIO / FOREGROUND_SERVICE_MICROPHONE): Voice commands and optional wake word listening (OFF at rest in SHAKE mode).\n")
            append("• Draw Over Other Apps (SYSTEM_ALERT_WINDOW): Optional passive touch pass-through HUD overlay showing wake state, transcript, and response bubble.\n")
            append("• Accessibility Service: Reading visible UI nodes and performing approved taps, scrolls, and cursor automation.\n")
            append("• Notifications (POST_NOTIFICATIONS): Foreground voice/overlay status, routines, and deduplicated update alerts.\n")
            append("• Network (INTERNET / ACCESS_NETWORK_STATE): Cloud AI providers (when enabled), web search, and GitHub Releases update checks.\n")
            append("• Contacts & Phone (READ_CONTACTS / CALL_PHONE / READ_PHONE_STATE / ANSWER_PHONE_CALLS): Optional Call Assistant & voice dialing.\n")
            append("• Install Unknown Apps (REQUEST_INSTALL_PACKAGES): Handing verified downloaded update APKs to Android's official Package Installer after you tap Install.\n")
            append("• Ignore Battery Optimizations: Optional, to keep background listening and scheduled tasks reliable.\n")
            append("• Boot Completed & Set Alarm: Restoring scheduled routines and setting alarms.")
        }
        SECTION_SUPPORT -> buildString {
            append("Need help with installation, offline voice models, permissions, or updates?\n\n")
            append("• Repository: ${AppLinks.githubRepoUrl.ifBlank { "Not configured in AppLinks.kt yet" }}\n")
            append("• Releases: ${AppLinks.githubReleasesUrl.ifBlank { "Not configured in AppLinks.kt yet" }}\n")
            append("• Email: ${if (AppLinks.isEmailConfigured) AppLinks.CONTACT_EMAIL else "Not configured yet — use GitHub Issues after configuring AppLinks.kt"}\n\n")
            append("Tip: Include your Android version, Jarvis version, ABI (arm64-v8a / armeabi-v7a / x86_64), and steps to reproduce. Never share API keys or private data in bug reports.")
        }
        SECTION_MODEL_POLICY -> buildString {
            append("Model Policy & Privacy (matches current Jarvis code):\n\n")
            append("• On-Demand Downloads: Jarvis never auto-downloads all catalog models. Files are downloaded only when you tap Download (or when no cloud model exists and you allow downloads).\n\n")
            append("• Official Sources & HTTPS: Direct downloads use HTTPS URLs pointing to public Hugging Face repositories. License-gated or conversion-required models open the official repository instead of bypassing licensing terms.\n\n")
            append("• Integrity Checks: Every downloaded GGUF is validated for non-empty size, GGUF magic header, and SHA-256 checksum whenever published by the server.\n\n")
            append("• Local-Only Inference: In Offline Mode, all saved external and loopback server profiles are blocked. Prompts go only to the embedded on-device llama-server runtime.\n\n")
            append("• Storage Control: Downloaded models stay in app-private storage (filesDir/local_models/) and can be verified, paused, cancelled, re-downloaded, or deleted anytime in Offline Model Hub.\n\n")
            append("• Third-Party Licenses: Each model carries its own upstream license (e.g., Apache 2.0, MIT, Qwen Research, Meta Llama, Gemma Terms). Review the license inside Model Details before use.")
        }
        else -> buildString {
            append("Privacy Summary (matches current Android app code):\n\n")
            append("• Local-First Storage: DataStore preferences, offline QA cache, notes, app-scoped files/trash, cursor profiles, memories, task history, and API keys stay on your device (android:allowBackup=\"false\").\n\n")
            append("• Privacy Controls: Optional FLAG_SECURE (hide recents preview & block screenshots), auto-clear clipboard after paste, SHAKE wake mode (zero mic while idle), and confirmed Clear My Data wipe.\n\n")
            append("• Recording & Diagnostics Privacy: Cursor recordings and logs automatically redact passwords, OTPs, and sensitive fields.\n\n")
            append("• Cloud AI Providers: Only contacted when you configure a provider and send a prompt or enable cloud voice/memory sharing.\n\n")
            append("• Voice & Offline Mode: When offline models (sherpa-onnx / local llama-server) are enabled, speech recognition and replies stay on-device and cloud fallbacks are blocked in Offline Mode.\n\n")
            append("• Update Checks: When enabled and a GitHub repository is configured in AppLinks.kt, Jarvis schedules checks via WorkManager/JobScheduler against api.github.com over HTTPS and downloads APKs strictly from official GitHub release hosts. Updates verify package ID, ABI, minSdk, and signing certificate.\n\n")
            append("• No Ads or Analytics SDKs: Jarvis does not bundle advertising trackers or sell personal data.")
        }
    }

    private fun sectionHeader(title: String) = TextView(this).apply {
        text = title.uppercase(Locale.US)
        typeface = ResourcesCompat.getFont(this@LegalInfoActivity, R.font.space_grotesk)
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(color(R.color.text_dim))
        setPadding(dp(2), dp(16), dp(2), dp(6))
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(color(R.color.surface))
        strokeColor = color(R.color.stroke)
        strokeWidth = dp(1)
        radius = dp(16).toFloat()
    }

    private fun body(c: MaterialCardView) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        c.addView(this)
    }

    private fun tonalBtn(label: String, onClick: () -> Unit) = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(48)
        setBackgroundColor(color(R.color.surface_high))
        setTextColor(color(R.color.text))
        cornerRadius = dp(12)
        setOnClickListener { onClick() }
    }

    private fun outlinedBtn(label: String, onClick: () -> Unit) = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
    ).apply {
        text = label
        isAllCaps = false
        minimumHeight = dp(48)
        setTextColor(color(R.color.text))
        strokeColor = ColorStateList.valueOf(color(R.color.stroke))
        cornerRadius = dp(12)
        setOnClickListener { onClick() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)

    companion object {
        const val EXTRA_SECTION = "section"
        const val SECTION_PRIVACY = "privacy"
        const val SECTION_TERMS = "terms"
        const val SECTION_LICENSES = "licenses"
        const val SECTION_PERMISSIONS = "permissions"
        const val SECTION_SUPPORT = "support"
        const val SECTION_MODEL_POLICY = "model_policy"

        fun intent(context: Context, section: String): Intent =
            Intent(context, LegalInfoActivity::class.java).putExtra(EXTRA_SECTION, section)
    }
}
