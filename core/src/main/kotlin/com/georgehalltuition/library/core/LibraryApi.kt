package com.georgehalltuition.library.core

import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * The library API. Every call carries the bearer token, and a 401 is retried once
 * after a refresh. Errors that affect the whole session also go to [onFatal].
 */
class LibraryApi(
    private val http: OkHttpClient,
    private val base: String,
    private val tokens: TokenManager,
) {
    @Volatile var onFatal: (LibraryException) -> Unit = {}

    suspend fun me(): Me = one(get("me"), Me.serializer())

    suspend fun books(limit: Int = PAGE_SIZE, offset: Int = 0, q: String? = null, shelfId: String? = null): BookPage {
        val root = get("books", "limit" to "$limit", "offset" to "$offset", "q" to q, "shelf_id" to shelfId)
        val raw = items(root) ?: throw InvalidResponseException()
        val total = ((root as? JsonObject)?.get("total") as? JsonPrimitive)?.intOrNull
        return BookPage(decodeList(raw, Book.serializer()), raw.size, total)
    }

    /** The whole catalogue, 200 at a time. */
    suspend fun allBooks(): List<Book> {
        val found = LinkedHashMap<String, Book>()
        var offset = 0
        while (true) {
            val page = books(offset = offset)
            page.books.forEach { found[it.id] = it }
            offset += page.received
            if (page.received == 0 || offset >= (page.total ?: Int.MAX_VALUE)) break
        }
        return found.values.toList()
    }

    suspend fun book(idOrSlug: String): Book = one(get("books/", idOrSlug), Book.serializer())

    suspend fun file(idOrSlug: String): FileGrant = one(post("books/", idOrSlug, "file"), FileGrant.serializer())

    suspend fun cover(idOrSlug: String): CoverGrant = one(post("books/", idOrSlug, "cover"), CoverGrant.serializer())

    /** The best page layout for a book; the library works it out the first time it's asked. */
    suspend fun layout(idOrSlug: String): RecommendedLayout? {
        val answer = (post("books/", idOrSlug, "layout") as? JsonObject)?.get("page_layout") as? JsonPrimitive
        return RecommendedLayout.parse(answer?.contentOrNull)
    }

    suspend fun shelves(): List<Shelf> = decodeList(items(get("shelves")), Shelf.serializer())

    suspend fun inbox(): Inbox {
        val root = get("inbox") as? JsonObject ?: throw InvalidResponseException()
        val items = decodeList(root["items"], InboxItem.serializer())
        return Inbox((root["unread"] as? JsonPrimitive)?.intOrNull ?: items.count { !it.isRead }, items)
    }

    /** Marks one item read, or everything when [id] is null. */
    suspend fun markRead(id: String?) {
        val body = JsonObject(id?.let { mapOf("id" to JsonPrimitive(it)) } ?: emptyMap())
        send("POST", listOf("inbox", "read"), body = body.toString())
    }

    suspend fun recipients(q: String): List<Recipient> =
        decodeList(items(get("recipients", "q" to q)), Recipient.serializer())

    suspend fun share(request: ShareRequest) {
        send("POST", listOf("shares"), body = LibraryJson.encodeToString(ShareRequest.serializer(), request))
    }

    suspend fun readingEvents(request: ReadingEventsRequest) {
        send(
            "POST", listOf("reading-events"),
            body = LibraryJson.encodeToString(ReadingEventsRequest.serializer(), request),
        )
    }

    private suspend fun get(path: String, vararg query: Pair<String, String?>) =
        send("GET", listOf(path), query.toList())

    private suspend fun get(prefix: String, id: String) = send("GET", listOf(prefix.trimEnd('/'), id))

    private suspend fun post(prefix: String, id: String, action: String) =
        send("POST", listOf(prefix.trimEnd('/'), id, action), body = "{}")

    private suspend fun send(
        method: String,
        path: List<String>,
        query: List<Pair<String, String?>> = emptyList(),
        body: String? = null,
    ): JsonElement {
        val url = base.toHttpUrl().newBuilder().apply {
            path.forEach(::addPathSegment)
            query.forEach { (k, v) -> if (!v.isNullOrBlank()) addQueryParameter(k, v) }
        }.build()
        val request = Request.Builder().url(url).header("Accept", "application/json")
            .method(method, body?.toRequestBody(JSON)).build()
        val text = exchange(http, request) { it.body.string() }
        if (text.isBlank()) return JsonObject(emptyMap())
        return runCatching { LibraryJson.parseToJsonElement(text) }.getOrElse { throw InvalidResponseException() }
    }

    /**
     * Sends [request] as the signed-in person and hands a successful reply to [read], off the main
     * thread. Cancelling cancels the call, even part-way through reading.
     */
    private suspend fun <T> exchange(client: OkHttpClient, request: Request, read: suspend (Response) -> T): T {
        suspend fun <R> attempt(token: String, use: suspend (Response) -> R): R = coroutineScope {
            val call = client.newCall(request.newBuilder().header("Authorization", "Bearer $token").build())
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { call.cancel() }
            }
            try {
                call.await().use { response ->
                    response.headers.getDate("Date")?.let { clockError = it.time - System.currentTimeMillis() }
                    withContext(Dispatchers.IO) { use(response) }
                }
            } catch (e: IOException) {
                // The person left, so the closed connection isn't a fault.
                currentCoroutineContext().ensureActive()
                throw e
            } finally {
                watcher.cancel()
            }
        }
        suspend fun succeed(response: Response): T {
            if (response.code !in 200..299) throw errorFrom(response.code, response.body.string())
            return read(response)
        }
        try {
            val token = tokens.accessToken()
            var refused = false
            val first = attempt(token) { response ->
                if (response.code == 401) {
                    // A refresh can't fix an unapproved client.
                    errorFrom(401, response.body.string()).let { if (it is AppNotApprovedException) throw it }
                    refused = true
                    null
                } else {
                    succeed(response)
                }
            }
            @Suppress("UNCHECKED_CAST")
            if (!refused) return first as T
            return attempt(tokens.accessTokenAfter401(token)) { response ->
                if (response.code == 401) {
                    throw errorFrom(401, response.body.string()) as? AppNotApprovedException ?: SessionEndedException()
                }
                succeed(response)
            }
        } catch (e: LibraryException) {
            if (e is SessionEndedException || e is AppNotApprovedException ||
                (e is ApiException && (e.isAccountDisabled || e.isAppReadingNotAllowed))
            ) {
                onFatal(e)
            }
            throw e
        }
    }

    /** How far this device's clock is from the library's, so a new chat starts at the library's "now". */
    @Volatile private var clockError = 0L

    fun libraryTime(): Instant = Instant.ofEpochMilli(System.currentTimeMillis() + clockError)

    // Copilot. Answers can take a while to begin, so these calls wait longer.

    private val patient by lazy { http.newBuilder().readTimeout(120, TimeUnit.SECONDS).build() }

    fun copilot(bookId: String, openingText: suspend () -> String?): CopilotService = object : CopilotService {
        override suspend fun cards(): List<CopilotCard> {
            val text = openingText()?.take(4000)?.takeIf { it.isNotBlank() }
            val body = JsonObject(text?.let { mapOf("page_text" to JsonPrimitive(it)) } ?: emptyMap())
            return decodeList(items(call("POST", "suggestions", body.toString())), CopilotCard.serializer())
        }

        override suspend fun messages() =
            decodeList(items(call("GET", "messages")), CopilotMessage.serializer())

        override suspend fun files() = decodeList(items(call("GET", "files")), CopilotFile.serializer())

        private suspend fun call(method: String, name: String, body: String? = null) =
            LibraryJson.parseToJsonElement(exchange(patient, request(method, name, body)) { it.body.string() })

        override fun ask(question: CopilotQuestion): Flow<CopilotEvent> = channelFlow {
            val body = AskJson.encodeToString(CopilotQuestion.serializer(), question)
            exchange(patient, request("POST", "ask", body)) { response ->
                CopilotStream.read(response.body.source()) { send(it) }
            }
        }

        override suspend fun bookExists() = try {
            book(bookId)
            true
        } catch (e: ApiException) {
            !e.meansBookGone
        }

        private fun request(method: String, name: String, body: String?) = Request.Builder()
            .url(
                base.toHttpUrl().newBuilder().addPathSegment("books").addPathSegment(bookId)
                    .addPathSegment("copilot").addPathSegment(name)
                    .apply { if (name == "messages") addQueryParameter("limit", "200") }.build(),
            )
            // Compression would hold words back until there are enough of them.
            .header("Accept-Encoding", "identity")
            .method(method, body?.toRequestBody(JSON)).build()
    }

    /**
     * A sheet as the library designed it. The address is built here rather than taken from the
     * reply, so the token can only ever go to the library.
     */
    suspend fun copilotSheet(id: String): ByteArray {
        val url = base.toHttpUrl().newBuilder().addPathSegment("copilot").addPathSegment("files").addPathSegment(id).build()
        val bytes = exchange(patient, Request.Builder().url(url).header("Accept", "application/pdf").build()) { it.body.bytes() }
        if (bytes.size < 5 || String(bytes, 0, 5, Charsets.US_ASCII) != "%PDF-") throw InvalidResponseException()
        return bytes
    }

    private fun items(root: JsonElement): JsonArray? =
        root as? JsonArray ?: (root as? JsonObject)?.get("data") as? JsonArray

    private fun <T> one(root: JsonElement, serializer: KSerializer<T>): T {
        val wrapped = (root as? JsonObject)?.get("data") as? JsonObject
        return runCatching { LibraryJson.decodeFromJsonElement(serializer, wrapped ?: root) }
            .getOrElse { throw InvalidResponseException() }
    }

    companion object {
        const val PAGE_SIZE = 200
        private val AskJson = Json(LibraryJson) { encodeDefaults = true }
        private val JSON = "application/json".toMediaType()
    }
}
