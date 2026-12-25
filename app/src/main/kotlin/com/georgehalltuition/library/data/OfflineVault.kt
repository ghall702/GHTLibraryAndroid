package com.georgehalltuition.library.data

import android.util.Base64
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.BookCipher
import com.georgehalltuition.library.core.BookDownloader
import com.georgehalltuition.library.core.CopyAction
import com.georgehalltuition.library.core.FileGrant
import com.georgehalltuition.library.core.InvalidResponseException
import com.georgehalltuition.library.core.LibraryApi
import com.georgehalltuition.library.core.LibraryException
import com.georgehalltuition.library.core.LibraryJson
import com.georgehalltuition.library.core.Licence
import com.georgehalltuition.library.core.StorageException
import com.georgehalltuition.library.core.parseInstant
import com.georgehalltuition.library.core.userMessage
import com.georgehalltuition.library.security.Sealer
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LoadedBook(val bytes: ByteArray, val format: String)

/**
 * Books kept for offline reading.
 *
 * Only ciphertext is ever written, to `filesDir/ghl_vault/<random uuid>.ghl`. The per-book key
 * is wrapped by the Android Keystore and stored in the encrypted database.
 */
class OfflineVault(
    private val dir: File,
    private val ownerId: String,
    private val dao: LibraryDao,
    private val api: LibraryApi,
    private val downloader: BookDownloader,
    private val sealer: Sealer,
    private val scope: CoroutineScope,
    private val mayKeepBooks: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    val entries: Flow<List<OfflineRow>> = dao.offline()

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    /** Downloads under way, by book. */
    val progress: StateFlow<Map<String, Float>> = _progress

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val messages: SharedFlow<String> = _messages

    /** Guards the index and the files it points to. Never held during a download. */
    private val files = Mutex()
    private val renewing = Mutex()

    /** On start: drop other people's rows, expired copies, and files nothing points to. */
    suspend fun tidy() {
        purgeExpired()
        files.withLock {
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                File(dir, ".nomedia").createNewFile()
                val rows = dao.offlineNow()
                rows.filter { it.ownerId != ownerId || !File(dir, it.fileName).exists() }.forEach { delete(it) }
                val known = rows.map { it.fileName }.toSet()
                dir.listFiles().orEmpty().filter { it.name != ".nomedia" && it.name !in known }.forEach { it.delete() }
            }
        }
    }

    fun keep(book: Book) {
        if (!mayKeepBooks() || book.id in _progress.value) return
        _progress.update { it + (book.id to 0f) }
        scope.launch {
            try {
                val grant = api.file(book.id)
                val plain = downloader.fetch(grant.url) { p ->
                    // Whole percents are plenty; more would only redraw the screen.
                    val shown = (p * 100).toInt() / 100f
                    if (_progress.value[book.id] != shown) _progress.update { it + (book.id to shown) }
                }
                try {
                    store(book, grant, plain)
                } finally {
                    plain.fill(0)
                }
            } catch (e: LibraryException) {
                applyAnswer(book.id, e)
                _messages.tryEmit(e.userMessage())
            } catch (e: IOException) {
                _messages.tryEmit(e.userMessage())
            } catch (e: OutOfMemoryError) {
                _messages.tryEmit(e.userMessage())
            } finally {
                _progress.update { it - book.id }
            }
        }
    }

    private suspend fun store(book: Book, grant: FileGrant, plain: ByteArray) {
        val offline = grant.offline ?: throw InvalidResponseException()
        val keepUntil = parseInstant(offline.keepUntil)?.toEpochMilli() ?: throw InvalidResponseException()
        val key = runCatching { Base64.decode(offline.key, Base64.DEFAULT) }.getOrNull()
        if (key?.size != BookCipher.KEY_BYTES || offline.algorithm != "AES-256-GCM") throw InvalidResponseException()
        files.withLock {
            withContext(Dispatchers.IO + NonCancellable) {
                dir.mkdirs()
                val file = File(dir, "${UUID.randomUUID()}.ghl")
                try {
                    file.outputStream().buffered().use { BookCipher.encrypt(plain, key, it) }
                    val old = dao.offlineFor(book.id)
                    dao.putOffline(
                        OfflineRow(
                            bookId = book.id,
                            ownerId = ownerId,
                            fileName = file.name,
                            wrappedKey = sealer.seal(key, label(book.id)),
                            keepUntil = keepUntil,
                            renewedAt = now(),
                            sizeBytes = file.length(),
                            format = grant.format.ifEmpty { book.format },
                            bookJson = LibraryJson.encodeToString(Book.serializer(), book),
                        ),
                    )
                    old?.let { File(dir, it.fileName).delete() }
                } catch (e: Exception) {
                    file.delete()
                    throw if (e is IOException) StorageException() else e
                } finally {
                    key.fill(0)
                }
            }
        }
    }

    /** The saved copy, decrypted into memory; null if there isn't a usable one. */
    private suspend fun readSaved(bookId: String): LoadedBook? {
        purgeExpired()
        return files.withLock {
            val row = dao.offlineFor(bookId) ?: return null
            withContext(Dispatchers.IO) {
                try {
                    val key = sealer.open(row.wrappedKey, label(bookId))
                    try {
                        val plain = File(dir, row.fileName).inputStream().buffered().use { BookCipher.decrypt(it, key) }
                        LoadedBook(plain, row.format)
                    } finally {
                        key.fill(0)
                    }
                } catch (_: IOException) {
                    delete(row)
                    null
                } catch (_: GeneralSecurityException) {
                    delete(row)
                    null
                }
            }
        }
    }

    /** A book's bytes in memory: the saved copy if there is one, otherwise fresh from the library. */
    suspend fun load(book: Book, onProgress: (Float) -> Unit): LoadedBook {
        readSaved(book.id)?.let { return it }
        try {
            val grant = api.file(book.id)
            return LoadedBook(downloader.fetch(grant.url, onProgress), grant.format.ifEmpty { book.format })
        } catch (e: LibraryException) {
            applyAnswer(book.id, e)
            throw e
        }
    }

    suspend fun remove(bookId: String) = files.withLock { dao.offlineFor(bookId)?.let { delete(it) } }

    suspend fun removeAll() = files.withLock { dao.offlineNow().forEach { delete(it) } }

    /** Asks the library about each saved book: renews its 30 days, or deletes it. */
    suspend fun renewAll(force: Boolean = false) {
        if (!renewing.tryLock()) return
        try {
            purgeExpired()
            for (row in dao.offlineNow()) {
                if (!force && now() - row.renewedAt < RENEW_EVERY) continue
                try {
                    val grant = api.file(row.bookId)
                    val licence = grant.offline
                    if (licence == null) {
                        remove(row.bookId) // No longer allowed offline.
                        continue
                    }
                    val until = parseInstant(licence.keepUntil)?.toEpochMilli() ?: continue
                    dao.renewOffline(row.bookId, until, now())
                    // The library has confirmed the licence, so an earlier wrong clock no longer matters.
                    dao.putDocument(DocumentRow(LATEST_SEEN, now().toString()))
                } catch (e: LibraryException) {
                    when (applyAnswer(row.bookId, e)) {
                        CopyAction.DELETE_ALL_BOOKS -> return
                        else -> Unit
                    }
                } catch (_: IOException) {
                    return
                }
            }
        } finally {
            renewing.unlock()
        }
    }

    suspend fun purgeExpired() {
        val latest = maxOf(now(), dao.documentNow(LATEST_SEEN)?.toLongOrNull() ?: 0)
        dao.putDocument(DocumentRow(LATEST_SEEN, latest.toString()))
        files.withLock {
            dao.offlineNow().filter { Licence.isExpired(it.keepUntil, now(), latest) }.forEach { delete(it) }
        }
    }

    private suspend fun applyAnswer(bookId: String, error: LibraryException): CopyAction =
        Licence.actionFor(error).also {
            when (it) {
                CopyAction.KEEP -> Unit
                CopyAction.DELETE_THIS_BOOK -> remove(bookId)
                CopyAction.DELETE_ALL_BOOKS -> removeAll()
            }
        }

    private suspend fun delete(row: OfflineRow) = withContext(Dispatchers.IO + NonCancellable) {
        File(dir, row.fileName).delete()
        dao.deleteOffline(row.bookId)
    }

    private fun label(bookId: String) = "book:$ownerId:$bookId"

    companion object {
        const val DIRECTORY = "ghl_vault"
        private const val LATEST_SEEN = "latest_seen"
        /** Asking for a file also counts as opening the book, so not too often. */
        private const val RENEW_EVERY = 12 * 3600_000L

        fun wipe(dir: File) {
            dir.deleteRecursively()
        }
    }
}
