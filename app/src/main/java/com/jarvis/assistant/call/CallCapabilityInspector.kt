package com.jarvis.assistant.call

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.telecom.TelecomManager

/**
 * Inspects real runtime permissions, system roles ([RoleManager]), Android SDK capabilities,
 * and hardware/OS boundaries. Never misreports an unavailable OS capability as working.
 */
object CallCapabilityInspector {

    fun inspect(context: Context): CallCapabilities {
        val app = context.applicationContext
        val hasPhoneState = granted(app, Manifest.permission.READ_PHONE_STATE)
        val hasAnswer = granted(app, Manifest.permission.ANSWER_PHONE_CALLS)
        val hasCallPhone = granted(app, Manifest.permission.CALL_PHONE)
        val hasContacts = granted(app, Manifest.permission.READ_CONTACTS)
        val hasNotif = if (Build.VERSION.SDK_INT >= 33) {
            granted(app, Manifest.permission.POST_NOTIFICATIONS)
        } else true
        val hasMic = granted(app, Manifest.permission.RECORD_AUDIO)

        val screeningRole = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            isRoleHeld(app, RoleManager.ROLE_CALL_SCREENING)
        } else false
        val dialerRole = isDefaultDialer(app)
        val batteryOk = runCatching {
            app.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(app.packageName) == true
        }.getOrDefault(false)

        val items = listOf(
            CapabilityItem(
                title = "Incoming & Active Call Detection",
                level = if (hasPhoneState || screeningRole || dialerRole) SupportLevel.IMPLEMENTED else SupportLevel.PARTIAL,
                detail = if (hasPhoneState) {
                    "Active via TelephonyManager & TelecomManager. Caller number matching works best with Contacts + Call Screening role."
                } else {
                    "Needs READ_PHONE_STATE (or Call Screening / Default Phone role) to detect incoming/active call transitions."
                },
            ),
            CapabilityItem(
                title = "Manual & Voice Answer / Reject / End",
                level = if (hasAnswer || dialerRole) SupportLevel.IMPLEMENTED else SupportLevel.PARTIAL,
                detail = when {
                    hasAnswer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ->
                        "Implemented via TelecomManager.acceptRingingCall() & endCall() without replacing your default phone app."
                    hasAnswer ->
                        "Answer supported (API 26+); TelecomManager.endCall() requires Android 9+ (API 28) or Default Phone App role."
                    else ->
                        "Needs ANSWER_PHONE_CALLS permission (or Default Phone App role) to answer, reject, or end calls."
                },
            ),
            CapabilityItem(
                title = "Pre-Ring Call Screening (No Call Log Permission Needed)",
                level = when {
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> SupportLevel.NOT_SUPPORTED
                    screeningRole -> SupportLevel.IMPLEMENTED
                    else -> SupportLevel.PARTIAL
                },
                detail = when {
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                        "CallScreeningService requires Android 10 (API 29) or higher."
                    screeningRole ->
                        "Jarvis holds the Caller ID & Spam / Call Screening role and inspects unknown & saved callers before ringing."
                    else ->
                        "Available on Android 10+: grant Jarvis the optional Call Screening role to filter, silence, or reject before ring."
                },
            ),
            CapabilityItem(
                title = "Custom In-Call Screen & Telecom Audio Control",
                level = if (dialerRole) SupportLevel.IMPLEMENTED else SupportLevel.PARTIAL,
                detail = if (dialerRole) {
                    "Jarvis holds Default Phone App role and binds InCallService with duration & speaker routing."
                } else {
                    "Optional: your normal Phone app handles native calling unless you set Jarvis as Default Phone App (ROLE_DIALER)."
                },
            ),
            CapabilityItem(
                title = "Outgoing Calls, Contact Disambiguation & Last Caller Callback",
                level = if (hasCallPhone && hasContacts) SupportLevel.IMPLEMENTED else SupportLevel.PARTIAL,
                detail = "Places confirmed calls to saved contacts, phone numbers, or the last caller tracked by Jarvis. Falls back to System Dialer if CALL_PHONE is denied.",
            ),
            CapabilityItem(
                title = "Direct Cellular PSTN Voice Uplink Injection & Downlink Recording",
                level = SupportLevel.NOT_SUPPORTED,
                detail = "Android OS Audio HAL restricts third-party apps from injecting TTS audio directly into the cellular carrier voice uplink or capturing raw PSTN downlink audio on standard devices. Speakerphone-coupled AI screening and structured caller summaries are supported instead.",
            ),
        )

        return CallCapabilities(
            androidSdk = Build.VERSION.SDK_INT,
            hasReadPhoneState = hasPhoneState,
            hasAnswerPhoneCalls = hasAnswer,
            hasCallPhone = hasCallPhone,
            hasReadContacts = hasContacts,
            hasPostNotifications = hasNotif,
            hasRecordAudio = hasMic,
            hasCallScreeningRole = screeningRole,
            hasDefaultDialerRole = dialerRole,
            batteryUnrestricted = batteryOk,
            items = items,
        )
    }

    fun isDndActive(context: Context): Boolean = runCatching {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        val filter = nm.currentInterruptionFilter
        filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }.getOrDefault(false)

    fun isRoleHeld(context: Context, roleName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val rm = context.getSystemService(RoleManager::class.java) ?: return false
            rm.isRoleAvailable(roleName) && rm.isRoleHeld(roleName)
        }.getOrDefault(false)
    }

    fun isDefaultDialer(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isRoleHeld(context, RoleManager.ROLE_DIALER)) {
            return true
        }
        return runCatching {
            val tm = context.getSystemService(TelecomManager::class.java) ?: return false
            tm.defaultDialerPackage == context.packageName
        }.getOrDefault(false)
    }

    fun requestRoleIntent(context: Context, roleName: String): Intent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(roleName)) {
                return rm.createRequestRoleIntent(roleName)
            }
        }
        if (roleName == ROLE_DIALER_COMPAT) {
            @Suppress("DEPRECATION")
            return Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
        }
        return null
    }

    private fun granted(context: Context, perm: String): Boolean =
        context.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    const val ROLE_DIALER_COMPAT = "android.app.role.ROLE_DIALER"
}
