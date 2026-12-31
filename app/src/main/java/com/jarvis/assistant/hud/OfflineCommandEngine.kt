package com.jarvis.assistant.hud

import android.content.Context
import android.content.Intent
import com.jarvis.assistant.router.AppEntry
import com.jarvis.assistant.router.AppMatcher
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

sealed class OfflineResult {
    data class Reply(
        val text: String,
        val fromCache: Boolean = false,
        val tag: String = "OFFLINE",
        val suggestionApp: AppEntry? = null,
    ) : OfflineResult()

    data class SwitchMode(val mode: PersonalityMode) : OfflineResult()
    data class StartWhatsApp(val command: WhatsAppCommand) : OfflineResult()
    data class OpenFilesPanel(val message: String) : OfflineResult()
}

/**
 * Offline-first command router covering:
 * - Personality mode voice/text switching
 * - WhatsApp command parsing (hands off to explicit confirmation flow)
 * - Maths evaluation (safe recursive-descent parser — no dynamic code eval)
 * - Time, date, battery, and memory reports
 * - Local SQLite notes
 * - File action shortcuts & trash access
 * - Fuzzy app matching ("Did you mean WhatsApp?")
 * - Local QA cache replay with honest offline indicator
 */
class OfflineCommandEngine(private val context: Context) {
    private val appContext = context.applicationContext
    private val qaCache get() = LocalQaCache.get(appContext)
    private val fileService get() = FileActionService(appContext)

    fun handle(
        raw: String,
        activeMode: PersonalityMode,
        telemetry: HudTelemetry,
        installedApps: List<AppEntry> = queryInstalledApps(),
    ): OfflineResult {
        val text = raw.trim()
        if (text.isEmpty()) return OfflineResult.Reply("Please say or type a command.", tag = "OFFLINE")

        // 1. Personality mode switching
        PersonalityMode.parseSwitchCommand(text)?.let { mode ->
            return OfflineResult.SwitchMode(mode)
        }

        // 2. WhatsApp action flow (confirmation required)
        WhatsAppFlow.parse(text)?.let { wa ->
            return OfflineResult.StartWhatsApp(wa)
        }

        val lower = text.lowercase(Locale.US).trim()

        // 3. Time / Date / Battery / Memory / System Report
        if (TIME_REGEX.matches(lower)) {
            val t = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
            return OfflineResult.Reply("It is $t.", tag = "TIME")
        }
        if (DATE_REGEX.matches(lower)) {
            val d = DateFormat.getDateInstance(DateFormat.FULL).format(Date())
            return OfflineResult.Reply("Today is $d.", tag = "DATE")
        }
        if (BATTERY_REGEX.matches(lower)) {
            val charge = if (telemetry.isCharging) " (charging)" else ""
            return OfflineResult.Reply("Battery is at ${telemetry.batteryPercent}%$charge.", tag = "POWER")
        }
        if (MEMORY_REGEX.matches(lower)) {
            return OfflineResult.Reply(
                "Memory usage: ${telemetry.memoryUsedPercent}% (${telemetry.availableRamMb} MB free of ${telemetry.totalRamMb} MB).",
                tag = "MEMORY",
            )
        }

        // 4. Maths (offline safe arithmetic parser)
        evalMathQuery(text)?.let { mathReply ->
            qaCache.saveQa(text, mathReply)
            return OfflineResult.Reply(mathReply, tag = "MATH")
        }

        // 5. Notes
        NOTE_SAVE.matchEntire(text)?.let { m ->
            val noteText = m.groupValues[1].trim()
            if (noteText.isNotEmpty()) {
                qaCache.addNote(noteText)
                return OfflineResult.Reply("Saved note offline: \"$noteText\".", tag = "NOTES")
            }
        }
        if (NOTE_LIST.matches(lower)) {
            val notes = qaCache.listNotes(10)
            return if (notes.isEmpty()) {
                OfflineResult.Reply("No offline notes yet. Say \"note: buy milk\" to save one.", tag = "NOTES")
            } else {
                val lines = notes.mapIndexed { i, n -> "${i + 1}. ${n.text}" }.joinToString("\n")
                OfflineResult.Reply("Offline notes:\n$lines", tag = "NOTES")
            }
        }
        if (NOTE_CLEAR.matches(lower)) {
            qaCache.clearNotes()
            return OfflineResult.Reply("All offline notes cleared.", tag = "NOTES")
        }

        // 6. Files & Trash shortcuts
        if (FILE_QUERY.matches(lower)) {
            val count = fileService.listWorkspaceFiles().size
            val trash = fileService.listTrash().size
            return OfflineResult.OpenFilesPanel("Files panel opened ($count files, $trash in trash).")
        }

        // 7. Phone app opening with fuzzy matching ("Did you mean WhatsApp?")
        OPEN_APP.matchEntire(text)?.let { m ->
            val target = m.groupValues[1].trim()
            return handleOpenApp(target, activeMode, installedApps)
        }

        // 8. Local QA Cache lookup (exact + fuzzy token replay)
        qaCache.lookupQa(text)?.let { hit ->
            val label = if (!telemetry.online) "OFFLINE CACHE" else "LOCAL CACHE"
            return OfflineResult.Reply(hit.answer, fromCache = true, tag = label)
        }

        // 9. Honest offline fallback
        val linkWord = if (telemetry.online) "online" else "offline"
        return OfflineResult.Reply(
            "Currently $linkWord with no cached answer for \"$text\". Try math (e.g. 24 * 15), time, \"note: ...\", \"open YouTube\", \"WhatsApp name: msg\", or \"switch to Spider mode\".",
            tag = if (telemetry.online) "LOCAL" else "OFFLINE",
        )
    }

    private fun handleOpenApp(
        rawTarget: String,
        activeMode: PersonalityMode,
        installed: List<AppEntry>,
    ): OfflineResult {
        val exact = AppMatcher.match(rawTarget, installed)
        if (exact.app != null && exact.how != "fuzzy" && exact.how != "sound") {
            val ok = launchApp(exact.app)
            return if (ok) {
                OfflineResult.Reply("${activeMode.acknowledgeOpen} Opening ${exact.app.label}.", tag = "PHONE")
            } else {
                OfflineResult.Reply("Could not launch ${exact.app.label} on this device.", tag = "PHONE")
            }
        }
        // Fuzzy match prompt: "Did you mean WhatsApp?"
        val fuzzyCandidate = exact.app ?: suggestBestApp(rawTarget, installed)
        if (fuzzyCandidate != null) {
            return OfflineResult.Reply(
                "Did you mean ${fuzzyCandidate.label}?",
                tag = "FUZZY",
                suggestionApp = fuzzyCandidate,
            )
        }
        if (exact.notInstalled != null) {
            return OfflineResult.Reply("${exact.notInstalled} does not appear to be installed.", tag = "PHONE")
        }
        return OfflineResult.Reply("Couldn't find an installed app matching \"$rawTarget\".", tag = "PHONE")
    }

    fun launchApp(app: AppEntry): Boolean = runCatching {
        val intent = appContext.packageManager.getLaunchIntentForPackage(app.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
        true
    }.getOrDefault(false)

    fun queryInstalledApps(): List<AppEntry> = runCatching {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0).map { ri ->
            AppEntry(
                label = ri.loadLabel(pm).toString(),
                packageName = ri.activityInfo.packageName,
                activity = ri.activityInfo.name,
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        private val TIME_REGEX = Regex("""^(?:what(?:'s| is) the time|time|current time|time kya hai|kitne baje hai[n]?)\??$""")
        private val DATE_REGEX = Regex("""^(?:what(?:'s| is) (?:the )?(?:date|day)|date|today'?s date|aaj ki date)\??$""")
        private val BATTERY_REGEX = Regex("""^(?:battery|power|battery level|battery percent|battery kitni hai)\??$""")
        private val MEMORY_REGEX = Regex("""^(?:memory|ram|mem|memory usage|ram usage)\??$""")
        private val NOTE_SAVE = Regex("""^(?:save\s+)?note\s*[:\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
        private val NOTE_LIST = Regex("""^(?:show|list|read|my)\s+notes?$|^notes$""")
        private val NOTE_CLEAR = Regex("""^(?:clear|delete)\s+(?:all\s+)?notes?$""")
        private val FILE_QUERY = Regex("""^(?:show|open|list)\s+(?:my\s+)?(?:files|trash|archives)$|^files$""")
        private val OPEN_APP = Regex("""^(?:open|launch|start)\s+(?:the\s+)?(.+?)(?:\s+app)?$""", RegexOption.IGNORE_CASE)

        /** Suggests the closest installed app via edit distance / phonetic match for "Did you mean ...?". */
        fun suggestBestApp(query: String, installed: List<AppEntry>): AppEntry? {
            val q = AppMatcher.cleanQuery(query).replace(" ", "")
            if (q.length < 3) return null
            val qSkeleton = AppMatcher.skeleton(q)
            val fallbackCatalog = listOf(
                AppEntry("WhatsApp", "com.whatsapp"),
                AppEntry("YouTube", "com.google.android.youtube"),
                AppEntry("Chrome", "com.android.chrome"),
                AppEntry("Instagram", "com.instagram.android"),
                AppEntry("Gmail", "com.google.android.gm"),
                AppEntry("Settings", "com.android.settings"),
            )
            val pool = if (installed.isNotEmpty()) installed else fallbackCatalog
            var best: AppEntry? = null
            var bestDist = Int.MAX_VALUE
            for (app in pool) {
                val lbl = app.label.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                val d = AppMatcher.editDistance(q, lbl)
                val maxAllowed = maxOf(2, lbl.length / 2)
                val soundsSame = qSkeleton.length >= 3 && AppMatcher.skeleton(lbl) == qSkeleton
                if ((d <= maxAllowed || soundsSame) && d < bestDist) {
                    bestDist = d
                    best = app
                }
            }
            return best
        }

        /** Safe recursive-descent math evaluator handling +, -, *, /, %, ^, (), sqrt(). */
        fun evalMathQuery(raw: String): String? {
            val cleaned = raw.lowercase(Locale.US)
                .replace(Regex("""^(?:what(?:'s| is)|calculate|calc|compute|solve|eval)\s+"""), "")
                .replace("×", "*")
                .replace("÷", "/")
                .replace("plus", "+")
                .replace("minus", "-")
                .replace("times", "*")
                .replace("multiplied by", "*")
                .replace("divided by", "/")
                .replace("?", "")
                .trim()
            if (cleaned.isEmpty() || !cleaned.any { it.isDigit() }) return null
            if (!Regex("""^[0-9+\-*/%^().\s]|sqrt""").containsMatchIn(cleaned)) return null
            val hasOp = cleaned.any { it in "+-*/^%" } || cleaned.contains("sqrt")
            if (!hasOp) return null
            val value = runCatching { MathParser(cleaned).parse() }.getOrNull() ?: return null
            if (value.isNaN() || value.isInfinite()) return null
            val formatted = if (abs(value - value.toLong()) < 1e-9) {
                value.toLong().toString()
            } else {
                String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
            }
            return "$cleaned = $formatted"
        }
    }

    private class MathParser(private val s: String) {
        private var pos = 0

        fun parse(): Double {
            val v = parseExpression()
            skipWs()
            if (pos != s.length) error("Unexpected trailing token")
            return v
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun eat(ch: Char): Boolean {
            skipWs()
            if (pos < s.length && s[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                x = when {
                    eat('*') -> x * parsePower()
                    eat('/') -> {
                        val d = parsePower()
                        if (d == 0.0) error("Division by zero")
                        x / d
                    }
                    eat('%') -> x % parsePower()
                    else -> return x
                }
            }
        }

        private fun parsePower(): Double {
            var x = parseFactor()
            if (eat('^')) x = x.pow(parsePower())
            return x
        }

        private fun parseFactor(): Double {
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()
            skipWs()
            if (s.startsWith("sqrt", pos)) {
                pos += 4
                val v = parseFactor()
                if (v < 0.0) error("Negative sqrt")
                return sqrt(v)
            }
            if (eat('(')) {
                val x = parseExpression()
                if (!eat(')')) error("Missing ')'")
                return x
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) error("Expected number")
            return s.substring(start, pos).toDouble()
        }
    }
}
