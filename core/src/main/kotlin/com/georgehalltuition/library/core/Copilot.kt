package com.georgehalltuition.library.core

import java.time.Instant
import java.time.OffsetDateTime
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okio.BufferedSource

/** A printable sheet Copilot made. */
@Serializable
data class CopilotFile(
    val id: String,
    @SerialName("book_id") val bookId: String = "",
    val kind: String = "",
    val label: String = "",
    val title: String = "",
    val filename: String = "",
    @SerialName("created_at") val createdAt: String? = null,
) {
    /** The library's name for it, made safe to offer as a file name. */
    val safeFilename: String
        get() {
            val name = filename.ifBlank { title }.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trim('.')
                .ifBlank { "Copilot sheet" }
            return if (name.endsWith(".pdf", ignoreCase = true)) name else "$name.pdf"
        }
}

@Serializable
data class CopilotMessage(
    val id: String = "",
    val role: String = "",
    val content: String = "",
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class CopilotCard(val kind: String = "ask", val label: String, val prompt: String) {
    val makes get() = kind == "make"

    companion object {
        /** Shown when the library can't suggest any. */
        fun standard(title: String) = listOf(
            CopilotCard("make", "Make me flashcards", "Make me flashcards for $title"),
            CopilotCard("make", "Make me a summary sheet", "Make me a summary sheet for $title"),
            CopilotCard("make", "Make me a recap quiz", "Make me a recap of $title so far"),
        )
    }
}

@Serializable
data class CopilotQuestion(
    val question: String,
    val page: Int? = null,
    val total: Int? = null,
    @SerialName("page_text") val pageText: String? = null,
    @SerialName("page_image") val pageImage: String? = null,
    val since: String? = null,
    val stream: Boolean = true,
) {
    companion object {
        const val MAX_QUESTION = 1500
        const val MAX_PAGE_TEXT = 20_000
        /** With less text than this on the page, a picture of it is sent as well. */
        const val LITTLE_TEXT = 40
        const val MAX_IMAGE = 1_500_000
    }
}

/** What is on the page when a question is sent. Held in memory only. */
class PageContext(
    val page: Int? = null,
    val total: Int? = null,
    val text: String? = null,
    val image: String? = null,
)

object PageImage {
    private const val PREFIX = "data:image/jpeg;base64,"

    /**
     * [encode] draws the page as a JPEG with the given long edge and quality.
     * Smaller and rougher pictures are tried until one is within the library's limit.
     */
    fun dataUrl(limit: Int = CopilotQuestion.MAX_IMAGE, encode: (longEdge: Int, quality: Int) -> ByteArray?): String? {
        for ((edge, quality) in listOf(1024 to 60, 1024 to 40, 768 to 40, 512 to 35)) {
            val jpeg = encode(edge, quality) ?: return null
            if (PREFIX.length + (jpeg.size + 2) / 3 * 4 <= limit) return PREFIX + Base64.getEncoder().encodeToString(jpeg)
        }
        return null
    }
}

/** One line of an answer as it arrives. */
sealed interface CopilotEvent {
    data class Delta(val text: String) : CopilotEvent
    data class Sheet(val name: String?, val data: JsonElement?, val file: CopilotFile?) : CopilotEvent
    data object Done : CopilotEvent
    data class Error(val message: String?) : CopilotEvent
    data object Unknown : CopilotEvent
}

object CopilotStream {
    /** Null for a blank line. Anything unrecognised is [CopilotEvent.Unknown], never a failure. */
    fun parse(line: String): CopilotEvent? {
        if (line.isBlank()) return null
        val json = runCatching { LibraryJson.parseToJsonElement(line) as JsonObject }
            .getOrElse { return CopilotEvent.Unknown }
        fun text(name: String) = (json[name] as? JsonPrimitive)?.contentOrNull
        return when (text("t")) {
            "delta" -> CopilotEvent.Delta(text("text").orEmpty())
            "sheet" -> CopilotEvent.Sheet(
                text("name"), json["data"],
                (json["file"] as? JsonObject)?.let {
                    runCatching { LibraryJson.decodeFromJsonElement(CopilotFile.serializer(), it) }.getOrNull()
                },
            )
            "done" -> CopilotEvent.Done
            "error" -> CopilotEvent.Error(text("message"))
            else -> CopilotEvent.Unknown
        }
    }

    /** Reads whole lines, however the network happened to split them. Blocks between lines. */
    inline fun read(source: BufferedSource, emit: (CopilotEvent) -> Unit) {
        while (true) {
            val event = parse(source.readUtf8Line() ?: return)
            if (event != null) emit(event)
        }
    }
}

object CopilotHistory {
    private const val OPEN = "(Sheet made: "

    /** An earlier answer without its closing "(Sheet made: …)" lines, and the titles they named. */
    fun split(content: String): Pair<String, List<String>> {
        val lines = content.trimEnd().lines().toMutableList()
        val titles = ArrayDeque<String>()
        while (lines.isNotEmpty()) {
            val last = lines.last().trim()
            if (last.startsWith(OPEN) && last.endsWith(")")) {
                titles.addFirst(last.removePrefix(OPEN).removeSuffix(")").trim())
            } else if (last.isNotEmpty() || titles.isEmpty()) {
                break
            }
            lines.removeAt(lines.lastIndex)
        }
        return lines.joinToString("\n").trimEnd() to titles
    }

    fun time(iso: String?): Instant? = iso?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
}
