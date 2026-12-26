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

/** The layout the library recommends for a book. */
enum class RecommendedLayout {
    SINGLE, SPREAD_FROM_1, SPREAD_FROM_2;

    /** As the library writes it. */
    val code: String get() = name.lowercase()

    companion object {
        /** Null for null, blank or anything unexpected. */
        fun parse(value: String?): RecommendedLayout? {
            val code = value?.trim()?.lowercase()?.replace('-', '_')
            return entries.firstOrNull { it.code == code }
        }
    }
}

/** How the book is laid out on this screen, right now. */
data class Arrangement(val double: Boolean, val coverAlone: Boolean)

object Spreads {
    /**
     * The reader's own choice first, then the library's recommendation, then the book's saved default.
     * [roomy] is whether two pages fit at all; [wide] whether the screen is wider than it is tall.
     */
    fun decide(
        setting: PageLayout,
        roomy: Boolean,
        wide: Boolean,
        recommended: RecommendedLayout?,
        preference: SpreadPreference,
        isEpub: Boolean,
    ): Arrangement {
        val suitsTwo = if (recommended == null) preference.allowDouble else recommended != RecommendedLayout.SINGLE
        val double = roomy && when (setting) {
            PageLayout.SINGLE -> false
            PageLayout.DOUBLE -> true
            PageLayout.AUTO -> wide && suitsTwo
        }
        val cover = if (recommended == null) preference.coverAlone else recommended == RecommendedLayout.SPREAD_FROM_2
        return Arrangement(double, double && cover && !isEpub)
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
