package com.ducknet53.skydive.persona

import com.ducknet53.skydive.service.JarvisService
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
    fun turkishModeListensAndAnswersInTurkish() {
        assertEquals("tr-TR", ReplyLanguage.recognizerTag("tr", Locale.US))
        assertEquals("tr-TR", ReplyLanguage.ttsTag("tr", Locale.US))
        assertTrue(JarvisService.chatPrompt("tr").contains("Always answer in Turkish"))
    }

    @Test
    fun chatPromptAsksForEnglishInBothModes() {
        val en = JarvisService.chatPrompt("en")
        val hi = JarvisService.chatPrompt("hi")
        assertTrue(en.contains("Always answer in English"))
        assertTrue(hi.contains("always answer in English"))
        assertFalse(en.contains("Hindi or Hinglish."))
    }
}
