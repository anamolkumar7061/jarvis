package com.jarvis.assistant.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Reads notifications only when the user asks ("read my notifications"). Android requires the user to grant
 * notification access explicitly in system settings; nothing is read or sent anywhere until then. The listener keeps
 * only the current, clearable notifications in memory (never on disk), skipping Jarvis's own notifications.
 */
class JarvisNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationStore.connected = true
        runCatching {
            NotificationStore.clear()
            activeNotifications?.forEach { add(it) }
        }
    }

    override fun onListenerDisconnected() {
        NotificationStore.connected = false
        NotificationStore.clear()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        NotificationStore.connected = false
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) runCatching { add(sbn) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) NotificationStore.remove(sbn.key)
    }

    private fun add(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // Ongoing things like music players and downloads are not messages worth reading out.
        if (!sbn.isClearable) return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            .ifBlank { extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty() }
            .ifBlank { extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString(" ") { it.toString() }.orEmpty() }
        if (title.isBlank() && text.isBlank()) return
        NotificationStore.put(sbn.key, NotificationItem(appLabel(sbn.packageName), title, text, sbn.postTime))
    }

    private fun appLabel(pkg: String): String = runCatching {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrElse { NotificationReader.appFromPackage(pkg) }

    companion object {
        /** True when the user has granted notification access to Jarvis in system settings. */
        fun isEnabled(context: Context): Boolean {
            val component = ComponentName(context, JarvisNotificationListener::class.java)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (Build.VERSION.SDK_INT >= 27 && nm != null) {
                return runCatching { nm.isNotificationListenerAccessGranted(component) }.getOrDefault(false)
            }
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.split(':').any { ComponentName.unflattenFromString(it) == component }
        }

        /** Opens the system "device & app notifications" access screen. */
        fun openSettings(context: Context) {
            val intent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isFailure) {
                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}
