package com.jarvis.assistant.hud

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import java.net.URLEncoder

data class WhatsAppCommand(
    val contactName: String,
    val message: String,
)

enum class WhatsAppStep(val label: String) {
    PARSING("Parsing message details"),
    OPENING_CHAT("Opening chat"),
    PREPARING_MESSAGE("Preparing message"),
    AWAITING_CONFIRMATION("Waiting for your confirmation"),
    OPENED_IN_WHATSAPP("Opened in WhatsApp for send"),
    CANCELLED("Cancelled — nothing sent"),
}

data class WhatsAppFlowState(
    val command: WhatsAppCommand,
    val step: WhatsAppStep,
    val completedSteps: List<String> = emptyList(),
    val error: String? = null,
)

/**
 * Parses WhatsApp commands such as "WhatsApp bhai: kal milte hain" and drives an
 * explicit confirmation step flow so messages are never sent silently.
 */
object WhatsAppFlow {
    private val PATTERNS = listOf(
        // "WhatsApp bhai: kal milte hain" or "whatsapp mom - hello"
        Regex("""^\s*(?:send\s+)?whats\s*app\s+(?:to\s+)?([^:\-\n]{1,40})\s*[:\-]\s*(.+?)\s*$""", RegexOption.IGNORE_CASE),
        // "send whatsapp message to bhai saying kal milte hain"
        Regex("""^\s*(?:send\s+)?(?:a\s+)?whats\s*app\s+(?:message\s+)?to\s+(.{1,40}?)\s+(?:saying|that|message|msg)\s+(.+?)\s*$""", RegexOption.IGNORE_CASE),
        // "message bhai on whatsapp: kal milte hain"
        Regex("""^\s*(?:message|msg|text)\s+(.{1,40}?)\s+on\s+whats\s*app\s*[:\-]?\s+(.+?)\s*$""", RegexOption.IGNORE_CASE),
        // "bhai ko whatsapp karo kal milte hain"
        Regex("""^\s*(.{1,40}?)\s+ko\s+whats\s*app\s+(?:karo|kar\s+do|bhejo|msg\s+karo)\s*[:\-]?\s*(.+?)\s*$""", RegexOption.IGNORE_CASE),
    )

    fun parse(raw: String): WhatsAppCommand? {
        val text = raw.trim()
        for (regex in PATTERNS) {
            val m = regex.matchEntire(text) ?: continue
            val contact = m.groupValues[1].trim().trimEnd(',', '.')
            val msg = m.groupValues[2].trim()
            if (contact.isNotEmpty() && msg.isNotEmpty()) {
                return WhatsAppCommand(contactName = contact, message = msg)
            }
        }
        return null
    }

    fun startFlow(command: WhatsAppCommand): WhatsAppFlowState = WhatsAppFlowState(
        command = command,
        step = WhatsAppStep.AWAITING_CONFIRMATION,
        completedSteps = listOf(
            "Parsed recipient: ${command.contactName}",
            "Opening ${command.contactName}'s chat (preview)",
            "Prepared message: \"${command.message.take(80)}\"",
        ),
    )

    fun isWhatsAppInstalled(context: Context): Boolean {
        val pm = context.packageManager
        return listOf("com.whatsapp", "com.whatsapp.w4b").any { pkg ->
            runCatching {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
            }.isSuccess
        }
    }

    /**
     * Opens WhatsApp's official share/compose screen with the prefilled message ONLY after
     * explicit user confirmation. Does not bypass Android or WhatsApp send controls.
     */
    fun launchConfirmed(context: Context, command: WhatsAppCommand): Result<String> = runCatching {
        val pkg = when {
            isPkgInstalled(context, "com.whatsapp") -> "com.whatsapp"
            isPkgInstalled(context, "com.whatsapp.w4b") -> "com.whatsapp.w4b"
            else -> null
        }
        val cleanDigits = command.contactName.filter { it.isDigit() || it == '+' }
        val isPhone = cleanDigits.count { it.isDigit() } >= 7
        val intent = if (isPhone) {
            val encoded = URLEncoder.encode(command.message, Charsets.UTF_8.name())
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${cleanDigits.removePrefix("+")}?text=$encoded")).apply {
                if (pkg != null) setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, command.message)
                if (pkg != null) setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (pkg == null) {
            // Fall back cleanly to system chooser if WhatsApp is not installed.
            val chooser = Intent.createChooser(intent, "Send message to ${command.contactName}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            "WhatsApp not installed — opened share sheet for ${command.contactName}."
        } else {
            context.startActivity(intent)
            if (isPhone) "Opened ${command.contactName}'s WhatsApp chat with draft ready."
            else "Opened WhatsApp compose screen — pick ${command.contactName} to send."
        }
    }

    private fun isPkgInstalled(context: Context, pkg: String): Boolean = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(pkg, 0)
    }.isSuccess
}
