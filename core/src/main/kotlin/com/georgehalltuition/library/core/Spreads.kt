package com.georgehalltuition.library.core

enum class PageLayout { AUTO, SINGLE, DOUBLE }

/** How a book asks to be laid out. Unknown values fall back to a plain two-page layout. */
data class SpreadPreference(val allowDouble: Boolean, val coverAlone: Boolean) {
    companion object {
        fun parse(mode: String?): SpreadPreference {
            val m = mode?.lowercase().orEmpty()
            return SpreadPreference(
                allowDouble = !(m.contains("single") || m.contains("none") || m == "one" || m == "1"),
                coverAlone = m.contains("cover") || m.contains("odd"),
            )
        }
    }
}

object Spreads {
    fun useDouble(layout: PageLayout, wide: Boolean, preference: SpreadPreference) = when (layout) {
        PageLayout.SINGLE -> false
        PageLayout.DOUBLE -> true
        PageLayout.AUTO -> wide && preference.allowDouble
    }
}

/** What the moving page is made of, in positions counted from zero. Null means bare paper. */
data class Leaf(val front: Int?, val back: Int?, val leftUnder: Int?, val rightUnder: Int?)

/** One or two pages at a time, never past either end of the book. */
class BookSpreads(val pageCount: Int, val double: Boolean, val coverAlone: Boolean) {
    private val shift = if (double && coverAlone) 1 else 0
    val size = if (!double) pageCount else (pageCount + shift + 1) / 2

    fun of(page: Int) = (if (double) (page + shift) / 2 else page).coerceIn(0, size - 1)
    fun left(spread: Int) = if (double) real(spread * 2 - shift) else null
    fun right(spread: Int) = real(if (double) spread * 2 + 1 - shift else spread)
    fun pages(spread: Int) = listOfNotNull(left(spread), right(spread))
    private fun real(page: Int) = page.takeIf { it in 0 until pageCount }

    /** The page that moves between [from] and the spread after or before it. */
    fun leaf(from: Int, next: Boolean): Leaf {
        val low = if (next) from else from - 1
        return Leaf(right(low), left(low + 1), left(low), right(low + 1))
    }
}
