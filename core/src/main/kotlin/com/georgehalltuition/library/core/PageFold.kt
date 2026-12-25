package com.georgehalltuition.library.core

import kotlin.math.hypot

data class Point(val x: Float, val y: Float)

/**
 * A page being turned, as paper folded along a straight crease. The page lies from x = 0, where it is
 * bound, to x = [width], its free edge. The point ([width], [grabY]) of that edge has been pulled to [at].
 */
class PageFold private constructor(
    val width: Float,
    val height: Float,
    val grabY: Float,
    val at: Point,
) {
    private val dx = width - at.x
    private val dy = grabY - at.y
    private val length = hypot(dx, dy)

    /** No fold yet: the page still lies flat. */
    val isFlat = length < .5f

    /** Unit vector across the crease, pointing at the part that has been folded over. */
    val normal = if (isFlat) Point(1f, 0f) else Point(dx / length, dy / length)

    /** The middle of the pull, which is always on the crease. */
    val crease = Point((width + at.x) / 2, (grabY + at.y) / 2)

    /** The part of the page that has left its place, showing what is underneath. */
    val lifted: List<Point> = if (isFlat) emptyList() else clip()

    /** The same part where it lies now, back side up. */
    val flap: List<Point> = lifted.map(::reflect)

    /** 0 while flat, 1 once turned right over. */
    val progress = ((width - at.x) / (2 * width)).coerceIn(0f, 1f)

    private fun side(p: Point) = (p.x - crease.x) * normal.x + (p.y - crease.y) * normal.y

    fun reflect(p: Point): Point {
        val d = 2 * side(p)
        return Point(p.x - d * normal.x, p.y - d * normal.y)
    }

    private fun clip(): List<Point> {
        val page = listOf(Point(0f, 0f), Point(width, 0f), Point(width, height), Point(0f, height))
        val out = ArrayList<Point>(6)
        for (i in page.indices) {
            val a = page[i]
            val b = page[(i + 1) % page.size]
            val da = side(a)
            val db = side(b)
            if (da >= 0) out += a
            if ((da > 0 && db < 0) || (da < 0 && db > 0)) {
                val t = da / (da - db)
                out += Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            }
        }
        return out
    }

    companion object {
        /** Pulls towards ([x], [y]) as far as paper can go without tearing away from the spine. */
        fun pull(width: Float, height: Float, grabY: Float, x: Float, y: Float): PageFold {
            // Each end of the spine stays put, so neither may get further from the held point than it began.
            var p = Point(x.coerceIn(-width, width), y)
            repeat(12) {
                p = within(p, 0f, hypot(width, grabY))
                p = within(p, height, hypot(width, height - grabY))
            }
            return PageFold(width, height, grabY, p)
        }

        private fun within(p: Point, spineY: Float, reach: Float): Point {
            val d = hypot(p.x, p.y - spineY)
            if (d <= reach) return p
            return Point(p.x * reach / d, spineY + (p.y - spineY) * reach / d)
        }
    }
}

/** Where a page's free edge should be, and whether letting go finishes the turn. */
object PageDrag {
    const val FULL_TURN_MS = 700

    /**
     * The free edge starts at [rest] and has caught up with the finger after a fifth of a page,
     * so a page grabbed in its middle doesn't jump, and from then on is held exactly.
     */
    fun edge(width: Float, rest: Float, fingerX: Float, moved: Float): Float {
        val t = (kotlin.math.abs(moved) / (width * .2f)).coerceIn(0f, 1f)
        val eased = t * t * (3 - 2 * t)
        return rest + moved + (fingerX - rest - moved) * eased
    }

    /** [travelled] and [speed] (page widths, and page widths a second) count as positive towards the turn. */
    fun commits(edgePastHalf: Boolean, travelled: Float, speed: Float): Boolean = when {
        speed > FLICK && travelled > .04f -> true
        speed < -FLICK -> false
        else -> edgePastHalf
    }

    /** The time left, in proportion to the distance left. */
    fun duration(width: Float, from: Float, to: Float): Int =
        (FULL_TURN_MS * kotlin.math.abs(to - from) / (2 * width)).toInt().coerceIn(90, FULL_TURN_MS)

    /** The largest [aspect] (width over height) rectangle inside [w] by [h]. */
    fun fit(aspect: Float, w: Float, h: Float): Pair<Float, Float> {
        val width = minOf(w, h * aspect)
        return width to width / aspect
    }

    /** The shape most pages share, so one odd page doesn't change the size of the book. */
    fun typicalAspect(aspects: List<Float>): Float =
        aspects.filter { it.isFinite() && it > 0 }.sorted().let { if (it.isEmpty()) .707f else it[it.size / 2] }

    private const val FLICK = .9f
}

/** Turning by tapping and swiping in an EPUB. Distances are in density-independent pixels. */
object SwipeRules {
    fun isTap(dx: Float, dy: Float) = kotlin.math.abs(dx) < 10 && kotlin.math.abs(dy) < 10

    /** 1 for the next page, -1 for the one before, 0 for neither. */
    fun tap(x: Float, width: Float) = when {
        x > width * .7f -> 1
        x < width * .3f -> -1
        else -> 0
    }

    fun swipe(dx: Float, dy: Float, width: Float, elapsedMs: Long): Int {
        val far = kotlin.math.abs(dx)
        if (far <= kotlin.math.abs(dy)) return 0
        val quick = far / elapsedMs.coerceAtLeast(1) > .4f && far > 24
        return if (far > width * .18f || quick) (if (dx < 0) 1 else -1) else 0
    }
}
