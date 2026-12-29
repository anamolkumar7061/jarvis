package com.jarvis.assistant.persona

import com.jarvis.assistant.service.JarvisService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ReplyLanguageTest {

    @Test
    fun englishIsAskedForByNameWhateverThePhoneLanguage() {
        assertEquals("en-IN", ReplyLanguage.recognizerTag("en", Locale("hi", "IN")))
        assertEquals("en-GB", ReplyLanguage.recognizerTag("en", Locale.UK))
        assertEquals("en-US", ReplyLanguage.recognizerTag("en", Locale("de", "DE")))
        assertEquals("en-US", ReplyLanguage.recognizerTag("en", Locale("en")))
    }

    @Test
    fun hindiModeListensInHindi() {
        assertEquals("hi-IN", ReplyLanguage.recognizerTag("hi", Locale.US))
    }

    @Test
    fun hindiModeRepliesInHindiAndUnderstandsEnglishAndHinglish() {
        val hi = ReplyLanguage.instruction("hi")
        assertTrue(hi.contains("always reply in Hindi"))
        assertTrue(hi.contains("Devanagari"))
        assertTrue(hi.contains("Hindi, Hinglish or English"))
        assertFalse("Hindi mode must not ask for English replies", hi.contains("always answer in English"))
        assertTrue(ReplyLanguage.isHindi("hi"))
        assertTrue(JarvisService.chatPrompt("hi").contains("always reply in Hindi"))
        assertTrue(JarvisService.chatPrompt("hi").contains("Hinglish"))
    }

    @Test
    fun englishModeStillAsksForEnglishReplies() {
        val en = ReplyLanguage.instruction("en")
        assertTrue(en.contains("Always answer in English"))
        assertFalse(en.contains("reply in Hindi"))
        assertFalse(ReplyLanguage.isHindi("en"))
        assertTrue(JarvisService.chatPrompt("en").contains("Always answer in English"))
    }

    @Test
    fun wakePromptAndVoiceFollowTheReplyLanguage() {
        assertEquals("Yes?", ReplyLanguage.yes("en"))
        assertEquals("हाँ?", ReplyLanguage.yes("hi"))
        assertEquals("hi-IN", ReplyLanguage.voiceTag("hi"))
        assertEquals(ReplyLanguage.englishTag(), ReplyLanguage.voiceTag("en"))
    }
}
