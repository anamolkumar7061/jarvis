package com.jarvis.assistant.notifications

/** One notification as Jarvis would read it aloud. */
data class NotificationItem(
    val app: String,
    val title: String,
    val text: String,
    val time: Long,
)

/** Keeps the notifications seen by [JarvisNotificationListener]; the newest are read first. Pure JVM, thread-safe. */
object NotificationStore {
    private const val MAX_KEPT = 100
    private val items = LinkedHashMap<String, NotificationItem>()
    @Volatile var connected: Boolean = false

    fun put(key: String, item: NotificationItem) {
        synchronized(items) {
            items.remove(key)
            items[key] = item
            while (items.size > MAX_KEPT) {
                val oldest = items.keys.first()
                items.remove(oldest)
            }
        }
    }

    fun remove(key: String) = synchronized(items) { items.remove(key) }

    fun clear() = synchronized(items) { items.clear() }

    fun snapshot(): List<NotificationItem> = synchronized(items) { items.values.toList() }
}

/** Formats notifications for reading aloud. Pure, so it is unit-tested without Android. */
object NotificationReader {
    /** At most this many notifications are read in full; the rest are counted. */
    const val MAX_READ = 6

    fun format(items: List<NotificationItem>): String {
        if (items.isEmpty()) return "There are no notifications."
        val sorted = items.sortedByDescending { it.time }
        val read = sorted.take(MAX_READ)
        val out = StringBuilder()
        out.append(if (sorted.size == 1) "You have 1 notification. " else "You have ${sorted.size} notifications. ")
        read.forEachIndexed { index, item ->
            if (index > 0) out.append(" Next, ")
            val app = clean(item.app)
            val title = clean(item.title)
            val text = clean(item.text)
            if (app.isNotEmpty()) out.append(app)
            if (title.isNotEmpty()) {
                if (app.isNotEmpty()) out.append(": ")
                out.append(title)
            }
            if (text.isNotEmpty() && text != title) {
                out.append(if (title.isEmpty() && app.isNotEmpty()) ": " else ". ")
                out.append(text)
            }
            out.append('.')
        }
        val more = sorted.size - read.size
        if (more > 0) out.append(" And $more more.")
        return out.toString().replace(Regex("\\s+"), " ").replace(" .", ".").trim()
    }

    /** A readable fallback name from a package name ("com.whatsapp" -> "Whatsapp"). */
    fun appFromPackage(pkg: String): String =
        pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }.ifBlank { pkg }

    private fun clean(value: String): String = value.replace(Regex("\\s+"), " ").trim().take(160)
}
