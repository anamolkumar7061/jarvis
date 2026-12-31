package com.jarvis.assistant.call

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.annotation.RequiresApi
import com.jarvis.assistant.contacts.ContactResolver

/**
 * Android 10+ (API 29+) pre-ringing Call Screening integration.
 *
 * Inspects incoming call details WITHOUT requiring the restricted `READ_CALL_LOG` permission
 * when the user grants Jarvis the optional Caller ID & Spam / Call Screening role (`ROLE_CALL_SCREENING`).
 * Note: Android's `CallScreeningService` intentionally does not grant raw carrier voice audio streams.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class JarvisCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val manager = JarvisPhoneCallManager.get(applicationContext)
        val config = manager.prefs.snapshot()

        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING || !config.enabled) {
            respondToCall(callDetails, CallResponse.Builder().setDisallowCall(false).build())
            return
        }

        val number = callDetails.handle?.schemeSpecificPart.orEmpty().trim()
        val contacts = ContactResolver(applicationContext)
        val targetDigits = CallPreferences.digitsKey(number)
        val matchedContact = if (contacts.hasContactsPermission() && targetDigits.length >= 6) {
            contacts.contacts().firstOrNull { c ->
                c.numbers.any { CallPreferences.digitsKey(it.number) == targetDigits }
            }
        } else null

        val resolvedName = matchedContact?.name.orEmpty()
        val evaluation = manager.evaluateIncomingRule(
            number = number,
            resolvedName = resolvedName,
            isSavedContact = matchedContact != null,
            config = config,
        )

        manager.onIncomingCallScreened(
            number = number,
            resolvedName = resolvedName,
            isSavedContact = matchedContact != null,
            evaluation = evaluation,
        )

        val response = when (evaluation.action) {
            CallerCategoryAction.SILENCE_OR_REJECT -> CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSilenceCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .build()
            CallerCategoryAction.COLLECT_MESSAGE,
            CallerCategoryAction.SCREEN_AND_ASK -> CallResponse.Builder()
                .setDisallowCall(false)
                .setSilenceCall(evaluation.suppressedByQuietHoursOrDnd)
                .build()
            else -> CallResponse.Builder()
                .setDisallowCall(false)
                .build()
        }
        respondToCall(callDetails, response)
    }
}
