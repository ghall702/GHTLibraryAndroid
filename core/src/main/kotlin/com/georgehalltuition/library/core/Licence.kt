package com.georgehalltuition.library.core

/** What to do with a saved book after asking the server about it. */
enum class CopyAction { KEEP, DELETE_THIS_BOOK, DELETE_ALL_BOOKS }

object Licence {
    /**
     * [latestSeen] is the latest time this device has ever reported, so winding the clock
     * back does not bring an expired copy back to life.
     */
    fun isExpired(keepUntil: Long, now: Long, latestSeen: Long = 0): Boolean =
        maxOf(now, latestSeen) > keepUntil

    fun actionFor(error: Throwable): CopyAction = when {
        error !is ApiException -> CopyAction.KEEP
        error.isAccountDisabled || error.isAppReadingNotAllowed -> CopyAction.DELETE_ALL_BOOKS
        error.meansBookGone -> CopyAction.DELETE_THIS_BOOK
        else -> CopyAction.KEEP
    }
}
