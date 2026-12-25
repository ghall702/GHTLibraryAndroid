package com.georgehalltuition.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.BookDownloader
import com.georgehalltuition.library.core.EventQueue
import com.georgehalltuition.library.core.HttpClients
import com.georgehalltuition.library.core.LibraryApi
import com.georgehalltuition.library.core.OAuthClient
import com.georgehalltuition.library.core.ReadingEventsRequest
import com.georgehalltuition.library.core.TokenManager
import com.georgehalltuition.library.core.TokenSet
import com.georgehalltuition.library.core.TokenStore
import com.georgehalltuition.library.data.LibraryDatabase
import com.georgehalltuition.library.data.OfflineVault
import com.georgehalltuition.library.data.ReadingTracker
import com.georgehalltuition.library.data.RoomEventStore
import com.georgehalltuition.library.security.Sealer
import java.io.File
import java.security.GeneralSecurityException
import java.time.Instant
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The vault against a pretend library server: what lands on disk, and when it goes away. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class OfflineVaultTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dir = File(context.filesDir, "ghl_vault")
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val book = Book("book-1", title = "Secret Title", format = "pdf")
    private val content = "%PDF-1.7 plaintext marker ".repeat(5000).toByteArray()
    private val rawKey = ByteArray(32) { (it * 7).toByte() }
    private var clock = 1_800_000_000_000L
    private var keepUntil = clock + DAY * 30
    private var refusal: MockResponse? = null
    private lateinit var db: LibraryDatabase
    private lateinit var api: LibraryApi
    private lateinit var vault: OfflineVault

    /** Stands in for the Keystore, which Robolectric doesn't have. */
    private object XorSealer : Sealer {
        override fun seal(plain: ByteArray, label: String) = byteArrayOf(label.length.toByte()) + flip(plain)
        override fun open(sealed: ByteArray, label: String): ByteArray {
            if (sealed[0] != label.length.toByte()) throw GeneralSecurityException()
            return flip(sealed.copyOfRange(1, sealed.size))
        }
        private fun flip(b: ByteArray) = ByteArray(b.size) { (b[it].toInt() xor 0x5A).toByte() }
    }

    private fun reply(code: Int, body: String) = MockResponse.Builder().code(code).body(body).build()

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when {
                request.url.encodedPath == "/file" -> reply(200, String(content))
                refusal != null -> refusal!!
                else -> reply(
                    200,
                    """{"book_id":"book-1","url":"${server.url("/file?sig=abc")}","format":"pdf","offline":{
                       "key":"${Base64.getEncoder().encodeToString(rawKey)}","algorithm":"AES-256-GCM",
                       "keep_until":"${Instant.ofEpochMilli(keepUntil)}"}}""",
                )
            }
        }
        server.start()
        db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val tokens = object : TokenStore {
            override suspend fun load() = TokenSet("t", "r", Long.MAX_VALUE)
            override suspend fun save(tokens: TokenSet?) = Unit
        }
        val base = server.url("/v1").toString()
        val oauth = OAuthClient(HttpClients.api(), base, "c", requireHttps = false)
        api = LibraryApi(HttpClients.api(), base, TokenManager(tokens, oauth))
        vault = OfflineVault(
            dir, "user-1", db.dao(), api, BookDownloader(HttpClients.bookDownload(), requireHttps = false),
            XorSealer, scope, mayKeepBooks = { true }, now = { clock },
        )
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
        server.close()
        dir.deleteRecursively()
    }

    private fun saveBook() = runBlocking {
        vault.tidy()
        vault.keep(book)
        withTimeout(10_000) { vault.entries.first { it.isNotEmpty() }; vault.progress.first { it.isEmpty() } }
    }

    private fun copies() = dir.listFiles().orEmpty().filter { it.name != ".nomedia" }
    private fun rows() = runBlocking { db.dao().offlineNow() }
    private fun assertGone() { assertTrue(copies().isEmpty()); assertTrue(rows().isEmpty()) }

    @Test fun `only an anonymous encrypted file reaches the disk`() {
        saveBook()
        assertTrue(File(dir, ".nomedia").exists())
        assertTrue(copies().single().name.matches(Regex("[0-9a-f-]{36}\\.ghl")))
        val secrets = listOf("%PDF", "plaintext marker", "Secret Title", "book-1", "sig=abc", String(rawKey, Charsets.ISO_8859_1))
        (context.filesDir.walk() + context.cacheDir.walk()).filter { it.isFile }.forEach { file ->
            val text = String(file.readBytes(), Charsets.ISO_8859_1)
            secrets.forEach { assertFalse("${file.name} contains a secret", text.contains(it)) }
            assertFalse(file.extension in setOf("pdf", "epub"))
        }
        assertFalse(rows().single().wrappedKey.contentEquals(rawKey))
    }

    @Test fun `opens with no connection, then deletes itself after keep_until`() = runBlocking {
        saveBook()
        server.close()
        assertArrayEquals(content, vault.load(book) {}.bytes)
        clock = keepUntil + 1
        vault.purgeExpired()
        assertGone()
    }

    @Test fun `winding the clock back does not extend a copy`() = runBlocking {
        saveBook()
        clock = keepUntil - 1
        vault.purgeExpired()
        assertEquals(1, copies().size)
        clock = keepUntil + 1
        db.dao().putDocument(com.georgehalltuition.library.data.DocumentRow("latest_seen", "$clock"))
        clock -= DAY * 20
        vault.purgeExpired()
        assertGone()
    }

    @Test fun `renewing extends the licence without a new download`() = runBlocking {
        saveBook()
        val file = copies().single().name
        keepUntil += DAY * 10
        vault.renewAll(force = true)
        assertEquals(keepUntil, rows().single().keepUntil)
        assertEquals(file, copies().single().name)
    }

    @Test fun `lost access deletes the copy, server trouble does not`() = runBlocking {
        for ((status, code) in listOf(404 to "not_found", 404 to "no_file", 403 to "account_disabled", 403 to "app_reading_not_allowed")) {
            refusal = null
            saveBook()
            refusal = reply(503, "")
            vault.renewAll(force = true)
            assertEquals(1, copies().size)
            refusal = reply(status, """{"error":"$code","message":""}""")
            vault.renewAll(force = true)
            assertGone()
        }
    }

    @Test fun `a damaged copy is replaced by a fresh one from the library`() = runBlocking {
        saveBook()
        copies().single().let { f -> f.writeBytes(f.readBytes().also { it[500] = (it[500] + 1).toByte() }) }
        assertArrayEquals(content, vault.load(book) {}.bytes)
        assertGone()
    }

    @Test fun `stray files are swept up`() = runBlocking {
        saveBook()
        File(dir, "leftover.ghl").writeText("x")
        vault.tidy()
        assertEquals(1, copies().size)
    }

    @Test fun `reading events queue offline and arrive in order`() = runBlocking {
        val sent = mutableListOf<ReadingEventsRequest>()
        var online = false
        val queue = EventQueue(RoomEventStore(db.dao())) { if (!online) throw java.io.IOException() else synchronized(sent) { sent += it } }
        val tracker = ReadingTracker(db.dao(), queue, scope) {}
        tracker.newSession("book-1").run {
            showPage(1, 9); showPage(2, 9); setVisible(false); setVisible(false); setVisible(true); showPage(3, 9); close(); close()
        }
        withTimeout(10_000) { while (db.dao().events(100).size < 6) delay(20) }
        online = true
        assertTrue(tracker.flush())
        // The tracker may already have started sending by itself, so allow more than one batch.
        val events = synchronized(sent) { sent.flatMap { it.events } }
        assertEquals(listOf("open", "page", "hidden", "visible", "page", "close"), events.map { it.kind })
        assertEquals(listOf(1, 2, 2, 2, 3, 3), events.map { it.page })
        assertTrue(events.all { it.at.matches(Regex(".*[+-]\\d\\d:\\d\\d")) })
        assertTrue(db.dao().events(100).isEmpty())
    }

    private companion object { const val DAY = 86_400_000L }
}
