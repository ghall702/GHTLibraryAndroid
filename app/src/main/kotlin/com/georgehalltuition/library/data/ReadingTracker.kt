package com.georgehalltuition.library.data

import com.georgehalltuition.library.core.EventQueue
import com.georgehalltuition.library.core.EventStore
import com.georgehalltuition.library.core.QueuedEvent
import com.georgehalltuition.library.core.ReadingEvent
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

class RoomEventStore(private val dao: LibraryDao) : EventStore {
    override suspend fun pending(limit: Int) = dao.events(limit).map {
        QueuedEvent(it.id, it.book, it.session, ReadingEvent(it.kind, it.page, it.total, it.at))
    }

    override suspend fun delete(ids: List<Long>) = dao.deleteEvents(ids)
}

/** Queues each event in the encrypted database, then sends it straight away if possible. */
class ReadingTracker(
    private val dao: LibraryDao,
    private val queue: EventQueue,
    scope: CoroutineScope,
    private val onUnsent: () -> Unit,
) {
    private val incoming = Channel<EventRow>(Channel.UNLIMITED)
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (row in incoming) {
                dao.addEvent(row)
                wake.trySend(Unit)
            }
        }
        scope.launch { for (w in wake) if (!queue.flush()) onUnsent() }
    }

    fun flushSoon() {
        wake.trySend(Unit)
    }

    suspend fun flush(): Boolean = queue.flush()

    fun newSession(bookId: String) = Session(bookId)

    /** One opening of one book. Call from the main thread. */
    inner class Session(private val bookId: String) {
        private val id = UUID.randomUUID().toString()
        private var page = 0
        private var total = 0
        private var visible = true
        private var closed = false

        fun showPage(newPage: Int, newTotal: Int) {
            if (closed) return
            val kind = if (page == 0) "open" else "page"
            page = newPage
            total = newTotal
            emit(kind)
        }

        fun setVisible(value: Boolean) {
            if (page == 0 || closed || value == visible) return
            visible = value
            emit(if (value) "visible" else "hidden")
        }

        fun close() {
            if (page == 0 || closed) return
            emit("close")
            closed = true
        }

        private fun emit(kind: String) {
            incoming.trySend(EventRow(0, bookId, id, kind, page, total, EventQueue.timestamp()))
        }
    }
}
