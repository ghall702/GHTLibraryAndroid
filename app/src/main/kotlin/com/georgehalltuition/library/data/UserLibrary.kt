package com.georgehalltuition.library.data

import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.BookDownloader
import com.georgehalltuition.library.core.CopilotCard
import com.georgehalltuition.library.core.EventQueue
import com.georgehalltuition.library.core.Inbox
import com.georgehalltuition.library.core.InboxItem
import com.georgehalltuition.library.core.LibraryApi
import com.georgehalltuition.library.core.LibraryException
import com.georgehalltuition.library.core.LibraryJson
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.core.RecommendedLayout
import com.georgehalltuition.library.core.Shelf
import com.georgehalltuition.library.core.userMessage
import com.georgehalltuition.library.security.Sealer
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** Everything belonging to one signed-in person. Closed, and never reused, when they leave. */
class UserLibrary(
    initial: Me,
    private val db: LibraryDatabase,
    val api: LibraryApi,
    private val downloader: BookDownloader,
    sealer: Sealer,
    vaultDir: File,
    private val savePerson: suspend (Me) -> Unit,
    onUnsentEvents: () -> Unit,
) {
    private val job = SupervisorJob()
    val scope = CoroutineScope(job + Dispatchers.Default)
    private val dao = db.dao()

    private val _me = MutableStateFlow(initial)
    val me: StateFlow<Me> = _me.asStateFlow()

    /** Null until the saved catalogue has been read. */
    val books: StateFlow<List<Book>?> = dao.books()
        .map { rows -> rows.mapNotNull { decode(it.json, Book.serializer()) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val shelves: StateFlow<List<Shelf>> = document(SHELVES, ListSerializer(Shelf.serializer()))
        .map { it.orEmpty() }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val inbox: StateFlow<Inbox> = document(INBOX, Inbox.serializer())
        .map { it ?: Inbox() }.stateIn(scope, SharingStarted.Eagerly, Inbox())

    val progress: StateFlow<List<ProgressRow>> = dao.progress()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val vault = OfflineVault(
        vaultDir, initial.id, dao, api, downloader, sealer, scope,
        mayKeepBooks = { _me.value.canOpenBooksInApp },
    )
    val offline: StateFlow<List<OfflineRow>> = vault.entries
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Copilot's suggestions for each book, kept while the app is running. */
    val copilotCards = ConcurrentHashMap<String, List<CopilotCard>>()

    val tracker = ReadingTracker(dao, EventQueue(RoomEventStore(dao), api::readingEvents), scope, onUnsentEvents)

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()
    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private val catalogueLock = Mutex()

    /** Held while saved book details are being rewritten. */
    private val cachedBooks = Mutex()
    private var lastRefresh = 0L

    /** Brings everything up to date. Quick repeats are ignored unless [force]d. */
    fun refresh(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRefresh in 0..30_000) return
        lastRefresh = now
        background { refreshPerson() }
        background { syncCatalogue() }
        background { refreshInbox() }
        background { vault.renewAll() }
        tracker.flushSoon()
    }

    private fun background(block: suspend () -> Unit): Job = scope.launch { quietly(block) }

    private suspend fun quietly(block: suspend () -> Unit) {
        try {
            block()
        } catch (_: IOException) {
        } catch (_: LibraryException) {
            // Anything that ends the session has already been reported by LibraryApi.
        }
    }

    private suspend fun refreshPerson() {
        val fresh = api.me()
        if (fresh.id != _me.value.id) return
        setPerson(fresh)
    }

    private suspend fun setPerson(person: Me) {
        _me.value = person
        savePerson(person)
        if (!person.canOpenBooksInApp) vault.removeAll()
    }

    /** The library said this account may not read in the app. */
    fun readingNotAllowed() = background { setPerson(_me.value.copy(canOpenBooksInApp = false)) }

    private suspend fun syncCatalogue() {
        if (!catalogueLock.tryLock()) return
        _syncing.value = true
        try {
            val shelves = api.shelves()
            val all = api.allBooks()
            putDocument(SHELVES, ListSerializer(Shelf.serializer()), shelves)
            cachedBooks.withLock {
                // This list may have been fetched just before a layout was worked out.
                val layouts = dao.booksNow().mapNotNull { decode(it.json, Book.serializer()) }
                    .associate { it.id to it.pageLayout }
                dao.replaceBooks(all.mapIndexed { i, b ->
                    BookRow(b.id, i, encode(if (b.recommendedLayout == null) b.copy(pageLayout = layouts[b.id]) else b))
                })
            }
            _syncError.value = null
        } catch (e: IOException) {
            _syncError.value = e.userMessage()
        } catch (e: LibraryException) {
            _syncError.value = e.userMessage()
        } finally {
            _syncing.value = false
            catalogueLock.unlock()
        }
    }

    suspend fun refreshInbox() = putDocument(INBOX, Inbox.serializer(), api.inbox())

    /** Null marks everything read. The badge updates at once; the server is told next. */
    fun markRead(item: InboxItem?) = background {
        val current = inbox.value
        val items = current.items.map { if (item == null || it.id == item.id) it.copy(isRead = true) else it }
        val unread = when {
            item == null -> 0
            item.isRead -> current.unread
            else -> (current.unread - 1).coerceAtLeast(0)
        }
        putDocument(INBOX, Inbox.serializer(), Inbox(unread, items))
        api.markRead(item?.id)
        refreshInbox()
    }

    /** From this device if known, otherwise from the library. */
    suspend fun book(idOrSlug: String): Book =
        // Waiting for the saved catalogue matters when a link has only just started the app.
        books.filterNotNull().first().firstOrNull { it.id == idOrSlug || it.slug == idOrSlug }
            ?: dao.book(idOrSlug)?.let { decode(it.json, Book.serializer()) }
            ?: dao.offlineFor(idOrSlug)?.let { decode(it.bookJson, Book.serializer()) }
            ?: api.book(idOrSlug)

    /**
     * The library's recommended layout for [book], or null if it can't say. Never fails: anything
     * that ends the session has already been reported by LibraryApi. An answer is remembered even
     * if nobody is waiting for it any more.
     */
    fun layoutFor(book: Book, online: Boolean): Deferred<RecommendedLayout?> {
        val known = book.recommendedLayout
        if (known != null || !online) return CompletableDeferred(known)
        return scope.async {
            val found = try {
                api.layout(book.id)
            } catch (_: IOException) {
                null
            } catch (_: LibraryException) {
                null
            }
            if (found != null) rememberLayout(book.id, found)
            found
        }
    }

    private suspend fun rememberLayout(id: String, layout: RecommendedLayout) = cachedBooks.withLock {
        fun with(json: String) = decode(json, Book.serializer())?.let { encode(it.copy(pageLayout = layout.code)) }
        dao.book(id)?.let { with(it.json) }?.let { dao.updateBook(id, it) }
        dao.offlineFor(id)?.let { with(it.bookJson) }?.let { dao.updateOfflineBook(id, it) }
    }

    private fun encode(book: Book) = LibraryJson.encodeToString(Book.serializer(), book)

    /** The private full-size cover, in memory only. */
    suspend fun fullCover(bookId: String): ByteArray? = try {
        downloader.fetch(api.cover(bookId).url)
    } catch (_: IOException) {
        null
    } catch (_: LibraryException) {
        null
    }

    suspend fun progressFor(bookId: String): ProgressRow? = dao.progressFor(bookId)

    fun saveProgress(row: ProgressRow) = scope.launch { dao.putProgress(row) }

    /** Background upkeep. Returns false if reading events are still waiting to be sent. */
    suspend fun maintain(): Boolean {
        vault.purgeExpired()
        quietly { refreshPerson() }
        quietly { vault.renewAll() }
        return tracker.flush()
    }

    suspend fun close() {
        job.cancelAndJoin()
        db.close()
    }

    private fun <T> document(name: String, serializer: KSerializer<T>): Flow<T?> =
        dao.document(name).map { json -> json?.let { decode(it, serializer) } }

    private suspend fun <T> putDocument(name: String, serializer: KSerializer<T>, value: T) =
        dao.putDocument(DocumentRow(name, LibraryJson.encodeToString(serializer, value)))

    private fun <T> decode(json: String, serializer: KSerializer<T>): T? =
        runCatching { LibraryJson.decodeFromString(serializer, json) }.getOrNull()

    private companion object {
        const val SHELVES = "shelves"
        const val INBOX = "inbox"
    }
}

/** The book details saved alongside an offline copy. */
fun OfflineRow.book(): Book =
    runCatching { LibraryJson.decodeFromString(Book.serializer(), bookJson) }.getOrElse { Book(bookId) }
