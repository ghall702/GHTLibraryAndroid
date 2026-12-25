package com.georgehalltuition.library.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

/** An EPUB unpacked in memory. Nothing here touches the filesystem. */
class EpubBook private constructor(
    private val files: Map<String, ByteArray>,
    private val types: Map<String, String>,
    /** Chapter paths in reading order. */
    val spine: List<String>,
) {
    class InvalidEpubException : IOException("This book couldn’t be opened.")

    /** Whole-book page numbers that don't change with screen or text size. */
    private val chapterPages = spine.map { maxOf(1, (files.getValue(it).size + PAGE_BYTES - 1) / PAGE_BYTES) }
    val totalPages: Int = chapterPages.sum()

    fun bytes(path: String): ByteArray? = files[path]

    fun mimeType(path: String): String = types[path] ?: guessType(path)

    fun spineIndex(path: String): Int? = spine.indexOf(path).takeIf { it >= 0 }

    /** One-based page for a place in the book; [fraction] is how far through the chapter. */
    fun page(chapter: Int, fraction: Float): Int {
        val pages = chapterPages[chapter]
        val within = (fraction.coerceIn(0f, 1f) * pages).toInt().coerceAtMost(pages - 1)
        return chapterPages.take(chapter).sum() + within + 1
    }

    /**
     * The words around a place in the book, for Copilot. A short chapter comes whole; a long one
     * starts just before the page being read.
     */
    fun text(chapter: Int, fraction: Float = 0f, limit: Int = 12_000): String {
        val all = plainText(decode(files[spine.getOrNull(chapter) ?: return ""] ?: return ""))
        val start = (all.length * fraction.coerceIn(0f, 1f)).toInt() - limit / 8
        return all.substring(start.coerceIn(0, maxOf(0, all.length - limit))).take(limit)
    }

    /** Overwrites the decrypted contents. */
    fun wipe() = files.values.forEach { it.fill(0) }

    /** A chapter with the reader's layout and colours added to its head. */
    fun chapterHtml(path: String, css: String): ByteArray? {
        val raw = files[path] ?: return null
        val html = decode(raw)
        val extra = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, minimum-scale=1, maximum-scale=1\"/>" +
            "<style type=\"text/css\">$css</style>"
        val end = HEAD_END.find(html)
        val open = HTML_OPEN.find(html)
        val out = when {
            end != null -> html.substring(0, end.range.first) + extra + html.substring(end.range.first)
            open != null -> html.substring(0, open.range.last + 1) + "<head>$extra</head>" +
                html.substring(open.range.last + 1)
            else -> "<html><head>$extra</head><body>$html</body></html>"
        }
        // The text is now UTF-8, whatever it was before.
        return out.replaceFirst(XML_ENCODING, "$1utf-8$2").toByteArray()
    }

    companion object {
        private const val PAGE_BYTES = 2500
        private const val MAX_UNPACKED = 400L * 1024 * 1024
        private val HEAD_END = Regex("</head\\s*>", RegexOption.IGNORE_CASE)
        private val HTML_OPEN = Regex("<html[^>]*>", RegexOption.IGNORE_CASE)
        private val XML_ENCODING = Regex("(<\\?xml[^>]*encoding=[\"'])[^\"']+([\"'])", RegexOption.IGNORE_CASE)

        fun parse(epub: ByteArray, maxUnpacked: Long = MAX_UNPACKED): EpubBook {
            val files = try {
                unzip(epub, maxUnpacked)
            } catch (e: IllegalArgumentException) {
                throw InvalidEpubException()
            }
            val container = xml(files["META-INF/container.xml"])
            val opfPath = container.all("rootfile").firstOrNull()?.getAttribute("full-path")
                ?.let { resolve(it, "") } ?: throw InvalidEpubException()
            val opf = xml(files[opfPath])

            val byId = HashMap<String, String>()
            val types = HashMap<String, String>()
            for (item in opf.all("item")) {
                val path = resolve(item.getAttribute("href"), opfPath)
                byId[item.getAttribute("id")] = path
                item.getAttribute("media-type").takeIf { it.isNotBlank() }?.let { types[path] = it }
            }
            val refs = opf.all("itemref")
            fun paths(from: List<Element>) =
                from.mapNotNull { byId[it.getAttribute("idref")] }.filter { it in files }.distinct()
            val spine = paths(refs.filter { it.getAttribute("linear") != "no" }).ifEmpty { paths(refs) }
            if (spine.isEmpty()) throw InvalidEpubException()
            return EpubBook(files, types, spine)
        }

        private fun unzip(epub: ByteArray, max: Long): Map<String, ByteArray> {
            val files = HashMap<String, ByteArray>()
            var total = 0L
            ZipInputStream(ByteArrayInputStream(epub)).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val out = ByteArrayOutputStream()
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > max) throw InvalidEpubException()
                        out.write(buffer, 0, n)
                    }
                    files[entry.name.trimStart('/')] = out.toByteArray()
                }
            }
            return files
        }

        private fun xml(bytes: ByteArray?): Element {
            if (bytes == null) throw InvalidEpubException()
            return try {
                val builder = DocumentBuilderFactory.newInstance()
                    .apply { isNamespaceAware = true; isExpandEntityReferences = false }
                    .newDocumentBuilder()
                // Never fetch external DTDs or entities.
                builder.setEntityResolver { _, _ -> InputSource(ByteArrayInputStream(ByteArray(0))) }
                builder.setErrorHandler(null)
                builder.parse(ByteArrayInputStream(bytes)).documentElement
            } catch (e: Exception) {
                throw InvalidEpubException()
            }
        }

        private fun Element.all(name: String): List<Element> {
            val nodes = getElementsByTagNameNS("*", name)
            return (0 until nodes.length).map { nodes.item(it) as Element }
        }

        /** Resolves [href] against the file [from], staying inside the archive. */
        fun resolve(href: String, from: String): String {
            val clean = href.substringBefore('#')
            val decoded = runCatching { URLDecoder.decode(clean.replace("+", "%2B"), "UTF-8") }.getOrDefault(clean)
            val parts = ArrayDeque<String>()
            val base = if (decoded.startsWith("/")) "" else from.substringBeforeLast('/', "")
            for (part in "$base/$decoded".split('/')) {
                when (part) {
                    "", "." -> Unit
                    ".." -> parts.removeLastOrNull()
                    else -> parts.addLast(part)
                }
            }
            return parts.joinToString("/")
        }

        private fun decode(raw: ByteArray): String {
            fun at(i: Int) = raw.getOrNull(i)?.toInt()?.and(0xFF)
            return when {
                at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF -> String(raw, 3, raw.size - 3, Charsets.UTF_8)
                at(0) == 0xFF && at(1) == 0xFE -> String(raw, 2, raw.size - 2, Charsets.UTF_16LE)
                at(0) == 0xFE && at(1) == 0xFF -> String(raw, 2, raw.size - 2, Charsets.UTF_16BE)
                else -> {
                    val start = String(raw, 0, minOf(raw.size, 200), Charsets.ISO_8859_1)
                    val name = Regex("encoding=[\"']([^\"']+)").find(start)?.groupValues?.get(1)
                    val charset = name?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
                    String(raw, charset)
                }
            }
        }

        private val UNSEEN = Regex("(?is)<!--.*?-->|<(head|script|style)\\b[^>]*>.*?</\\1\\s*>")
        private val BREAK = Regex("(?i)</?(p|div|br|li|h[1-6]|tr|section|blockquote|table)\\b[^>]*>")
        private val TAG = Regex("<[^>]*>")
        private val ENTITY = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
        private val NAMED = mapOf(
            "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
            "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“", "ndash" to "–", "mdash" to "—",
            "hellip" to "…", "pound" to "£", "eacute" to "é", "times" to "×", "divide" to "÷", "deg" to "°",
        )

        fun plainText(html: String): String = html.replace(UNSEEN, " ").replace(Regex("\\s+"), " ")
            .replace(BREAK, "\n").replace(TAG, "")
            .replace(ENTITY) { m ->
                val name = m.groupValues[1]
                val code = when {
                    name.startsWith("#x", true) -> name.drop(2).toIntOrNull(16)
                    name.startsWith("#") -> name.drop(1).toIntOrNull()
                    else -> null
                }
                code?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) }
                    ?: NAMED[name] ?: m.value
            }
            .lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

        private fun guessType(path: String) = when (path.substringAfterLast('.').lowercase()) {
            "xhtml", "xht" -> "application/xhtml+xml"
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            "webp" -> "image/webp"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            else -> "application/octet-stream"
        }
    }
}
