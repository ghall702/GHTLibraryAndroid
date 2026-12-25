package com.georgehalltuition.library.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.georgehalltuition.library.core.BookSpreads
import com.georgehalltuition.library.core.PageDrag
import com.georgehalltuition.library.core.PageFold
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A turn under way. The free edge has been pulled to [x], measured from the spine. */
data class Turning(
    val next: Boolean,
    val grabY: Float,
    val x: Float,
    val y: Float,
)

/**
 * Owns the page being shown and the one being turned. Every way of turning a page ends in the
 * same place, so one turn can only ever count once.
 */
class PageTurner(
    val spreads: BookSpreads,
    start: Int,
    private val scope: CoroutineScope,
    /** After a turn is complete. Never for a page that fell back, or for a jump. */
    private val onTurned: (spread: Int) -> Unit,
) {
    var spread by mutableIntStateOf(start)
        private set
    var turning by mutableStateOf<Turning?>(null)
        private set
    private var width = 1f
    private var height = 1f
    private var settling: Job? = null
    private var completing = false

    fun setSize(w: Float, h: Float) {
        if (w == width && h == height) return
        finish()
        width = w
        height = h
    }

    fun canTurn(next: Boolean) = spread + (if (next) 1 else -1) in 0 until spreads.size

    /**
     * With two pages, the left one is picked up by its own outer edge, a mirror image of the right.
     * With one, the page before is not on screen, so it is laid back down over this one.
     */
    private fun mirrored(next: Boolean) = !next && spreads.double
    private fun rest(next: Boolean) = if (next || spreads.double) width else -width

    /** Finishes at once whatever is still moving, so that nothing is lost when another turn begins. */
    fun finish() {
        settling?.cancel()
        settling = null
        turning?.let { end(completing) }
    }

    fun begin(next: Boolean, grabY: Float): Boolean {
        finish()
        if (!canTurn(next)) return false
        completing = false
        turning = Turning(next, grabY.coerceIn(0f, height), rest(next), grabY.coerceIn(0f, height))
        return true
    }

    /** [x] is measured from the spine, rightwards; [dx] and [dy] from where the finger went down. */
    fun drag(x: Float, dx: Float, dy: Float) {
        val t = turning ?: return
        val flip = if (mirrored(t.next)) -1 else 1
        val edge = PageDrag.edge(width, rest(t.next), x * flip, dx * flip)
        turning = t.copy(x = edge.coerceIn(-width, width), y = t.grabY + dy + lift(edge, t.grabY, .035f))
    }

    /** A corner that is slightly ahead of the rest, as when a page is turned by hand. */
    private fun lift(x: Float, grabY: Float, amount: Float): Float {
        val progress = ((width - x) / (2 * width)).coerceIn(0f, 1f)
        return (if (grabY > height / 2) -1 else 1) * sin(progress * PI).toFloat() * height * amount
    }

    /**
     * [dx] and [speedX] are positive to the right, in pixels and pixels a second. [far] is for a
     * page seen close up, whose middle may be off the screen: the finger crossed most of what there was.
     */
    fun release(dx: Float, speedX: Float, far: Boolean = false) {
        val t = turning ?: return
        val way = if (t.next) -1 else 1
        val pastHalf = if (rest(t.next) > 0) t.x < width / 2 else t.x > width / 2
        settle(PageDrag.commits(pastHalf || far && dx * way > 0, dx * way / width, speedX * way / width), tapped = false)
    }

    fun cancel() = settle(commit = false, tapped = false)

    /** The whole turn by itself, for a tap, a button or a key. */
    fun turn(next: Boolean, grabY: Float = height * .86f) {
        if (begin(next, grabY)) settle(commit = true, tapped = true)
    }

    private fun settle(commit: Boolean, tapped: Boolean) {
        val t = turning ?: return
        val target = if (commit) -rest(t.next) else rest(t.next)
        val offset = t.y - t.grabY - if (tapped) 0f else lift(t.x, t.grabY, .035f)
        completing = commit
        settling?.cancel()
        settling = scope.launch {
            Animatable(0f).animateTo(
                1f,
                tween(PageDrag.duration(width, t.x, target), easing = if (tapped) TURN else LinearOutSlowInEasing),
            ) {
                val x = t.x + (target - t.x) * value
                turning = t.copy(x = x, y = t.grabY + offset * (1 - value) + lift(x, t.grabY, if (tapped) .11f else .035f))
            }
            settling = null
            end(commit)
        }
    }

    private fun end(commit: Boolean) {
        val t = turning ?: return
        turning = null
        completing = false
        if (!commit) return
        spread += if (t.next) 1 else -1
        onTurned(spread)
    }

    /** Straight to a place, without turning anything. */
    fun jump(to: Int) {
        settling?.cancel()
        settling = null
        turning = null
        completing = false
        spread = to.coerceIn(0, spreads.size - 1)
    }

    /** The fold in the moving page's own coordinates, where the spine is x = 0. */
    fun fold(t: Turning) = PageFold.pull(width, height, t.grabY, t.x, t.y)

    fun isMirrored(t: Turning) = mirrored(t.next)

    private companion object {
        val TURN = CubicBezierEasing(.45f, .05f, .35f, 1f)
    }
}

