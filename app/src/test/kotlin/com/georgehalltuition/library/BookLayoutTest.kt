package com.georgehalltuition.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.BookDownloader
import com.georgehalltuition.library.core.HttpClients
import com.georgehalltuition.library.core.LibraryApi
import com.georgehalltuition.library.core.LibraryJson
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.core.OAuthClient
import com.georgehalltuition.library.core.RecommendedLayout
import com.georgehalltuition.library.core.TokenManager
import com.georgehalltuition.library.core.TokenSet
import com.georgehalltuition.library.core.TokenStore
import com.georgehalltuition.library.data.BookRow
import com.georgehalltuition.library.data.LibraryDatabase
import com.georgehalltuition.library.data.OfflineRow
import com.georgehalltuition.library.data.UserLibrary
import com.georgehalltuition.library.data.book
import com.georgehalltuition.library.security.Sealer
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Asking the library how a book reads best, and remembering what it says. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BookLayoutTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private var answer = { reply(200, """{"page_layout":"spread_from_2"}""") }
    private var catalogue = """{"data":[{"id":"b","title":"New title","page_layout":null}],"total":1}"""
    private val book = Book("b", title = "Old title", format = "pdf")
    private lateinit var db: LibraryDatabase
    private lateinit var library: UserLibrary

    private object NoSealer : Sealer {
        override fun seal(plain: ByteArray, label: String) = plain
        override fun open(sealed: ByteArray, label: String) = sealed
    }

    private fun reply(code: Int, body: String) = MockResponse.Builder().code(code).body(body).build()

    @Before fun setUp() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                asked += path
                return when {
                    path.endsWith("/layout") -> answer()
                    path.endsWith("/books") -> reply(200, catalogue)
                    path.endsWith("/shelves") -> reply(200, """{"data":[]}""")
                    path.endsWith("/me") -> reply(200, """{"id":"u"}""")
                    else -> reply(200, "{}")
                }
            }
        }
        server.start()
        db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build()
        val json = LibraryJson.encodeToString(Book.serializer(), book)
        db.dao().insertBooks(listOf(BookRow("b", 0, json)))
        db.dao().putOffline(OfflineRow("b", "u", "f", ByteArray(1), Long.MAX_VALUE, System.currentTimeMillis(), 1, "pdf", json))
        val tokens = object : TokenStore {
            override suspend fun load() = TokenSet("t", "r", Long.MAX_VALUE)
            override suspend fun save(tokens: TokenSet?) = Unit
        }
        val base = server.url("/v1").toString()
        val api = LibraryApi(HttpClients.api(), base, TokenManager(tokens, OAuthClient(HttpClients.api(), base, "c", requireHttps = false)))
        library = UserLibrary(
            Me("u"), db, api, BookDownloader(HttpClients.bookDownload(), requireHttps = false), NoSealer,
            File(context.filesDir, "layout-test"), savePerson = {}, onUnsentEvents = {},
        )
    }

    @After fun tearDown() = runBlocking {
        library.close()
        server.close()
    }

    private suspend fun saved() = LibraryJson.decodeFromString(Book.serializer(), db.dao().book("b")!!.json)
    private suspend fun until(done: suspend () -> Boolean) = withTimeout(10_000) { while (!done()) delay(20) }
    private fun calls() = asked.count { it == "/v1/books/b/layout" }

    @Test fun `asks once, then remembers, offline too`() = runBlocking {
        assertEquals(RecommendedLayout.SPREAD_FROM_2, library.layoutFor(book, online = true).await())
        assertEquals("spread_from_2", saved().pageLayout)
        assertEquals("spread_from_2", db.dao().offlineFor("b")!!.book().pageLayout)
        assertEquals("Old title", saved().title)
        assertEquals(RecommendedLayout.SPREAD_FROM_2, library.layoutFor(saved(), online = false).await())
        assertEquals(RecommendedLayout.SPREAD_FROM_2, library.layoutFor(saved(), online = true).await())
        assertEquals(1, calls())
    }

    @Test fun `offline it does not ask`() = runBlocking {
        assertNull(library.layoutFor(book, online = false).await())
        assertEquals(0, calls())
    }

    @Test fun `no answer is quietly no recommendation`() = runBlocking {
        for (bad in listOf(
            reply(404, """{"error":"not_found"}"""), reply(500, "oops"), reply(200, "<html>"), reply(200, ""),
            reply(200, """{"page_layout":null}"""),
        )) {
            answer = { bad }
            assertNull(library.layoutFor(book, online = true).await())
        }
        assertNull(saved().pageLayout)
    }

    @Test fun `an answer nobody waited for is still kept`() = runBlocking {
        library.layoutFor(book, online = true)
        until { saved().pageLayout == "spread_from_2" }
    }

    @Test fun `updating the catalogue keeps a layout it does not know, and takes one it does`() = runBlocking {
        library.layoutFor(book, online = true).await()
        library.refresh(force = true)
        until { saved().title == "New title" }
        assertEquals("spread_from_2", saved().pageLayout)
        until { !library.syncing.value }

        catalogue = """{"data":[{"id":"b","title":"Newer","page_layout":"single"}],"total":1}"""
        library.refresh(force = true)
        until { saved().title == "Newer" }
        assertEquals("single", saved().pageLayout)
        assertTrue(library.syncError.value == null)
    }
}
