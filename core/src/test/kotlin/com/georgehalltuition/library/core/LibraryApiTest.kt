package com.georgehalltuition.library.core

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class LibraryApiTest {
    private val server = MockWebServer()
    private val refreshes = AtomicInteger()
    private var refreshReply = { n: Int -> json(200, """{"access_token":"new$n","refresh_token":"r$n","expires_in":3600}""") }
    private var route: (RecordedRequest) -> MockResponse = { json(200, "{}") }
    private val seen = mutableListOf<RecordedRequest>()
    private val fatal = mutableListOf<LibraryException>()

    private class Store(var value: TokenSet?) : TokenStore {
        override suspend fun load() = value
        override suspend fun save(tokens: TokenSet?) { value = tokens }
    }

    private lateinit var store: Store
    private lateinit var oauth: OAuthClient
    private lateinit var api: LibraryApi

    private fun json(code: Int, body: String) = MockResponse.Builder().code(code).body(body).build()

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(seen) { seen += request }
                return when (request.url.encodedPath) {
                    "/v1" -> json(200, """{"oauth":{"authorization_endpoint":"${server.url("/auth")}",
                        "token_endpoint":"${server.url("/token")}","registration_endpoint":"${server.url("/register")}"}}""")
                    "/token" -> refreshReply(refreshes.incrementAndGet())
                    else -> route(request)
                }
            }
        }
        server.start()
        store = Store(TokenSet("old", "r0", Long.MAX_VALUE))
        oauth = OAuthClient(HttpClients.api(), server.url("/v1").toString(), "client", requireHttps = false)
        api = LibraryApi(HttpClients.api(), server.url("/v1").toString(), TokenManager(store, oauth))
        api.onFatal = { synchronized(fatal) { fatal += it } }
    }

    @After fun tearDown() {
        assertTrue(seen.none { it.url.encodedPath == "/register" })
        server.close()
    }

    private fun bearer(r: RecordedRequest) = r.headers["Authorization"]

    @Test fun `a burst of 401s refreshes once and everything succeeds`() = runBlocking {
        route = { if (bearer(it) == "Bearer old") json(401, """{"error":"unauthorized"}""") else json(200, """{"id":"u"}""") }
        List(8) { async { api.me() } }.awaitAll().forEach { assertEquals("u", it.id) }
        assertEquals(1, refreshes.get())
        assertEquals("r1", store.value?.refreshToken)
        assertTrue(fatal.isEmpty())
    }

    @Test fun `refreshes before expiry`() = runBlocking {
        store.value = TokenSet("old", "r0", System.currentTimeMillis() + 5_000)
        route = { json(200, """{"id":"${bearer(it)}"}""") }
        assertEquals("Bearer new1", api.me().id)
    }

    @Test fun `a refused refresh ends the session and wipes tokens`() {
        route = { json(401, """{"error":"unauthorized"}""") }
        refreshReply = { json(400, """{"error":"invalid_grant"}""") }
        assertThrows(SessionEndedException::class.java) { runBlocking { api.me() } }
        assertNull(store.value)
        assertTrue(fatal.single() is SessionEndedException)
    }

    @Test fun `an unwell token server does not sign anyone out`() {
        route = { json(401, """{"error":"unauthorized"}""") }
        refreshReply = { json(503, "") }
        assertThrows(ApiException::class.java) { runBlocking { api.me() } }
        assertNotNull(store.value)
        assertTrue(fatal.isEmpty())
    }

    @Test fun `invalid_client blocks without a refresh`() {
        route = { json(401, """{"error":"invalid_client","message":"Not approved"}""") }
        val e = assertThrows(AppNotApprovedException::class.java) { runBlocking { api.me() } }
        assertTrue(e.message!!.contains("Not approved"))
        assertEquals(0, refreshes.get())
        assertTrue(fatal.single() is AppNotApprovedException)
    }

    @Test fun `account_disabled carries the server's message`() {
        route = { json(403, """{"error":"account_disabled","message":"Ask the office"}""") }
        val e = assertThrows(ApiException::class.java) { runBlocking { api.me() } }
        assertTrue(e.isAccountDisabled)
        assertEquals("Ask the office", e.message)
        assertSame(e, fatal.single())
    }

    @Test fun `forbidden is not fatal`() {
        route = { json(403, """{"error":"forbidden","message":"No"}""") }
        assertThrows(ApiException::class.java) { runBlocking { api.recipients("a") } }
        assertTrue(fatal.isEmpty())
    }

    @Test fun `pages through the whole catalogue`() = runBlocking {
        route = { r ->
            val offset = r.url.queryParameter("offset")!!.toInt()
            assertEquals("200", r.url.queryParameter("limit"))
            val rows = (offset until minOf(offset + 200, 450)).joinToString(",") { """{"id":"b$it","title":"T$it"}""" }
            json(200, """{"data":[$rows],"total":450}""")
        }
        assertEquals(450, api.allBooks().size)
        assertEquals(3, seen.count { it.url.encodedPath == "/v1/books" })
    }

    @Test fun `decodes the documented and the awkward shapes`() = runBlocking {
        route = {
            json(200, """{"data":[
              {"id":"1","title":"A","authors":["X","Y"],"format":"pdf","page_count":12,"series":{"id":"s","title":"S","index":2},
               "shelves":[{"id":"h","name":"Maths","category":null}],"metadata":{"k":[1]},"cover_thumb_url":null},
              {"id":2,"title":null,"authors":null,"series":null},
              {"title":"no id"},
              {"id":"3","authors":[{"name":"Z"}],"series":"Plain"}],"total":4}""")
        }
        val books = api.allBooks()
        assertEquals(listOf("1", "2", "3"), books.map { it.id })
        assertEquals("X, Y", books[0].authorLine)
        assertEquals("S, book 2", books[0].series!!.label)
        assertEquals("Untitled", books[1].title)
        assertEquals("Z", books[2].authorLine)
        assertEquals("Plain", books[2].series!!.title)
    }

    @Test fun `asks for a book's layout`() = runBlocking {
        var answer = ""
        route = { json(200, """{"page_layout":$answer}""") }
        for ((sent, read) in mapOf(
            "\"single\"" to RecommendedLayout.SINGLE, "\"spread_from_1\"" to RecommendedLayout.SPREAD_FROM_1,
            "\"spread_from_2\"" to RecommendedLayout.SPREAD_FROM_2, "null" to null, "{}" to null, "7" to null,
        )) {
            answer = sent
            assertEquals(read, api.layout("b1"))
        }
        val request = seen.last()
        assertEquals("POST", request.method)
        assertEquals("/v1/books/b1/layout", request.url.encodedPath)
        assertEquals("{}", request.body?.utf8())
        assertEquals("Bearer old", bearer(request))
    }

    @Test fun `layout errors are handled like any other call's`() {
        route = { json(404, """{"error":"not_found"}""") }
        assertThrows(ApiException::class.java) { runBlocking { api.layout("b1") } }
        assertTrue(fatal.isEmpty())

        route = { if (bearer(it) == "Bearer old") json(401, """{"error":"unauthorized"}""") else json(200, """{"page_layout":"single"}""") }
        assertEquals(RecommendedLayout.SINGLE, runBlocking { api.layout("b1") })
        assertEquals(1, refreshes.get())

        route = { json(401, """{"error":"invalid_client"}""") }
        assertThrows(AppNotApprovedException::class.java) { runBlocking { api.layout("b1") } }
        assertEquals(1, refreshes.get())

        route = { json(403, """{"error":"account_disabled","message":"Ask the office"}""") }
        assertThrows(ApiException::class.java) { runBlocking { api.layout("b1") } }
        assertEquals("Ask the office", fatal.last().message)
    }

    @Test fun `request bodies match the contract`() = runBlocking {
        api.markRead(null)
        api.markRead("x")
        api.share(ShareRequest("b", listOf("p"), null))
        api.readingEvents(ReadingEventsRequest("b", "s", listOf(ReadingEvent("open", 1, 9, "t"))))
        assertEquals(
            listOf("{}", """{"id":"x"}""", """{"book":"b","recipients":["p"]}""",
                """{"book":"b","session":"s","events":[{"kind":"open","page":1,"total":9,"at":"t"}]}"""),
            seen.map { it.body!!.utf8() },
        )
    }

    @Test fun `ids are escaped, not treated as paths`() = runBlocking {
        route = { json(200, """{"id":"z"}""") }
        api.book("a/../me")
        assertEquals("/v1/books/a%2F..%2Fme", seen.single().url.encodedPath)
    }

    @Test fun `authorization url has every required parameter`() = runBlocking {
        val attempt = Pkce.newAttempt()
        val url = okhttp3.HttpUrl.Companion.run { oauth.authorizationUrl(oauth.discover(), attempt).toHttpUrl() }
        assertEquals("code", url.queryParameter("response_type"))
        assertEquals("ghlibrary://oauth/callback", url.queryParameter("redirect_uri"))
        assertEquals("openid email profile", url.queryParameter("scope"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertEquals(attempt.challenge, url.queryParameter("code_challenge"))
        assertEquals(attempt.state, url.queryParameter("state"))
    }

    @Test fun `book links get no token, and failures are not mistaken for lost access`() {
        val downloader = BookDownloader(HttpClients.bookDownload(), requireHttps = false)
        route = { json(200, "bytes") }
        assertEquals("bytes", String(runBlocking { downloader.fetch(server.url("/f?sig=1").toString()) }))
        assertNull(bearer(seen.single()))
        route = { json(403, "") }
        val e = assertThrows(IOException::class.java) { runBlocking { downloader.fetch(server.url("/f").toString()) } }
        assertEquals(CopyAction.KEEP, Licence.actionFor(e))
        assertThrows(DownloadException::class.java) {
            runBlocking { BookDownloader(HttpClients.bookDownload()).fetch("http://example.com/x") }
        }
    }

    // Copilot

    private fun copilot() = api.copilot("book-1") { "Once upon a time" }

    @Test fun `a question streams with the token, once, after a refresh`() = runBlocking {
        route = {
            if (bearer(it) == "Bearer old") json(401, """{"error":"unauthorized"}""")
            else json(200, "{\"t\":\"delta\",\"text\":\"Tall \"}\n{\"t\":\"delta\",\"text\":\"plants\"}\n{\"t\":\"done\"}\n")
        }
        val got = copilot().ask(CopilotQuestion("What?", page = 3, since = "2026-12-25T18:00:00Z")).toList()
        assertEquals(listOf(CopilotEvent.Delta("Tall "), CopilotEvent.Delta("plants"), CopilotEvent.Done), got)
        val asked = seen.filter { it.url.encodedPath == "/v1/books/book-1/copilot/ask" }
        assertEquals(listOf("Bearer old", "Bearer new1"), asked.map(::bearer))
        val body = asked.last().body!!.utf8()
        assertTrue(body, body.contains("\"stream\":true") && body.contains("\"page\":3") && !body.contains("page_image"))
        assertEquals(1, refreshes.get())
    }

    @Test fun `words arrive before the answer is finished, and leaving cancels the request`() = runBlocking {
        val line = "{\"t\":\"delta\",\"text\":\"Hello\"}\n"
        route = {
            MockResponse.Builder().code(200).body(line.repeat(200))
                .throttleBody(line.length.toLong(), 100, TimeUnit.MILLISECONDS).build()
        }
        val began = System.nanoTime()
        assertEquals(CopilotEvent.Delta("Hello"), copilot().ask(CopilotQuestion("Q")).first())
        assertTrue((System.nanoTime() - began) / 1_000_000 < 5_000)
    }

    @Test fun `busy, unavailable and disabled come through as they are`() {
        route = { json(429, """{"error":"copilot_busy","message":"Copilot is busy right now. Please try again in a moment."}""") }
        val e = assertThrows(ApiException::class.java) { runBlocking { copilot().ask(CopilotQuestion("Q")).toList() } }
        assertEquals(429, e.status)
        assertEquals(1, seen.count { it.url.encodedPath.endsWith("/ask") })
        route = { json(403, """{"error":"account_disabled","message":"Off"}""") }
        assertThrows(ApiException::class.java) { runBlocking { copilot().messages() } }
        assertTrue((fatal.single() as ApiException).isAccountDisabled)
    }

    @Test fun `cards send the opening text and messages and files are read`() = runBlocking {
        route = {
            when (it.url.encodedPath.substringAfterLast('/')) {
                "suggestions" -> json(200, """{"data":[{"kind":"make","label":"L","prompt":"P"},{"odd":1}],"limits":{}}""")
                "messages" -> json(200, """{"data":[{"id":"1","role":"user","content":"Hi","created_at":"2026-12-25T18:01:02.123Z"}]}""")
                else -> json(200, """{"data":[{"id":"f","title":"T","url":"https://elsewhere.invalid/x"}]}""")
            }
        }
        assertEquals("P", copilot().cards().single().prompt)
        assertTrue(seen.last().body!!.utf8().contains("Once upon a time"))
        assertEquals("Hi", copilot().messages().single().content)
        assertEquals("f", copilot().files().single().id)
    }

    @Test fun `a sheet is fetched from the library with the token`() {
        runBlocking {
            route = { json(200, "%PDF-1.7 sheet") }
            assertTrue(String(api.copilotSheet("id/../x")).startsWith("%PDF-"))
            assertEquals("Bearer old", bearer(seen.last()))
            assertEquals("/v1/copilot/files/id%2F..%2Fx", seen.last().url.encodedPath)
        }
        route = { json(404, """{"error":"file_not_found","message":"No"}""") }
        val e = assertThrows(ApiException::class.java) { runBlocking { api.copilotSheet("f") } }
        assertEquals("file_not_found", e.code)
        route = { json(200, "<html>") }
        assertThrows(InvalidResponseException::class.java) { runBlocking { api.copilotSheet("f") } }
    }
}
