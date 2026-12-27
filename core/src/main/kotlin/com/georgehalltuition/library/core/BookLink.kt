package com.georgehalltuition.library.core

import java.net.URI
import java.net.URISyntaxException

/** Links from the library website that open a book here instead of in the browser. */
object BookLink {
    private const val SITE = "library.georgehalltuition.com"
    private val NAME = Regex("""(?=.*[\p{L}\p{N}])[\p{L}\p{N}._~-]{1,200}""")

    /**
     * The book named by `ghlibrary://book/<name>` or `https://library.georgehalltuition.com/book/<name>`,
     * or null for anything else. Any app can send a link, so nothing but the name is ever used.
     */
    fun parse(link: String?): String? {
        val uri = try {
            URI(link ?: return null)
        } catch (_: URISyntaxException) {
            return null
        }
        val path = uri.path.orEmpty().removeSuffix("/")
        val name = when {
            uri.scheme.equals("ghlibrary", true) && uri.authority.equals("book", true) -> path.removePrefix("/")
            uri.scheme.equals("https", true) && uri.authority.equals(SITE, true) && path.startsWith("/book/") ->
                path.removePrefix("/book/")
            else -> return null
        }
        return name.takeIf(NAME::matches)
    }
}
