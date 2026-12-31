package com.jarvis.assistant.call

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

/**
 * Local persistent configuration, per-contact rules, sanitized call summaries,
 * and recent caller history (kept strictly on-device with one-tap deletion).
 *
 * Security & privacy invariants:
 * - [autoAnswerEnabled] defaults to `false` and can ONLY be enabled through [setAutoAnswerExplicitly]
 *   with `explicitUserConsent = true` (never silently).
 * - Raw call audio is never stored on disk.
 */
class CallPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(v) = prefs.edit().putBoolean(KEY_ENABLED, v).apply()

    var mode: CallHandlingMode
        get() = CallHandlingMode.fromName(prefs.getString(KEY_MODE, CallHandlingMode.MANUAL.name))
        set(v) = prefs.edit().putString(KEY_MODE, v.name).apply()

    val autoAnswerEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ANSWER, false)

    /** Auto-answer requires explicit user opt-in; refuses silent activation. */
    fun setAutoAnswerExplicitly(enable: Boolean, explicitUserConsent: Boolean): Boolean {
        if (enable && !explicitUserConsent) return false
        prefs.edit().putBoolean(KEY_AUTO_ANSWER, enable).apply()
        return true
    }

    var unknownCallerScreeningEnabled: Boolean
        get() = prefs.getBoolean(KEY_UNKNOWN_SCREENING, true)
        set(v) = prefs.edit().putBoolean(KEY_UNKNOWN_SCREENING, v).apply()

    var savedContactsRule: CallerCategoryAction
        get() = CallerCategoryAction.fromName(prefs.getString(KEY_SAVED_RULE, CallerCategoryAction.RING_NORMALLY.name))
        set(v) = prefs.edit().putString(KEY_SAVED_RULE, v.name).apply()

    var unknownCallersRule: CallerCategoryAction
        get() = CallerCategoryAction.fromName(prefs.getString(KEY_UNKNOWN_RULE, CallerCategoryAction.SCREEN_AND_ASK.name))
        set(v) = prefs.edit().putString(KEY_UNKNOWN_RULE, v.name).apply()

    var askCallerName: Boolean
        get() = prefs.getBoolean(KEY_ASK_NAME, true)
        set(v) = prefs.edit().putBoolean(KEY_ASK_NAME, v).apply()

    var askCallerPurpose: Boolean
        get() = prefs.getBoolean(KEY_ASK_PURPOSE, true)
        set(v) = prefs.edit().putBoolean(KEY_ASK_PURPOSE, v).apply()

    var askCallerUrgency: Boolean
        get() = prefs.getBoolean(KEY_ASK_URGENCY, true)
        set(v) = prefs.edit().putBoolean(KEY_ASK_URGENCY, v).apply()

    var announceIncomingCalls: Boolean
        get() = prefs.getBoolean(KEY_ANNOUNCE_CALLS, true)
        set(v) = prefs.edit().putBoolean(KEY_ANNOUNCE_CALLS, v).apply()

    var callNotificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_CALL_NOTIFS, true)
        set(v) = prefs.edit().putBoolean(KEY_CALL_NOTIFS, v).apply()

    var callLanguage: String
        get() = prefs.getString(KEY_CALL_LANGUAGE, "hinglish").orEmpty().ifBlank { "hinglish" }
        set(v) = prefs.edit().putString(KEY_CALL_LANGUAGE, v.lowercase()).apply()

    var callVoiceId: String
        get() = prefs.getString(KEY_CALL_VOICE_ID, "").orEmpty()
        set(v) = prefs.edit().putString(KEY_CALL_VOICE_ID, v).apply()

    var maxScreeningSeconds: Int
        get() = prefs.getInt(KEY_MAX_SCREENING_SEC, 45).coerceIn(15, 120)
        set(v) = prefs.edit().putInt(KEY_MAX_SCREENING_SEC, v.coerceIn(15, 120)).apply()

    var quietHoursEnabled: Boolean
        get() = prefs.getBoolean(KEY_QUIET_ENABLED, false)
        set(v) = prefs.edit().putBoolean(KEY_QUIET_ENABLED, v).apply()

    var quietStartHour: Int
        get() = prefs.getInt(KEY_QUIET_START_H, 22).coerceIn(0, 23)
        set(v) = prefs.edit().putInt(KEY_QUIET_START_H, v.coerceIn(0, 23)).apply()

    var quietStartMinute: Int
        get() = prefs.getInt(KEY_QUIET_START_M, 0).coerceIn(0, 59)
        set(v) = prefs.edit().putInt(KEY_QUIET_START_M, v.coerceIn(0, 59)).apply()

    var quietEndHour: Int
        get() = prefs.getInt(KEY_QUIET_END_H, 7).coerceIn(0, 23)
        set(v) = prefs.edit().putInt(KEY_QUIET_END_H, v.coerceIn(0, 23)).apply()

    var quietEndMinute: Int
        get() = prefs.getInt(KEY_QUIET_END_M, 0).coerceIn(0, 59)
        set(v) = prefs.edit().putInt(KEY_QUIET_END_M, v.coerceIn(0, 59)).apply()

    var respectDnd: Boolean
        get() = prefs.getBoolean(KEY_RESPECT_DND, true)
        set(v) = prefs.edit().putBoolean(KEY_RESPECT_DND, v).apply()

    var emergencyBypassQuietHours: Boolean
        get() = prefs.getBoolean(KEY_EMERGENCY_BYPASS, true)
        set(v) = prefs.edit().putBoolean(KEY_EMERGENCY_BYPASS, v).apply()

    fun isInQuietHours(hour: Int, minute: Int): Boolean {
        if (!quietHoursEnabled) return false
        val current = hour * 60 + minute
        val start = quietStartHour * 60 + quietStartMinute
        val end = quietEndHour * 60 + quietEndMinute
        return if (start <= end) {
            current in start until end
        } else {
            current >= start || current < end
        }
    }

    fun isInQuietHoursNow(): Boolean {
        val cal = Calendar.getInstance()
        return isInQuietHours(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    @Synchronized
    fun selectedRules(): List<SelectedContactRule> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_SELECTED_RULES, "[]"))
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    SelectedContactRule(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        name = o.optString("name"),
                        phoneNumber = o.optString("phone"),
                        action = CallerCategoryAction.fromName(o.optString("action")),
                        isPriorityEmergency = o.optBoolean("priority", false),
                        customNote = o.optString("note"),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun saveSelectedRule(rule: SelectedContactRule) {
        val list = selectedRules().toMutableList()
        val idx = list.indexOfFirst { it.id == rule.id || (rule.phoneNumber.isNotBlank() && digitsKey(it.phoneNumber) == digitsKey(rule.phoneNumber)) }
        if (idx >= 0) list[idx] = rule else list.add(rule)
        writeSelectedRules(list)
    }

    @Synchronized
    fun removeSelectedRule(id: String) {
        writeSelectedRules(selectedRules().filterNot { it.id == id })
    }

    fun matchSelectedRule(number: String, name: String): SelectedContactRule? {
        val numKey = digitsKey(number)
        val cleanName = name.trim().lowercase()
        return selectedRules().firstOrNull { rule ->
            (numKey.isNotEmpty() && digitsKey(rule.phoneNumber) == numKey) ||
                (cleanName.isNotEmpty() && rule.name.trim().lowercase() == cleanName)
        }
    }

    private fun writeSelectedRules(rules: List<SelectedContactRule>) {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("phone", r.phoneNumber)
                    .put("action", r.action.name)
                    .put("priority", r.isPriorityEmergency)
                    .put("note", r.customNote)
            )
        }
        prefs.edit().putString(KEY_SELECTED_RULES, arr.toString()).apply()
    }

    @Synchronized
    fun recordCallActivity(record: CallActivityRecord) {
        val existing = activityHistory().toMutableList()
        existing.add(0, record)
        val trimmed = existing.take(MAX_HISTORY)
        val arr = JSONArray()
        trimmed.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("ts", r.timestamp)
                    .put("dir", r.direction.name)
                    .put("num", r.callerNumber)
                    .put("name", r.callerName)
                    .put("saved", r.isSavedContact)
                    .put("mode", r.modeUsed.name)
                    .put("outcome", r.outcome)
                    .put("dur", r.durationSeconds)
                    .put("pname", r.callerProvidedName)
                    .put("purpose", r.callerPurpose)
                    .put("urgency", r.urgency.name)
                    .put("msg", r.collectedMessage)
                    .put("summary", r.summary)
            )
        }
        prefs.edit()
            .putString(KEY_HISTORY, arr.toString())
            .putString(KEY_LAST_NUMBER, record.callerNumber)
            .putString(KEY_LAST_NAME, record.callerName.ifBlank { record.callerProvidedName })
            .putLong(KEY_LAST_TS, record.timestamp)
            .apply()
    }

    @Synchronized
    fun activityHistory(): List<CallActivityRecord> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_HISTORY, "[]"))
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    CallActivityRecord(
                        id = o.optString("id"),
                        timestamp = o.optLong("ts"),
                        direction = if (o.optString("dir") == CallDirection.OUTGOING.name) CallDirection.OUTGOING else CallDirection.INCOMING,
                        callerNumber = o.optString("num"),
                        callerName = o.optString("name"),
                        isSavedContact = o.optBoolean("saved", false),
                        modeUsed = CallHandlingMode.fromName(o.optString("mode")),
                        outcome = o.optString("outcome"),
                        durationSeconds = o.optInt("dur", 0),
                        callerProvidedName = o.optString("pname"),
                        callerPurpose = o.optString("purpose"),
                        urgency = CallUrgency.fromName(o.optString("urgency")),
                        collectedMessage = o.optString("msg"),
                        summary = o.optString("summary"),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun rememberLastCaller(number: String, name: String) {
        if (number.isBlank() && name.isBlank()) return
        prefs.edit()
            .putString(KEY_LAST_NUMBER, number)
            .putString(KEY_LAST_NAME, name)
            .putLong(KEY_LAST_TS, System.currentTimeMillis())
            .apply()
    }

    fun lastCaller(): Pair<String, String>? {
        val num = prefs.getString(KEY_LAST_NUMBER, "").orEmpty().trim()
        val name = prefs.getString(KEY_LAST_NAME, "").orEmpty().trim()
        if (num.isEmpty() && name.isEmpty()) return null
        return num to name
    }

    /** Deletes all stored call summaries, collected caller messages, and last-caller metadata. */
    @Synchronized
    fun clearCallData() {
        prefs.edit()
            .remove(KEY_HISTORY)
            .remove(KEY_LAST_NUMBER)
            .remove(KEY_LAST_NAME)
            .remove(KEY_LAST_TS)
            .apply()
    }

    fun snapshot(): CallConfig = CallConfig(
        enabled = enabled,
        mode = mode,
        autoAnswerEnabled = autoAnswerEnabled,
        unknownCallerScreeningEnabled = unknownCallerScreeningEnabled,
        savedContactsRule = savedContactsRule,
        unknownCallersRule = unknownCallersRule,
        askCallerName = askCallerName,
        askCallerPurpose = askCallerPurpose,
        askCallerUrgency = askCallerUrgency,
        announceIncomingCalls = announceIncomingCalls,
        callNotificationsEnabled = callNotificationsEnabled,
        callLanguage = callLanguage,
        callVoiceId = callVoiceId,
        maxScreeningSeconds = maxScreeningSeconds,
        quietHoursEnabled = quietHoursEnabled,
        quietStartHour = quietStartHour,
        quietStartMinute = quietStartMinute,
        quietEndHour = quietEndHour,
        quietEndMinute = quietEndMinute,
        respectDnd = respectDnd,
        emergencyBypassQuietHours = emergencyBypassQuietHours,
        selectedRules = selectedRules(),
    )

    companion object {
        private const val PREFS_NAME = "jarvis_call_assistant"
        private const val MAX_HISTORY = 100
        private const val KEY_ENABLED = "call_enabled"
        private const val KEY_MODE = "call_mode"
        private const val KEY_AUTO_ANSWER = "call_auto_answer"
        private const val KEY_UNKNOWN_SCREENING = "call_unknown_screening"
        private const val KEY_SAVED_RULE = "call_saved_rule"
        private const val KEY_UNKNOWN_RULE = "call_unknown_rule"
        private const val KEY_ASK_NAME = "call_ask_name"
        private const val KEY_ASK_PURPOSE = "call_ask_purpose"
        private const val KEY_ASK_URGENCY = "call_ask_urgency"
        private const val KEY_ANNOUNCE_CALLS = "call_announce"
        private const val KEY_CALL_NOTIFS = "call_notifs"
        private const val KEY_CALL_LANGUAGE = "call_language"
        private const val KEY_CALL_VOICE_ID = "call_voice_id"
        private const val KEY_MAX_SCREENING_SEC = "call_max_screening_sec"
        private const val KEY_QUIET_ENABLED = "call_quiet_enabled"
        private const val KEY_QUIET_START_H = "call_quiet_start_h"
        private const val KEY_QUIET_START_M = "call_quiet_start_m"
        private const val KEY_QUIET_END_H = "call_quiet_end_h"
        private const val KEY_QUIET_END_M = "call_quiet_end_m"
        private const val KEY_RESPECT_DND = "call_respect_dnd"
        private const val KEY_EMERGENCY_BYPASS = "call_emergency_bypass"
        private const val KEY_SELECTED_RULES = "call_selected_rules"
        private const val KEY_HISTORY = "call_history"
        private const val KEY_LAST_NUMBER = "call_last_number"
        private const val KEY_LAST_NAME = "call_last_name"
        private const val KEY_LAST_TS = "call_last_ts"

        fun digitsKey(phone: String): String = phone.filter { it.isDigit() }.takeLast(10)
    }
}
