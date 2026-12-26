package com.georgehalltuition.library.core

import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.contentOrNull

/** Tolerant JSON: unknown keys, nulls and loosely typed values never break the app. */
val LibraryJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

@Serializable
data class Me(
    val id: String,
    val email: String = "",
    @SerialName("full_name") val fullName: String = "",
    val role: String = "",
    @SerialName("is_student") val isStudent: Boolean = false,
    @SerialName("can_send_books") val canSendBooks: Boolean = false,
    @SerialName("can_open_books_in_app") val canOpenBooksInApp: Boolean = true,
) {
    val displayName: String get() = fullName.ifBlank { email }
    val firstName: String get() = fullName.trim().substringBefore(' ')
}

@Serializable
data class Shelf(
    val id: String,
    val name: String = "Shelf",
    val category: String? = null,
    @SerialName("sort_order") val sortOrder: Double = 0.0,
    @SerialName("hidden_from_students") val hiddenFromStudents: Boolean = false,
)

@Serializable
data class Series(val id: String? = null, val title: String = "", val index: Double? = null) {
    val label: String
        get() = when {
            index == null -> title
            index % 1.0 == 0.0 -> "$title, book ${index.toInt()}"
            else -> "$title, book $index"
        }
}

@Serializable
data class Book(
    val id: String,
    val slug: String? = null,
    val title: String = "Untitled",
    @Serializable(with = AuthorsSerializer::class) val authors: List<String> = emptyList(),
    val summary: String? = null,
    val format: String = "",
    @SerialName("cover_thumb_url") val coverThumbUrl: String? = null,
    @SerialName("page_count") val pageCount: Int? = null,
    val isbn: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("hidden_from_students") val hiddenFromStudents: Boolean = false,
    @SerialName("default_spread_mode") val defaultSpreadMode: String? = null,
    @SerialName("page_layout") val pageLayout: String? = null,
    @Serializable(with = SeriesSerializer::class) val series: Series? = null,
    val shelves: List<Shelf> = emptyList(),
) {
    val authorLine: String get() = authors.joinToString(", ")
    val formatLabel: String get() = format.uppercase().ifEmpty { "BOOK" }
    val recommendedLayout: RecommendedLayout? get() = RecommendedLayout.parse(pageLayout)
    val createdInstant: Instant get() = parseInstant(createdAt) ?: Instant.EPOCH
}

data class BookPage(val books: List<Book>, val received: Int, val total: Int?)

@Serializable
data class InboxItem(
    val id: String,
    val title: String = "",
    val body: String? = null,
    @SerialName("is_read") val isRead: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("share_id") val shareId: String? = null,
    @SerialName("book_id") val bookId: String? = null,
    val slug: String? = null,
    @SerialName("book_title") val bookTitle: String? = null,
    @SerialName("sender_name") val senderName: String? = null,
)

@Serializable
data class Inbox(val unread: Int = 0, val items: List<InboxItem> = emptyList())

@Serializable
data class Recipient(
    val id: String,
    val email: String = "",
    @SerialName("full_name") val fullName: String = "",
    val role: String = "",
) {
    val displayName: String get() = fullName.ifBlank { email }
}

/** `POST /books/{id}/file`. Holds a live link and a key: never stored, logged or printed. */
@Serializable
class FileGrant(
    @SerialName("book_id") val bookId: String = "",
    val url: String,
    val format: String = "",
    val offline: OfflineGrant? = null,
)

@Serializable
class OfflineGrant(
    val key: String,
    val algorithm: String = "AES-256-GCM",
    @SerialName("keep_until") val keepUntil: String,
)

@Serializable
class CoverGrant(val url: String)

@Serializable
data class Discovery(val oauth: OAuthEndpoints)

@Serializable
data class OAuthEndpoints(
    @SerialName("authorization_endpoint") val authorizationEndpoint: String,
    @SerialName("token_endpoint") val tokenEndpoint: String,
)

@Serializable
class TokenSet(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMillis: Long,
)

@Serializable
data class ShareRequest(val book: String, val recipients: List<String>, val note: String? = null)

@Serializable
data class ReadingEvent(val kind: String, val page: Int? = null, val total: Int? = null, val at: String)

@Serializable
data class ReadingEventsRequest(val book: String, val session: String, val events: List<ReadingEvent>)

fun parseInstant(text: String?): Instant? =
    text?.let { runCatching { OffsetDateTime.parse(it.replace(' ', 'T')).toInstant() }.getOrNull() }

/** Decodes a list, skipping entries that don't fit rather than losing the whole page. */
fun <T> decodeList(element: JsonElement?, serializer: KSerializer<T>): List<T> =
    (element as? JsonArray).orEmpty().mapNotNull {
        runCatching { LibraryJson.decodeFromJsonElement(serializer, it) }.getOrNull()
    }

/** Accepts `["A"]`, `"A"`, `[{"name":"A"}]` or null. */
object AuthorsSerializer :
    JsonTransformingSerializer<List<String>>(ListSerializer(String.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement = when (element) {
        is JsonArray -> JsonArray(element.mapNotNull(::name))
        JsonNull -> JsonArray(emptyList())
        else -> JsonArray(listOfNotNull(name(element)))
    }

    private fun name(e: JsonElement): JsonElement? = when (e) {
        is JsonObject -> e["name"]
        is JsonPrimitive -> e
        else -> null
    }.takeIf { it is JsonPrimitive && !it.contentOrNull.isNullOrBlank() }
}

/** Accepts the documented object, or a bare title. */
object SeriesSerializer : JsonTransformingSerializer<Series>(Series.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonPrimitive) JsonObject(mapOf("title" to element)) else element
}
