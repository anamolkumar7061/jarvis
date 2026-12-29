package com.jarvis.assistant.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Pure JVM tests for the notification store and the read-aloud formatter. */
class NotificationReaderTest {
    @Before
    fun clean() {
        NotificationStore.clear()
    }

    @Test
    fun noNotifications() {
        assertEquals("There are no notifications.", NotificationReader.format(emptyList()))
    }

    @Test
    fun oneNotificationIsReadWithAppTitleAndText() {
        val out = NotificationReader.format(
            listOf(NotificationItem("WhatsApp", "Rahul", "Are you coming?", 100)),
        )
        assertEquals("You have 1 notification. WhatsApp: Rahul. Are you coming?.", out)
    }

    @Test
    fun newestAreReadFirstAndTheRestAreCounted() {
        val items = (1..9).map { i ->
            NotificationItem("App$i", "Title $i", "Body $i", i.toLong())
        }
        val out = NotificationReader.format(items)
        assertTrue(out.startsWith("You have 9 notifications. App9: Title 9. Body 9."))
        assertTrue(out.contains("App4: Title 4. Body 4."))
        assertFalse(out.contains("App3"))
        assertTrue(out.endsWith("And 3 more."))
        assertTrue(out.indexOf("App9") < out.indexOf("App4"))
    }

    @Test
    fun duplicateTitleTextAndBlankPartsAreCleaned() {
        assertEquals(
            "You have 1 notification. Gmail: Hello.",
            NotificationReader.format(listOf(NotificationItem("Gmail", "Hello", "Hello", 1))),
        )
        assertEquals(
            "You have 1 notification. Gmail: Hello.",
            NotificationReader.format(listOf(NotificationItem("Gmail", "Hello", "  ", 1))),
        )
        assertEquals(
            "You have 1 notification. Telegram: New message.",
            NotificationReader.format(listOf(NotificationItem("Telegram", "", "New message", 1))),
        )
    }

    @Test
    fun whitespaceIsCollapsedAndLongTextIsCut() {
        val long = "a".repeat(400)
        val out = NotificationReader.format(listOf(NotificationItem("App", "T", "hello   world\n$long", 1)))
        assertFalse(out.contains("\n"))
        assertFalse(out.contains("   "))
        val textPart = out.substringAfter("App: T. ")
        assertTrue(textPart.length < 200)
    }

    @Test
    fun packageFallbackName() {
        assertEquals("Whatsapp", NotificationReader.appFromPackage("com.whatsapp"))
        assertEquals("App", NotificationReader.appFromPackage("app"))
    }

    @Test
    fun storeKeepsNewestHundredAndRemoveWorks() {
        for (i in 1..105) NotificationStore.put("k$i", NotificationItem("A", "t$i", "", i.toLong()))
        val snap = NotificationStore.snapshot()
        assertEquals(100, snap.size)
        assertEquals("t105", snap.last().title)
        assertFalse(snap.any { it.title == "t1" })

        // Re-posting the same key replaces the older entry instead of duplicating it.
        NotificationStore.put("k105", NotificationItem("A", "edited", "", 200))
        assertEquals(100, NotificationStore.snapshot().size)
        assertEquals("edited", NotificationStore.snapshot().last().title)

        NotificationStore.remove("k105")
        assertEquals(99, NotificationStore.snapshot().size)

        NotificationStore.clear()
        assertTrue(NotificationStore.snapshot().isEmpty())
    }
}
