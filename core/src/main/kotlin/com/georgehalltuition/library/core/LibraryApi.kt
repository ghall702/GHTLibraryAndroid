package com.georgehalltuition.library.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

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
        try {
            val token = tokens.accessToken()
            var (status, text) = perform(request, token)
            if (status == 401) {
                // A refresh can't fix an unapproved client.
                errorFrom(status, text).let { if (it is AppNotApprovedException) throw it }
                val second = perform(request, tokens.accessTokenAfter401(token))
                status = second.first
                text = second.second
                if (status == 401) {
                    throw errorFrom(status, text) as? AppNotApprovedException ?: SessionEndedException()
                }
            }
            if (status !in 200..299) throw errorFrom(status, text)
            if (text.isBlank()) return JsonObject(emptyMap())
            return runCatching { LibraryJson.parseToJsonElement(text) }
                .getOrElse { throw InvalidResponseException() }
        } catch (e: LibraryException) {
            if (e is SessionEndedException || e is AppNotApprovedException ||
                (e is ApiException && (e.isAccountDisabled || e.isAppReadingNotAllowed))
            ) {
                onFatal(e)
            }
            throw e
        }
    }

    private suspend fun perform(request: Request, token: String): Pair<Int, String> {
        val authorised = request.newBuilder().header("Authorization", "Bearer $token").build()
        return http.newCall(authorised).await().use { response ->
            withContext(Dispatchers.IO) { response.code to response.body.string() }
        }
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
        private val JSON = "application/json".toMediaType()
    }
}
