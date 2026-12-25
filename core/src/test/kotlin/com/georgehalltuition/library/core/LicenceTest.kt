package com.georgehalltuition.library.core

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class LicenceTest {
    @Test fun `expires only after keep_until`() {
        assertFalse(Licence.isExpired(keepUntil = 100, now = 100))
        assertTrue(Licence.isExpired(keepUntil = 100, now = 101))
    }

    @Test fun `winding the clock back does not revive a copy`() =
        assertTrue(Licence.isExpired(keepUntil = 100, now = 50, latestSeen = 101))

    @Test fun `server answers map to the right clean-up`() {
        fun act(s: Int, c: String) = Licence.actionFor(ApiException(s, c, ""))
        assertEquals(CopyAction.DELETE_ALL_BOOKS, act(403, "account_disabled"))
        assertEquals(CopyAction.DELETE_ALL_BOOKS, act(403, "app_reading_not_allowed"))
        assertEquals(CopyAction.DELETE_THIS_BOOK, act(404, "not_found"))
        assertEquals(CopyAction.DELETE_THIS_BOOK, act(404, "no_file"))
        assertEquals(CopyAction.KEEP, act(500, "oops"))
        assertEquals(CopyAction.KEEP, act(429, "slow_down"))
        assertEquals(CopyAction.KEEP, Licence.actionFor(IOException()))
        assertEquals(CopyAction.KEEP, Licence.actionFor(DownloadException()))
        assertEquals(CopyAction.KEEP, Licence.actionFor(SessionEndedException()))
    }
}
