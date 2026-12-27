package com.georgehalltuition.library.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookLinkTest {
    @Test fun `book links name their book`() {
        for (link in listOf(
            "ghlibrary://book/brendas-boring-egg",
            "ghlibrary://book/brendas-boring-egg/",
            "https://library.georgehalltuition.com/book/brendas-boring-egg",
            "https://library.georgehalltuition.com/book/brendas-boring-egg/?app=no#top",
        )) assertEquals("brendas-boring-egg", BookLink.parse(link))
        assertEquals("caf\u00e9-2.5", BookLink.parse("ghlibrary://book/caf%C3%A9-2.5"))
    }

    @Test fun `everything else is ignored`() {
        for (link in listOf(
            null, "", "not a link", "ghlibrary://oauth/callback?code=x&state=y", "ghlibrary://book", "ghlibrary://book/",
            "ghlibrary://book/a/b", "ghlibrary://book/..", "ghlibrary://book/a%2F..%2Fme", "ghlibrary://book/a%20b",
            "ghlibrary://book/" + "a".repeat(201), "http://library.georgehalltuition.com/book/a",
            "https://library.georgehalltuition.com/shelf/a", "https://library.georgehalltuition.com/embed/book/a",
            "https://library.georgehalltuition.com.example.org/book/a", "https://x@library.georgehalltuition.com/book/a",
            "https://example.org/book/a", "file:///book/a",
        )) assertNull(link, BookLink.parse(link))
    }
}
