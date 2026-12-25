package com.georgehalltuition.library.core

import java.io.IOException
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class QueuedEvent(
    val id: Long,
    val book: String,
    val session: String,
    val event: ReadingEvent,
)

interface EventStore {
    /** Oldest first. */
    suspend fun pending(limit: Int): List<QueuedEvent>
    suspend fun delete(ids: List<Long>)
}

/** Sends queued events oldest first, one (book, session) per request, up to 200 at a time. */
class EventQueue(
    private val store: EventStore,
    private val send: suspend (ReadingEventsRequest) -> Unit,
) {
    private val mutex = Mutex()

    /** Returns true when nothing is left that is worth retrying soon. */
    suspend fun flush(): Boolean = mutex.withLock {
        val refused = mutableSetOf<Pair<String, String>>()
        while (true) {
            val batch = nextBatch(store.pending(WINDOW).filter { (it.book to it.session) !in refused })
            if (batch.isEmpty()) return refused.isEmpty()
            val first = batch.first()
            try {
                send(ReadingEventsRequest(first.book, first.session, batch.map { it.event }))
                store.delete(batch.map { it.id })
            } catch (e: ApiException) {
                when {
                    // Keep these, but don't let them hold up other books.
                    e.status == 403 && !e.isAccountDisabled -> refused += first.book to first.session
                    // Try again later.
                    e.status >= 500 || e.status in setOf(401, 403, 408, 429) -> return false
                    // The server will never accept these.
                    else -> store.delete(batch.map { it.id })
                }
            } catch (_: LibraryException) {
                return false
            } catch (_: IOException) {
                return false
            }
        }
        @Suppress("UNREACHABLE_CODE") true
    }

    companion object {
        const val MAX_BATCH = 200
        private const val WINDOW = 2000

        fun nextBatch(oldestFirst: List<QueuedEvent>): List<QueuedEvent> {
            val first = oldestFirst.firstOrNull() ?: return emptyList()
            return oldestFirst.asSequence()
                .filter { it.book == first.book && it.session == first.session }
                .take(MAX_BATCH).toList()
        }

        private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx")

        /** For example `2026-12-25T14:05:12.345+00:00`. */
        fun timestamp(at: OffsetDateTime = OffsetDateTime.now()): String = FORMAT.format(at)
    }
}
