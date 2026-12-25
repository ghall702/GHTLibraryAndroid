package com.georgehalltuition.library.core

import java.io.IOException
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class EventQueueTest {
    private class Store(var rows: List<QueuedEvent>) : EventStore {
        override suspend fun pending(limit: Int) = rows.sortedBy { it.id }.take(limit)
        override suspend fun delete(ids: List<Long>) { rows = rows.filter { it.id !in ids } }
    }

    private fun events(book: String, session: String, ids: LongRange) =
        ids.map { QueuedEvent(it, book, session, ReadingEvent("page", it.toInt(), 999, "t$it")) }

    @Test fun `sends oldest first in batches of 200 per session`() = runTest {
        val store = Store(events("a", "s1", 1L..450L) + events("b", "s2", 451L..460L))
        val sent = mutableListOf<ReadingEventsRequest>()
        assertTrue(EventQueue(store) { sent += it }.flush())
        assertEquals(listOf(200, 200, 50, 10), sent.map { it.events.size })
        assertEquals(listOf("s1", "s1", "s1", "s2"), sent.map { it.session })
        assertEquals((1..460).toList(), sent.flatMap { it.events }.map { it.page })
        assertTrue(store.rows.isEmpty())
    }

    @Test fun `never mixes interleaved sessions`() = runTest {
        val store = Store(events("a", "s1", 1L..1L) + events("b", "s2", 2L..2L) + events("a", "s1", 3L..3L))
        val sent = mutableListOf<ReadingEventsRequest>()
        EventQueue(store) { sent += it }.flush()
        assertEquals(listOf(listOf(1, 3), listOf(2)), sent.map { r -> r.events.map { it.page } })
    }

    @Test fun `keeps everything unsent when the connection drops`() = runTest {
        val store = Store(events("a", "s1", 1L..450L))
        var calls = 0
        assertFalse(EventQueue(store) { if (++calls == 2) throw IOException() }.flush())
        assertEquals((201L..450L).toList(), store.rows.map { it.id })
    }

    @Test fun `a book the server rejects does not block the rest`() = runTest {
        val store = Store(events("gone", "s1", 1L..5L) + events("ok", "s2", 6L..7L))
        EventQueue(store) { if (it.book == "gone") throw ApiException(404, "not_found", "") }.flush()
        assertTrue(store.rows.isEmpty())
        store.rows = events("no", "s1", 1L..5L) + events("ok", "s2", 6L..7L)
        assertFalse(EventQueue(store) { if (it.book == "no") throw ApiException(403, "forbidden", "") }.flush())
        assertEquals(setOf("no"), store.rows.map { it.book }.toSet())
    }

    @Test fun `server trouble keeps the queue`() = runTest {
        val store = Store(events("a", "s", 1L..3L))
        assertFalse(EventQueue(store) { throw ApiException(503, "x", "") }.flush())
        assertEquals(3, store.rows.size)
    }

    @Test fun `timestamps carry an offset, even for UTC`() {
        val t = OffsetDateTime.of(2026, 12, 25, 14, 5, 12, 345_000_000, ZoneOffset.UTC)
        assertEquals("2026-12-25T14:05:12.345+00:00", EventQueue.timestamp(t))
        assertEquals("2026-12-25T15:05:12.345+01:00", EventQueue.timestamp(t.withOffsetSameInstant(ZoneOffset.ofHours(1))))
    }
}
