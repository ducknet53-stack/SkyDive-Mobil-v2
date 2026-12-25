package com.ducknet53.skydive.router

enum class GuideTopic {
    DARK_THEME, FONT_SIZE, NOTIFICATIONS;

    companion object {
        private val prefix = Regex("""^(show me how|walk me through|how do i|how can i|nasıl yapılır|nasıl yaparım|bana göster|göster nasıl)(?: |$)""")
        private val appAfter = Regex("""\bnotifications? (?:for|from|in|on) (.+)$""")
        private val appBeforeTr = Regex("""^(.+?) bildirimleri(?:ni)?(?: nasıl.*)?$""")
        private val size = Regex("""\b(?:text|font) (?:size|bigger|larger|smaller)|\b(?:bigger|larger|smaller) (?:text|font)""")

        fun parse(text: String): FastCommand.Guide? {
            val start = prefix.find(text) ?: return null
            val topic = when {
                "dark mode" in text || "dark theme" in text || "koyu mod" in text || "koyu tema" in text || "karanlık mod" in text -> DARK_THEME
                size.containsMatchIn(text) || "yazı boyutu" in text || "yazı boyutunu" in text || "font boyutu" in text -> FONT_SIZE
                "notification" in text || "bildirim" in text -> NOTIFICATIONS
                start.groupValues[1] in listOf("show me how", "walk me through", "bana göster", "göster nasıl") -> null
                else -> return null
            }
            val app = if ("this app" in text) "this app" else appAfter.find(text)?.groupValues?.get(1)?.removePrefix("the ")?.removeSuffix(" app")
                ?: appBeforeTr.find(text.removePrefix(start.value).trim())?.groupValues?.get(1)
            return FastCommand.Guide(topic, app)
        }
    }
}
