package com.jarvis.assistant.call

import android.content.Intent
import android.os.IBinder
import android.telecom.Call
import android.telecom.InCallService

/**
 * Optional Telecom [InCallService] active ONLY when the user selects Jarvis as Default Phone App (`ROLE_DIALER`).
 * Tracks active Telecom [Call] state transitions, duration, answer/reject/disconnect, and speaker audio routing.
 */
class JarvisInCallService : InCallService() {

    private var currentCall: Call? = null

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            val number = call.details?.handle?.schemeSpecificPart
            val connectMs = call.details?.connectTimeMillis ?: 0L
            JarvisPhoneCallManager.get(applicationContext)
                .onInCallStateChanged(call, state, number, connectMs)
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        JarvisPhoneCallManager.get(applicationContext).inCallService = this
        return super.onBind(intent)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        JarvisPhoneCallManager.get(applicationContext).inCallService = null
        return super.onUnbind(intent)
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        currentCall?.unregisterCallback(callback)
        currentCall = call
        call.registerCallback(callback)
        val number = call.details?.handle?.schemeSpecificPart
        val connectMs = call.details?.connectTimeMillis ?: 0L
        @Suppress("DEPRECATION")
        val state = call.state
        JarvisPhoneCallManager.get(applicationContext)
            .onInCallStateChanged(call, state, number, connectMs)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callback)
        if (currentCall === call) currentCall = null
        val number = call.details?.handle?.schemeSpecificPart
        JarvisPhoneCallManager.get(applicationContext)
            .onInCallStateChanged(null, Call.STATE_DISCONNECTED, number, 0L)
    }
}
