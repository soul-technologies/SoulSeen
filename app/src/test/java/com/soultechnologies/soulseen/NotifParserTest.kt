package com.soultechnologies.soulseen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifParserTest {

    private fun message(sender: String?, text: String?, time: Long?): Map<String, Any?> {
        val map = HashMap<String, Any?>()
        if (sender != null) map["sender"] = sender
        if (text != null) map["text"] = text
        if (time != null) map["time"] = time
        return map
    }

    @Test
    fun directMessageFromMessagingStyle() {
        val extras = HashMap<String, Any?>()
        extras[NotifParser.K_TITLE] = "أحمد"
        extras[NotifParser.K_MSGS] = listOf(message("أحمد", "السلام عليكم", 1000L))
        val parsed = NotifParser.parse(extras, 2000L)
        assertEquals(1, parsed.size)
        assertEquals("أحمد", parsed[0].sender)
        assertEquals("السلام عليكم", parsed[0].body)
        assertEquals(1000L, parsed[0].ts)
        assertTrue(!parsed[0].isGroup)
        assertEquals("d:أحمد", NotifParser.convKey(parsed[0]))
        assertEquals("أحمد", NotifParser.convTitleOf(parsed[0]))
    }

    @Test
    fun groupMessageKeepsTheGroupAsTheConversation() {
        val extras = HashMap<String, Any?>()
        extras[NotifParser.K_TITLE] = "الشلة"
        extras[NotifParser.K_CONV] = "الشلة"
        extras[NotifParser.K_MSGS] = listOf(message("منى", "هنروح فين؟", 1000L))
        val parsed = NotifParser.parse(extras, 2000L)
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].isGroup)
        assertEquals("منى", parsed[0].sender)
        assertEquals("g:الشلة", NotifParser.convKey(parsed[0]))
        assertEquals("الشلة", NotifParser.convTitleOf(parsed[0]))
    }

    @Test
    fun severalMessagesInOneNotificationAreAllKept() {
        val extras = HashMap<String, Any?>()
        extras[NotifParser.K_CONV] = "منى"
        extras[NotifParser.K_MSGS] = listOf(
            message("منى", "الأولى", 1000L),
            message("منى", "التانية", 1500L),
            message("منى", "التالتة", 1900L)
        )
        val parsed = NotifParser.parse(extras, 2000L)
        assertEquals(3, parsed.size)
        assertEquals("التالتة", parsed[2].body)
    }

    @Test
    fun plainNotificationFallsBackToTitleAndText() {
        val extras = HashMap<String, Any?>()
        extras[NotifParser.K_TITLE] = "محمد"
        extras[NotifParser.K_TEXT] = "وصلت؟"
        val parsed = NotifParser.parse(extras, 5000L)
        assertEquals(1, parsed.size)
        assertEquals("محمد", parsed[0].sender)
        assertEquals("وصلت؟", parsed[0].body)
        assertEquals(5000L, parsed[0].ts)
    }

    @Test
    fun bigTextWinsOverShortText() {
        val extras = HashMap<String, Any?>()
        extras[NotifParser.K_TITLE] = "محمد"
        extras[NotifParser.K_TEXT] = "قصير"
        extras[NotifParser.K_BIG] = "النص الكامل الطويل"
        val parsed = NotifParser.parse(extras, 5000L)
        assertEquals("النص الكامل الطويل", parsed[0].body)
    }

    @Test
    fun emptyTextIsIgnored() {
        val extras = HashMap<String, Any?>()
        extras[NotifParser.K_TITLE] = "محمد"
        extras[NotifParser.K_MSGS] = listOf(message("محمد", "   ", 1000L))
        assertTrue(NotifParser.parse(extras, 2000L).isEmpty())
    }

    @Test
    fun titleOnlyNotificationIsNotAMessage() {
        val extras = HashMap<String, Any?>()
        extras[NotifParser.K_TITLE] = "محمد"
        assertTrue(NotifParser.parse(extras, 2000L).isEmpty())
    }

    @Test
    fun sameMessageGetsTheSameKeyAndDifferentTextDoesNot() {
        val a = Parsed("أحمد", "تمام", 1000L, "", false)
        val b = Parsed("أحمد", "تمام", 1000L, "", false)
        val c = Parsed("أحمد", "مش تمام", 1000L, "", false)
        val keyA = NotifParser.convKey(a) + "|" + a.ts + "|" + a.body.hashCode()
        val keyB = NotifParser.convKey(b) + "|" + b.ts + "|" + b.body.hashCode()
        val keyC = NotifParser.convKey(c) + "|" + c.ts + "|" + c.body.hashCode()
        assertEquals(keyA, keyB)
        assertNotEquals(keyA, keyC)
    }

    @Test
    fun unknownSenderStillMakesAConversation() {
        val extras = HashMap<String, Any?>()
        extras[NotifParser.K_MSGS] = listOf(message(null, "بدون اسم", 1000L))
        val parsed = NotifParser.parse(extras, 2000L)
        assertEquals(1, parsed.size)
        assertEquals("", parsed[0].sender)
        assertEquals("d:", NotifParser.convKey(parsed[0]))
    }
}
