package com.jarvis.assistant.call

import android.content.Context
import android.content.Intent
import com.jarvis.assistant.agent.SensitiveActions
import com.jarvis.assistant.router.FastCommand
import com.jarvis.assistant.ui.CallAssistantActivity
import com.jarvis.assistant.ui.CallSettingsActivity

/**
 * Parses and executes Hindi, Hinglish, and English voice commands for Call Assistant settings,
 * ensuring sensitive changes (like Automatic Mode or auto-handling rules) strictly require user confirmation.
 */
object CallVoiceCommandHandler {

    enum class SettingKind(val requiresConfirmation: Boolean) {
        ENABLE_AUTOMATIC_MODE(true),
        ENABLE_MANUAL_MODE(false),
        ENABLE_SMART_SCREENING_MODE(false),
        ENABLE_CUSTOM_MODE(false),
        ENABLE_UNKNOWN_SCREENING(false),
        DISABLE_CALL_SCREENING(false),
        AUTO_HANDLE_SAVED_CONTACTS(true),
        NOTIFY_EVERY_UNKNOWN_CALLER(false),
        OPEN_CALL_SETTINGS(false),
        DISABLE_CALL_ASSISTANT(false),
        ENABLE_CALL_ASSISTANT(false),
    }

    enum class CallActionKind { ANSWER, REJECT, END }

    fun parse(clean: String): FastCommand? {
        val t = clean.trim().lowercase().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return null

        // Live call actions
        when {
            Regex("""^(?:answer|pick up|accept|receive)(?: the| this)?(?: incoming)? call$|^(?:call )?(?:uthao|utha lo|pick karo|receive karo)$""").matches(t) ->
                return FastCommand.CallControl(CallActionKind.ANSWER)
            Regex("""^(?:reject|decline|cut|ignore)(?: the| this)?(?: incoming)? call$|^call (?:kaato|kat do|kaat do|reject karo|decline karo)$""").matches(t) ->
                return FastCommand.CallControl(CallActionKind.REJECT)
            Regex("""^(?:end|hang up|disconnect)(?: the| this)? call$|^call (?:band karo|end karo|disconnect karo)$""").matches(t) ->
                return FastCommand.CallControl(CallActionKind.END)
        }

        // Outgoing callback & call history commands
        if (Regex("""^(?:call back (?:the )?last caller|last caller ko call(?: back)? karo|pichle caller ko call karo|callback last caller)$""").matches(t)) {
            return FastCommand.CallBackLastCaller
        }
        Regex("""^call history (?:mein|me) se (.+?) ko call(?: karo| lagao)?$""").matchEntire(t)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotBlank()) return FastCommand.CallFromHistory(q)
        }
        Regex("""^(?:call|dial) (.+?) from (?:my )?(?:call )?history$""").matchEntire(t)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotBlank()) return FastCommand.CallFromHistory(q)
        }

        // Call settings voice controls (Hindi / Hinglish / English)
        return when {
            Regex("""^(?:call settings?(?: page| screen)?|call assistant(?: settings?)?) (?:dikhao|kholo|open karo)$|^(?:open|show) (?:my )?(?:call settings?|call assistant)$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.OPEN_CALL_SETTINGS)

            Regex("""^(?:automatic call mode|call automatic mode)(?: ko)? (?:on|enable|start|chalu)(?: kar do| karo)?$|^(?:turn on|enable|switch to) automatic call mode$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.ENABLE_AUTOMATIC_MODE)

            Regex("""^(?:manual call mode|manual mode)(?: ko)? (?:on|enable|start|chalu)(?: kar do| karo)?$|^(?:turn on|enable|switch to) manual(?: call)? mode$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.ENABLE_MANUAL_MODE)

            Regex("""^(?:smart screening(?: call)? mode|smart call screening)(?: ko)? (?:on|enable|start|chalu)(?: kar do| karo)?$|^(?:turn on|enable|switch to) smart(?: call)? screening(?: mode)?$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.ENABLE_SMART_SCREENING_MODE)

            Regex("""^(?:custom call mode|custom call rules mode)(?: ko)? (?:on|enable|start|chalu)(?: kar do| karo)?$|^(?:turn on|enable|switch to) custom call mode$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.ENABLE_CUSTOM_MODE)

            Regex("""^unknown callers? ko screen(?: karo| kar do)?$|^(?:screen unknown callers|enable unknown caller screening|turn on unknown caller screening)$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.ENABLE_UNKNOWN_SCREENING)

            Regex("""^call screening (?:band|off|disable|stop)(?: kar do| karo)?$|^(?:turn off|disable|stop) call screening$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.DISABLE_CALL_SCREENING)

            Regex("""^(?:mere )?saved contacts ki calls? automatically handle(?: karo| kar do)?$|^automatically handle saved contacts?(?: calls?)?$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.AUTO_HANDLE_SAVED_CONTACTS)

            Regex("""^(?:mujhe )?(?:har )?unknown caller ki notification bhejo$|^(?:notify me (?:on|for) )?(?:every )?unknown callers?$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.NOTIFY_EVERY_UNKNOWN_CALLER)

            Regex("""^call assistant (?:temporarily )?(?:disable|off|band)(?: kar do| karo)?$|^(?:temporarily )?(?:disable|turn off) call assistant$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.DISABLE_CALL_ASSISTANT)

            Regex("""^call assistant (?:enable|on|chalu)(?: kar do| karo)?$|^enable call assistant$|^turn on call assistant$""").matches(t) ->
                FastCommand.CallSetting(SettingKind.ENABLE_CALL_ASSISTANT)

            else -> null
        }
    }

    fun executeSetting(
        context: Context,
        kind: SettingKind,
        asker: ((String) -> String?)?,
        openActivity: (Intent) -> Boolean,
    ): Pair<Boolean, String> {
        val prefs = CallPreferences(context)
        if (kind.requiresConfirmation) {
            val question = when (kind) {
                SettingKind.ENABLE_AUTOMATIC_MODE ->
                    "Switching Call Assistant to Automatic Mode lets Jarvis execute saved call rules automatically. Confirm?"
                SettingKind.AUTO_HANDLE_SAVED_CONTACTS ->
                    "Allow Jarvis to handle incoming calls from saved contacts automatically according to your call rules? Confirm?"
                else -> "Confirm changing your call settings?"
            }
            if (asker == null) {
                return false to "Please confirm this sensitive call setting change inside Call Settings."
            }
            val answer = asker(question)
            if (!SensitiveActions.isYes(answer)) {
                return true to "Okay, I didn't change your call settings."
            }
        }

        return when (kind) {
            SettingKind.ENABLE_AUTOMATIC_MODE -> {
                prefs.enabled = true
                prefs.mode = CallHandlingMode.AUTOMATIC
                true to "Call Assistant is now in Automatic Mode using your saved rules. Auto-answer remains ${if (prefs.autoAnswerEnabled) "enabled" else "off unless you enable it explicitly"}."
            }
            SettingKind.ENABLE_MANUAL_MODE -> {
                prefs.enabled = true
                prefs.mode = CallHandlingMode.MANUAL
                true to "Call Assistant switched to Manual Mode. I won't auto-answer any calls."
            }
            SettingKind.ENABLE_SMART_SCREENING_MODE -> {
                prefs.enabled = true
                prefs.mode = CallHandlingMode.SMART_SCREENING
                true to "Smart Screening Mode enabled. Unknown callers will be screened when Call Screening permissions/roles are active."
            }
            SettingKind.ENABLE_CUSTOM_MODE -> {
                prefs.enabled = true
                prefs.mode = CallHandlingMode.CUSTOM
                true to "Custom Call Rules Mode enabled."
            }
            SettingKind.ENABLE_UNKNOWN_SCREENING -> {
                prefs.enabled = true
                prefs.unknownCallerScreeningEnabled = true
                prefs.unknownCallersRule = CallerCategoryAction.SCREEN_AND_ASK
                if (prefs.mode == CallHandlingMode.MANUAL) prefs.mode = CallHandlingMode.SMART_SCREENING
                true to "Unknown caller screening is now enabled."
            }
            SettingKind.DISABLE_CALL_SCREENING -> {
                prefs.unknownCallerScreeningEnabled = false
                if (prefs.mode == CallHandlingMode.SMART_SCREENING) prefs.mode = CallHandlingMode.MANUAL
                true to "Call screening has been turned off."
            }
            SettingKind.AUTO_HANDLE_SAVED_CONTACTS -> {
                prefs.enabled = true
                prefs.savedContactsRule = CallerCategoryAction.ANNOUNCE_ONLY
                if (prefs.mode == CallHandlingMode.MANUAL) prefs.mode = CallHandlingMode.CUSTOM
                true to "Saved contacts will now follow your automatic call rule (${prefs.savedContactsRule.label})."
            }
            SettingKind.NOTIFY_EVERY_UNKNOWN_CALLER -> {
                prefs.enabled = true
                prefs.callNotificationsEnabled = true
                prefs.unknownCallerScreeningEnabled = true
                true to "Notifications for unknown callers are enabled."
            }
            SettingKind.OPEN_CALL_SETTINGS -> {
                val ok = openActivity(Intent(context, CallSettingsActivity::class.java)) ||
                    openActivity(Intent(context, CallAssistantActivity::class.java))
                ok to if (ok) "Opening Call Assistant settings." else "Couldn't open Call Settings."
            }
            SettingKind.DISABLE_CALL_ASSISTANT -> {
                prefs.enabled = false
                true to "Call Assistant has been temporarily disabled. Your regular Phone app will handle calls."
            }
            SettingKind.ENABLE_CALL_ASSISTANT -> {
                prefs.enabled = true
                true to "Call Assistant enabled in ${prefs.mode.shortLabel} mode."
            }
        }
    }
}
