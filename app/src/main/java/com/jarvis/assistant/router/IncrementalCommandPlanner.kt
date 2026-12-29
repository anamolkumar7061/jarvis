package com.jarvis.assistant.router

import com.jarvis.assistant.voice.VoiceInput

/**
 * Which commands may run from a partial transcript, while the user is still speaking.
 *
 * Only harmless actions are allowed: opening an app, torch, volume, media controls, camera and the time/date/battery
 * question. Calling, messaging, deleting, paying, typing, tapping and everything that goes through a language model or
 * the screen controller always waits for the final sentence (and its normal confirmations).
 */
object IncrementalCommands {
    /** Words that mean an action can change something outside the phone's immediate, reversible state. */
    private val SENSITIVE = setOf(
        "call", "dial", "ring", "message", "messages", "msg", "sms", "send", "text", "reply", "forward",
        "delete", "remove", "uninstall", "erase", "clear", "pay", "payment", "transfer", "order", "book", "buy",
        "purchase", "checkout", "subscribe", "unsubscribe", "tweet", "email", "mail", "record", "factory", "reset",
        "format", "bhejo", "bhej", "bhejna", "hatao", "hata", "mitao", "paise", "paisa", "pemant",
        // Devanagari words that Lexicon leaves as they are.
        "भेजो", "भेज", "हटाओ", "मिटाओ", "पैसे", "पेमेंट", "मैसेज", "संदेश",
    )

    /** True when [text] contains a word for a sensitive action. Word-exact, so "next" is not "text". */
    fun containsSensitive(text: String): Boolean =
        text.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}']+"))
            .any { it.isNotEmpty() && it in SENSITIVE }

    /** Only safe, instantly reversible commands may run before the user has finished the sentence. */
    fun isSafe(command: FastCommand?): Boolean = when (command) {
        is FastCommand.OpenApp -> !containsSensitive(command.query)
        is FastCommand.OpenInstalledApp -> true
        is FastCommand.Flashlight -> true
        is FastCommand.Volume -> true
        is FastCommand.Media -> true
        is FastCommand.Ask -> true
        FastCommand.OpenCamera -> true
        else -> false
    }

    /** True for a command that drives an app on the screen rather than only changing a device setting. */
    fun opensSomething(command: FastCommand): Boolean = command is FastCommand.OpenApp ||
        command is FastCommand.OpenInstalledApp || command is FastCommand.OpenCamera
}

/**
 * Turns a growing partial transcript into commands that can already be executed, in spoken order.
 *
 * - A step followed by a connector ("YouTube खोलो और …", "open YouTube and …") is complete and runs immediately.
 * - The last step without a connector waits until it has been unchanged for [settleMs], so "open YouTube" doesn't run
 *   just before "Music" arrives and changes the app to YouTube Music. The service calls again after the settle delay.
 * - A correction ("… नहीं …", "… no …", "… actually …") discards what came before the marker (if it has not run yet)
 *   and plans from what follows it; a trailing "नहीं/नहीं." retracts the request.
 * - A stop word ("रुको", "ruko", "stop", "चुप", "cancel") stops immediately: nothing planned before it runs, and text
 *   after it counts as a new command.
 * - Call, message, delete, payment and every non-safe command are never returned from [onPartial]; [onFinal] hands
 *   them (and anything after an executed safe prefix) back as [FinalPlan.remainder] for the normal pipeline with its
 *   confirmations.
 *
 * Pure Kotlin: no Android classes, times are passed in, so all of it is unit-tested on the JVM.
 */
class IncrementalCommandPlanner(
    private val parse: (String) -> FastCommand? = { FastCommandRouter.parse(it) },
    private val settleMs: Long = DEFAULT_SETTLE_MS,
) {
    data class PlannedCommand(val step: String, val command: FastCommand)

    data class PartialPlan(
        val execute: List<PlannedCommand> = emptyList(),
        val stop: Boolean = false,
        /** Wait this long before asking again with the same text (a complete trailing safe command is settling). */
        val settleInMs: Long? = null,
    )

    data class FinalPlan(
        /** Safe commands that have not run yet and should run now, in order. */
        val execute: List<PlannedCommand> = emptyList(),
        /** Text the normal pipeline must handle (unsafe/unknown steps); null when everything was handled here. */
        val remainder: String? = null,
        val stop: Boolean = false,
        /** The request was retracted ("... nahi" with nothing after it). */
        val cancelled: Boolean = false,
        /** Every command already executed early during this sentence, in order. */
        val executed: List<PlannedCommand> = emptyList(),
    )

    private var executed = mutableListOf<PlannedCommand>()
    private var segmentKey: String? = null
    private var lastSignaledStop: String? = null
    private var lastNormalized: String? = null
    private var lastChangeAt = 0L

    /**
     * Feeds the transcript heard so far. Returns only newly committed safe commands; safe commands already returned
     * earlier are never returned again, even if the partial text is delivered repeatedly.
     */
    fun onPartial(raw: String, nowMs: Long): PartialPlan {
        val seg = segment(raw)
        if (seg.key != segmentKey) {
            segmentKey = seg.key
            executed.clear()
        }
        if (seg.normalized != lastNormalized) {
            lastNormalized = seg.normalized
            lastChangeAt = nowMs
        }
        var stop = false
        if (seg.stop && seg.stopKey != lastSignaledStop) {
            stop = true
            lastSignaledStop = seg.stopKey
        }
        if (seg.active.isEmpty()) return PartialPlan(stop = stop)

        val parts = splitParts(seg.active)
        if (parts.parts.isEmpty()) return PartialPlan(stop = stop)
        alignExecuted(parts.parts)
        // Steps before a connector are finished; the last step without a trailing connector is still being spoken.
        val confirmed = if (parts.trailingSeparator) parts.parts.size else parts.parts.size - 1
        val toRun = mutableListOf<PlannedCommand>()
        var settle: Long? = null
        var i = executed.size
        while (i < parts.parts.size) {
            val step = parts.parts[i]
            val command = safeCommand(step) ?: break
            val boundary = i < confirmed
            if (!boundary) {
                if (i != parts.parts.lastIndex) break
                val elapsed = nowMs - lastChangeAt
                if (elapsed < settleMs) {
                    settle = (settleMs - elapsed).coerceAtLeast(1L)
                    break
                }
            }
            toRun += PlannedCommand(step, command)
            i++
        }
        if (toRun.isNotEmpty()) executed.addAll(toRun)
        return PartialPlan(execute = toRun, stop = stop, settleInMs = settle)
    }

    /**
     * Ends the sentence. [FinalPlan.execute] contains safe commands that have not run yet, [FinalPlan.remainder] the
     * text that still needs the normal pipeline. Nothing already run early is repeated.
     */
    fun onFinal(raw: String, nowMs: Long): FinalPlan {
        val seg = segment(raw)
        if (seg.key != segmentKey) {
            segmentKey = seg.key
            executed.clear()
        }
        val snapshot = executed.toList()
        if (seg.active.isEmpty()) {
            return FinalPlan(stop = seg.stop, cancelled = seg.cancelled, executed = snapshot)
        }
        val parts = splitParts(seg.active)
        // A trailing connector ("... aur") changes nothing in the final text.
        val candidate = if (parts.trailingSeparator && parts.parts.isNotEmpty()) parts.parts.joinToString(" and ")
        else seg.active

        // The whole sentence as one command first: this keeps special combined commands such as
        // "open YouTube and play X" (PlayYouTube) intact.
        val whole = parse(candidate)
        if (whole != null) {
            val safe = IncrementalCommands.isSafe(whole) && !IncrementalCommands.containsSensitive(candidate)
            if (safe) {
                if (executed.any { it.command == whole }) {
                    return FinalPlan(stop = seg.stop, executed = snapshot)
                }
                val command = PlannedCommand(candidate, whole)
                executed.add(command)
                return FinalPlan(execute = listOf(command), stop = seg.stop, executed = executed.toList())
            }
            // Non-safe or model/phone-control request: hand the whole sentence to the normal pipeline. Early safe
            // steps already happened (for example opening YouTube before PlayYouTube searches in it).
            return FinalPlan(remainder = candidate, stop = seg.stop, executed = snapshot)
        }

        if (parts.parts.isEmpty()) {
            return FinalPlan(remainder = seg.active, stop = seg.stop, executed = snapshot)
        }
        alignExecuted(parts.parts)
        val toRun = mutableListOf<PlannedCommand>()
        var i = executed.size
        while (i < parts.parts.size) {
            val command = safeCommand(parts.parts[i]) ?: break
            toRun += PlannedCommand(parts.parts[i], command)
            i++
        }
        if (toRun.isNotEmpty()) executed.addAll(toRun)
        val remainder = when {
            i < parts.parts.size && i == 0 -> seg.active // nothing ran: keep the user's exact sentence for the model
            i < parts.parts.size -> parts.parts.drop(i).joinToString(" and ")
            else -> null
        }
        return FinalPlan(execute = toRun, remainder = remainder, stop = seg.stop, executed = executed.toList())
    }

    private fun safeCommand(step: String): FastCommand? {
        if (IncrementalCommands.containsSensitive(step)) return null
        val command = parse(step) ?: return null
        return command.takeIf { IncrementalCommands.isSafe(it) }
    }

    /** Drops early-executed steps that no longer match the (possibly revised) transcript prefix. */
    private fun alignExecuted(parts: List<String>) {
        var keep = 0
        while (keep < executed.size && keep < parts.size) {
            val command = safeCommand(parts[keep])
            if (command != null && command == executed[keep].command) keep++ else break
        }
        if (keep < executed.size) executed = executed.subList(0, keep).toMutableList()
    }

    // ---- Segmentation: stop words, corrections, connectors ----

    private data class Segment(
        val normalized: String,
        val active: String,
        val stop: Boolean,
        val stopKey: String?,
        val cancelled: Boolean,
        val key: String,
    )

    private data class StopHit(
        val rest: List<List<String>>,
        val suffixInClause: List<String>,
        val key: String,
    )

    private data class ClauseSplit(val clauses: List<List<String>>, val trailingSeparator: Boolean)

    private data class Parts(val parts: List<String>, val trailingSeparator: Boolean)

    private fun segment(raw: String): Segment {
        val prepared = raw.replace(COMMA, " and ")
        val norm = Lexicon.clean(prepared)
        if (norm.isBlank()) return Segment("", "", false, null, false, "")
        val tokens = norm.split(' ').filter { it.isNotEmpty() }
        val clauses = splitClauses(tokens)
        val stopHit = findStop(clauses.clauses)
        val activeBase: List<String>
        if (stopHit == null) {
            activeBase = tokens
        } else {
            activeBase = buildList {
                addAll(stopHit.suffixInClause)
                for (clause in stopHit.rest) {
                    if (clause.isEmpty()) continue
                    if (isNotEmpty()) add("and")
                    addAll(clause)
                }
            }
        }
        if (activeBase.isEmpty()) {
            return Segment(norm, "", stopHit != null, stopHit?.key, false,
                key = "${stopHit?.key.orEmpty()}#")
        }
        val activeText = activeBase.joinToString(" ")
        val correction = findCorrection(activeBase)
        if (correction == null) {
            return Segment(norm, activeText, stopHit != null, stopHit?.key, false,
                key = "${stopHit?.key.orEmpty()}#")
        }
        val correctionKey = activeBase.take(correction.end).joinToString(" ")
        val active = correction.suffix.joinToString(" ")
        return Segment(
            normalized = norm,
            active = active,
            stop = stopHit != null,
            stopKey = stopHit?.key,
            cancelled = correction.retract,
            key = "${stopHit?.key.orEmpty()}#$correctionKey",
        )
    }

    private data class CorrectionHit(val end: Int, val suffix: List<String>, val retract: Boolean)

    private fun findCorrection(tokens: List<String>): CorrectionHit? {
        var last: CorrectionHit? = null
        var i = 0
        while (i < tokens.size) {
            val len = correctionMarkerLength(tokens, i)
            if (len > 0) {
                val suffix = tokens.drop(i + len)
                if (suffix.isNotEmpty()) {
                    val before = tokens.take(i)
                    val beforeText = before.joinToString(" ")
                    val suffixText = suffix.joinToString(" ")
                    // Only a correction when it replaces something command-like or introduces a command; this keeps
                    // ordinary chat ("there is no milk", "what actually happened") intact. An already-executed early
                    // step counts only when it is the thing right before the marker.
                    val beforeIsCommand = before.isNotEmpty() && parse(beforeText) != null
                    val suffixIsCommand = isActionPhrase(suffixText)
                    val replacesExecuted = executed.isNotEmpty() && beforeText.endsWith(executed.last().step)
                    if (beforeIsCommand || suffixIsCommand || replacesExecuted) {
                        last = CorrectionHit(i + len, suffix, retract = false)
                    }
                }
                i += len
            } else {
                i++
            }
        }
        if (last != null) return last
        // "... youtube kholo nahi": a trailing "no/nahi" after a complete command retracts it.
        if (tokens.size >= 2 && tokens.last() in TRAILING_RETRACTIONS) {
            val before = tokens.dropLast(1).joinToString(" ")
            if (parse(before) != null) {
                return CorrectionHit(tokens.size, emptyList(), retract = true)
            }
        }
        return null
    }

    private fun correctionMarkerLength(tokens: List<String>, i: Int): Int {
        if (i + 1 < tokens.size) {
            val two = tokens[i] + " " + tokens[i + 1]
            if (two in TWO_WORD_CORRECTIONS) return 2
        }
        return if (tokens[i] in ONE_WORD_CORRECTIONS) 1 else 0
    }

    private fun findStop(clauses: List<List<String>>): StopHit? {
        for ((index, clause) in clauses.withIndex()) {
            if (clause.isEmpty()) continue
            // A real command that happens to contain a stop word: "music stop" pauses, "torch band karo" turns it off.
            // An "open app" whose name swallowed a stop word ("ruko chrome kholo" -> OpenApp("roko chrome")) is not
            // trusted as a real command; the stop word must win.
            val parsed = parse(clause.joinToString(" "))
            if (parsed != null && !(parsed is FastCommand.OpenApp && containsStopWord(parsed.query))) continue
            // A stop phrase at the start of the clause ("ruko", "stop karo", "band karo ...") — text after it is new.
            for (len in minOf(3, clause.size) downTo 1) {
                val prefix = clause.subList(0, len).joinToString(" ")
                if (VoiceInput.isStopCommand(prefix)) {
                    val key = clauses.take(index + 1).flatten().let { all ->
                        all.take(all.size - clause.size + len).joinToString(" ")
                    }
                    return StopHit(clauses.drop(index + 1), clause.drop(len), key)
                }
            }
            // A stop phrase at the end of the clause ("youtube kholo ruko") — what came before it is abandoned.
            for (len in minOf(3, clause.size - 1) downTo 1) {
                val suffix = clause.subList(clause.size - len, clause.size).joinToString(" ")
                if (VoiceInput.isStopCommand(suffix)) {
                    val key = clauses.take(index + 1).flatten().joinToString(" ")
                    return StopHit(clauses.drop(index + 1), emptyList(), key)
                }
            }
        }
        return null
    }

    private fun containsStopWord(text: String): Boolean =
        text.split(' ').any { it.isNotEmpty() && it in VoiceInput.STOP_WORDS }

    private fun isActionPhrase(text: String): Boolean {
        if (parse(text) != null) return true
        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        return words.first() in ACTION_VERBS || words.last() in HINGLISH_VERBS
    }

    private fun splitParts(active: String): Parts {
        val split = splitClauses(active.split(' ').filter { it.isNotEmpty() })
        val parts = split.clauses.map { it.joinToString(" ") }.filter { it.isNotEmpty() }
        return Parts(parts, split.trailingSeparator)
    }

    private fun splitClauses(tokens: List<String>): ClauseSplit {
        val clauses = mutableListOf<MutableList<String>>()
        var current = mutableListOf<String>()
        var trailing = false
        var i = 0
        while (i < tokens.size) {
            val sep = separatorLength(tokens, i)
            if (sep > 0) {
                if (current.isNotEmpty()) {
                    clauses += current
                    current = mutableListOf()
                }
                i += sep
                if (i >= tokens.size) trailing = true
            } else {
                current.add(tokens[i])
                i++
            }
        }
        if (current.isNotEmpty()) clauses += current
        return ClauseSplit(clauses, trailing)
    }

    private fun separatorLength(tokens: List<String>, i: Int): Int {
        if (i + 1 < tokens.size) {
            val two = tokens[i] + " " + tokens[i + 1]
            if (two in TWO_WORD_SEPARATORS) return 2
        }
        return if (tokens[i] in ONE_WORD_SEPARATORS) 1 else 0
    }

    companion object {
        /** How long the last step must stay unchanged before it runs without a connector after it. */
        const val DEFAULT_SETTLE_MS = 350L

        private val COMMA = Regex(""",(?!\d)""")
        private val ONE_WORD_SEPARATORS = setOf(
            "and", "then", "also", "aur", "phir", "fir", "तथा", "और", "फिर",
        )
        private val TWO_WORD_SEPARATORS = setOf(
            "and then", "and also", "after that", "uske baad", "uske bad", "उसके बाद", "फिर से",
        )
        private val ONE_WORD_CORRECTIONS = setOf(
            "nahi", "नहीं", "नही", "no", "nope", "actually", "instead", "sorry", "galat", "गलत",
            "balki", "बल्कि", "rather", "correction", "सॉरी",
        )
        private val TWO_WORD_CORRECTIONS = setOf("i mean", "i meant")
        private val TRAILING_RETRACTIONS = setOf("nahi", "नहीं", "नही", "no", "nope", "galat", "गलत")

        /** Words that start an English step (same idea as [MultiStep]). */
        private val ACTION_VERBS = setOf(
            "open", "launch", "start", "close", "exit", "search", "find", "look", "google", "play", "watch", "pause",
            "stop", "skip", "tap", "click", "press", "select", "choose", "type", "enter", "send", "text", "message",
            "call", "dial", "set", "turn", "switch", "enable", "disable", "increase", "decrease", "raise", "lower",
            "reduce", "mute", "unmute", "go", "scroll", "swipe", "take", "show", "read", "check", "subscribe", "like",
            "share", "download", "install", "add", "remove", "delete", "copy", "paste", "reply", "navigate", "put",
            "make", "create", "write", "record", "lock", "unlock", "save", "book", "order", "move", "change", "pick",
            "volume", "torch", "flashlight", "music",
        )

        /** Verbs that end a Hinglish/Hindi step. */
        private val HINGLISH_VERBS = setOf(
            "kholo", "karo", "chalao", "bajao", "lagao", "dhundo", "dhoondo", "khojo", "bhejo", "dabao", "badhao",
            "ghatao", "band", "dikhao", "likho", "bado", "rakho", "hatao", "jalao", "bujhao", "chalu",
        )
    }
}
