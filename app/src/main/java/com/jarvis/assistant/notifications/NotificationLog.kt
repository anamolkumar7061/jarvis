package com.jarvis.assistant.notifications

import android.content.Context
import com.jarvis.assistant.security.DiagnosticLog
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent local Notification Center feed for task outcomes, automation state,
 * provider errors, service status, and permission warnings.
 */
object NotificationLog {
    private const val PREFS = "notification_center"
    private const val KEY = "items"
    private const val MAX_ITEMS = 100

    enum class Category(val label: String) {
        TASK_DONE("Task Completed"),
        TASK_FAILED("Task Failed"),
        AUTOMATION("Automation"),
        PROVIDER("AI Provider"),
        SERVICE("Background Service"),
        PERMISSION("Permission Warning"),
    }

    data class Item(
        val id: Long,
        val category: Category,
        val title: String,
        val detail: String,
        val timestamp: Long,
        val read: Boolean,
    )

    @Synchronized
    fun post(context: Context, category: Category, title: String, detail: String) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val arr = JSONArray(prefs.getString(KEY, "[]"))
            val next = JSONArray()
            next.put(
                JSONObject()
                    .put("id", System.nanoTime())
                    .put("cat", category.name)
                    .put("title", DiagnosticLog.sanitize(title).take(80))
                    .put("detail", DiagnosticLog.sanitize(detail).take(240))
                    .put("ts", System.currentTimeMillis())
                    .put("read", false)
            )
            val limit = minOf(arr.length(), MAX_ITEMS - 1)
            for (i in 0 until limit) next.put(arr.getJSONObject(i))
            prefs.edit().putString(KEY, next.toString()).apply()
        }
    }

    @Synchronized
    fun all(context: Context): List<Item> = runCatching {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY, "[]"))
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val cat = Category.entries.firstOrNull { it.name == o.optString("cat") } ?: Category.SERVICE
                add(
                    Item(
                        id = o.optLong("id", i.toLong()),
                        category = cat,
                        title = o.optString("title"),
                        detail = o.optString("detail"),
                        timestamp = o.optLong("ts"),
                        read = o.optBoolean("read", false),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun markAllRead(context: Context) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val arr = JSONArray(prefs.getString(KEY, "[]"))
            for (i in 0 until arr.length()) arr.getJSONObject(i).put("read", true)
            prefs.edit().putString(KEY, arr.toString()).apply()
        }
    }

    @Synchronized
    fun unreadCount(context: Context): Int = all(context).count { !it.read }

    @Synchronized
    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
