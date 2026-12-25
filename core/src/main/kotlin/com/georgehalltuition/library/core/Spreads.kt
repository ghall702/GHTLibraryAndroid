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

    /** Zero-based page indices for each screen. */
    fun build(pageCount: Int, double: Boolean, coverAlone: Boolean): List<List<Int>> {
        val pages = (0 until pageCount).toList()
        return when {
            !double -> pages.map(::listOf)
            coverAlone && pageCount > 0 -> listOf(listOf(0)) + pages.drop(1).chunked(2)
            else -> pages.chunked(2)
        }
    }
}
