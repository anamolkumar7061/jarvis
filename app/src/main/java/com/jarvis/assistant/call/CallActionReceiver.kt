package com.jarvis.assistant.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles internal PendingIntent actions from Jarvis Call Assistant notifications
 * (`Answer`, `Reject`, `End Call`, `Approve & Answer`, `Decline`).
 */
class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val act = intent?.action ?: return
        val manager = JarvisPhoneCallManager.get(context)
        when (act) {
            ACTION_ANSWER_CALL -> manager.answerCall()
            ACTION_REJECT_CALL -> manager.rejectCall()
            ACTION_END_CALL -> manager.endCall()
            ACTION_APPROVE_CONNECT -> manager.approveConnectAndAnswer()
            ACTION_DECLINE_CONNECT -> manager.declineAndCollectMessage("Declined from notification")
        }
    }

    companion object {
        const val ACTION_ANSWER_CALL = "com.jarvis.assistant.call.ACTION_ANSWER"
        const val ACTION_REJECT_CALL = "com.jarvis.assistant.call.ACTION_REJECT"
        const val ACTION_END_CALL = "com.jarvis.assistant.call.ACTION_END"
        const val ACTION_APPROVE_CONNECT = "com.jarvis.assistant.call.ACTION_APPROVE"
        const val ACTION_DECLINE_CONNECT = "com.jarvis.assistant.call.ACTION_DECLINE"
    }
}
