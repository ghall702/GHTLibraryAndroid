package com.georgehalltuition.library.core

import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Test

class PageFoldTest {
    private val w = 300f
    private val h = 420f

    @Test fun `the grabbed edge stays exactly under the finger`() {
        for (x in listOf(280f, 150f, 20f, -100f, -280f)) {
            val fold = PageFold.pull(w, h, 200f, x, 200f)
            assertEquals(x, fold.at.x, .01f)
            val edge = fold.reflect(Point(w, 200f))
            assertEquals(x, edge.x, .05f)
            assertEquals(200f, edge.y, .05f)
        }
    }

    @Test fun `the crease moves half as fast and shows the page beneath`() {
        val fold = PageFold.pull(w, h, 200f, 100f, 200f)
        assertEquals(200f, fold.crease.x, .01f)
        assertEquals(200f, fold.lifted.minOf { it.x }, .1f)
        assertEquals(300f, fold.lifted.maxOf { it.x }, .1f)
        assertEquals(100f, fold.flap.minOf { it.x }, .1f)
    }

    @Test fun `flat at the start and right over at the end`() {
        assertTrue(PageFold.pull(w, h, 100f, w, 100f).isFlat)
        assertTrue(PageFold.pull(w, h, 100f, w, 100f).lifted.isEmpty())
        val over = PageFold.pull(w, h, 100f, -w, 100f)
        assertEquals(1f, over.progress, .001f)
        assertEquals(-w, over.flap.minOf { it.x }, .1f)
        assertEquals(0f, over.flap.maxOf { it.x }, .1f)
    }

    @Test fun `paper never tears from the spine wherever it is dragged`() {
        for (grab in listOf(0f, 60f, 210f, 420f)) for (x in -400..500 step 50) for (y in -600..1000 step 80) {
            val fold = PageFold.pull(w, h, grab, x.toFloat(), y.toFloat())
            assertTrue(hypot(fold.at.x, fold.at.y) <= hypot(w, grab) + .5f)
            assertTrue(hypot(fold.at.x, fold.at.y - h) <= hypot(w, h - grab) + .5f)
            assertTrue("$grab $x $y", fold.lifted.all { it.x > -.5f && it.x <= w + .5f })
        }
    }

    @Test fun `a page grabbed in the middle does not jump and is soon held`() {
        assertEquals(300f, PageDrag.edge(w, 300f, 150f, 0f), .01f)
        assertTrue(PageDrag.edge(w, 300f, 147f, -3f) > 290f)
        assertEquals(80f, PageDrag.edge(w, 300f, 80f, -70f), .01f)
        var last = 300f
        for (d in 0..150) PageDrag.edge(w, 300f, 150f - d, -d.toFloat()).let { assertTrue(it <= last + .001f); last = it }
    }

    @Test fun `half way or a flick turns, a short drag does not`() {
        assertTrue(PageDrag.commits(edgePastHalf = true, travelled = .5f, speed = 0f))
        assertFalse(PageDrag.commits(edgePastHalf = false, travelled = .2f, speed = .1f))
        assertTrue(PageDrag.commits(edgePastHalf = false, travelled = .1f, speed = 2f))
        assertFalse(PageDrag.commits(edgePastHalf = true, travelled = .6f, speed = -2f))
        assertFalse(PageDrag.commits(edgePastHalf = false, travelled = .01f, speed = 9f))
    }

    @Test fun `time left matches distance left`() {
        assertEquals(700, PageDrag.duration(w, w, -w))
        assertEquals(350, PageDrag.duration(w, 0f, -w))
        assertEquals(90, PageDrag.duration(w, -w + 1, -w))
    }

    @Test fun `pages keep their shape inside one steady slot`() {
        assertEquals(.7f, PageDrag.typicalAspect(listOf(.7f, .7f, 1.4f, .7f, Float.NaN)), 0f)
        assertEquals(700f to 1000f, PageDrag.fit(.7f, 900f, 1000f))
        val (lw, lh) = PageDrag.fit(1.4f, 700f, 1000f)
        assertEquals(700f, lw, .01f)
        assertEquals(500f, lh, .01f)
    }

    @Test fun `EPUB taps and swipes`() {
        assertTrue(SwipeRules.isTap(9f, -9f))
        assertFalse(SwipeRules.isTap(10f, 0f))
        assertEquals(listOf(-1, 0, 0, 1), listOf(20f, 31f, 69f, 71f).map { SwipeRules.tap(it, 100f) })
        assertEquals(1, SwipeRules.swipe(-80f, 10f, 400f, 900))
        assertEquals(-1, SwipeRules.swipe(80f, 10f, 400f, 900))
        assertEquals(0, SwipeRules.swipe(-60f, 10f, 400f, 900))
        assertEquals(1, SwipeRules.swipe(-60f, 10f, 400f, 100))
        assertEquals(0, SwipeRules.swipe(-20f, 0f, 400f, 10))
        assertEquals(0, SwipeRules.swipe(-80f, 90f, 400f, 100))
    }
}
