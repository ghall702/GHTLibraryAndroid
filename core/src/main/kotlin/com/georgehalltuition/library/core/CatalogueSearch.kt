package com.georgehalltuition.library.core

import java.text.Normalizer

/** Instant search over the downloaded catalogue: every word must match somewhere. */
object CatalogueSearch {
    private val marks = Regex("\\p{Mn}+")

    fun fold(text: String): String =
        marks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()

    fun filter(books: List<Book>, query: String, shelfId: String? = null): List<Book> {
        val words = fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        return books.filter { book ->
            (shelfId == null || book.shelves.any { it.id == shelfId }) &&
                (words.isEmpty() || haystack(book).let { h -> words.all(h::contains) })
        }
    }

    private fun haystack(b: Book) =
        fold(listOfNotNull(b.title, b.authorLine, b.series?.title, b.isbn).joinToString(" "))
}
