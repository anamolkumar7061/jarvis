package com.jarvis.assistant.routines

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.notifications.NotificationLog
import com.jarvis.assistant.security.DiagnosticLog
import com.jarvis.assistant.service.JarvisService
import java.util.Calendar

/**
 * Fires a scheduled routine via AlarmManager without requiring exact-alarm privileges.
 * Runs the routine directly if Jarvis can start, or posts an entry in the Notification Center.
 */
class RoutineAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra(EXTRA_ROUTINE_NAME)?.trim().orEmpty()
        if (name.isEmpty()) return
        DiagnosticLog.record(context, "INFO", "Routine", "Scheduled trigger for $name")
        val started = runCatching { JarvisService.start(context, JarvisService.ACTION_RUN, "run routine $name") }.getOrDefault(false)
        NotificationLog.post(
            context,
            if (started) NotificationLog.Category.AUTOMATION else NotificationLog.Category.PERMISSION,
            "Scheduled routine: $name",
            if (started) "Started automatically." else "Grant microphone permission or open Jarvis to run it.",
        )
        // Re-schedule for next day if enabled
        val hour = intent.getIntExtra(EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(EXTRA_MINUTE, -1)
        if (hour in 0..23 && minute in 0..59) {
            scheduleDaily(context, name, hour, minute)
        }
    }

    companion object {
        const val EXTRA_ROUTINE_NAME = "routine_name"
        const val EXTRA_HOUR = "hour"
        const val EXTRA_MINUTE = "minute"

        fun scheduleDaily(context: Context, routineName: String, hour: Int, minute: Int) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            val pi = pendingIntent(context, routineName, hour, minute)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }

        fun cancel(context: Context, routineName: String) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            am.cancel(pendingIntent(context, routineName, 0, 0))
        }

        private fun pendingIntent(context: Context, routineName: String, hour: Int, minute: Int): PendingIntent {
            val i = Intent(context, RoutineAlarmReceiver::class.java)
                .putExtra(EXTRA_ROUTINE_NAME, routineName)
                .putExtra(EXTRA_HOUR, hour)
                .putExtra(EXTRA_MINUTE, minute)
            return PendingIntent.getBroadcast(
                context,
                routineName.hashCode(),
                i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
