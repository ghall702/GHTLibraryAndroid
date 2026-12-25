package com.georgehalltuition.library

import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.georgehalltuition.library.core.PageDrag
import com.georgehalltuition.library.reader.PageSource
import com.georgehalltuition.library.reader.PdfReader
import com.georgehalltuition.library.reader.Turn
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Turning PDF pages by hand, exactly as fingers, buttons and keys do it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h840dp-port-320dpi", application = android.app.Application::class)
class PageTurnTest {
    @get:Rule val compose = createComposeRule()

    private var page by mutableIntStateOf(1)
    private var sounds = 0
    private var middles = 0
    private val reported = mutableListOf<Int>()
    private val turns = MutableSharedFlow<Turn>(extraBufferCapacity = 8)
    private val jumps = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    private lateinit var view: View

    private fun open(at: Int, double: Boolean = false, coverAlone: Boolean = false, pages: PageSource = SamplePages, dark: Boolean = false) {
        page = at
        compose.setContent {
            view = LocalView.current
            PdfReader(
                pages, page, double, coverAlone, dark, turns, { reported += it; page = it }, { middles++ },
                jumps = jumps, onTurned = { sounds++ },
            )
        }
        compose.waitForIdle()
    }

    private fun touch(what: TouchInjectionScope.() -> Unit) = compose.onRoot().performTouchInput(what)

    /** Slow enough that letting go is not a flick. */
    private fun TouchInjectionScope.slide(from: Float, to: Float, y: Float = .7f, endY: Float = y) {
        down(Offset(width * from, height * y))
        for (i in 1..20) moveTo(Offset(width * (from + (to - from) * i / 20), height * (y + (endY - y) * i / 20)), 40)
        repeat(4) { move(60) }
    }

    @Test fun `a held page stays curled, then turns once when let go past half way`() {
        open(5)
        touch { slide(.9f, .35f, endY = .62f) }
        compose.mainClock.advanceTimeBy(3000)
        assertTrue(reported.isEmpty())
        compose.picture("turn-forward-held", view)
        touch { up() }
        compose.waitForIdle()
        assertEquals(listOf(6), reported)
        assertEquals(1, sounds)
    }

    @Test fun `the page before follows the finger back`() {
        open(5)
        touch { slide(.1f, .62f) }
        assertTrue(reported.isEmpty())
        compose.picture("turn-back-held", view)
        touch { up() }
        compose.waitForIdle()
        assertEquals(listOf(4), reported)
    }

    @Test fun `a short drag falls back in silence`() {
        open(5)
        touch { slide(.9f, .72f); up() }
        compose.waitForIdle()
        assertTrue(reported.isEmpty())
        assertEquals(0, sounds)
    }

    @Test fun `a flick turns one page, and changing your mind does not`() {
        open(5)
        touch { swipe(Offset(width * .8f, height * .5f), Offset(width * .55f, height * .5f), 80) }
        compose.waitForIdle()
        assertEquals(listOf(6), reported)
        touch {
            down(Offset(width * .9f, height * .5f))
            for (i in 1..10) moveTo(Offset(width * (.9f - .06f * i), height * .5f), 16)
            for (i in 1..8) moveTo(Offset(width * (.3f + .06f * i), height * .5f), 16)
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(6), reported)
        assertEquals(1, sounds)
    }

    @Test fun `an interrupted drag lets go cleanly`() {
        open(5)
        touch { slide(.9f, .4f); cancel() }
        compose.waitForIdle()
        assertTrue(reported.isEmpty())
        touch { down(0, Offset(width * .9f, height * .5f)); moveTo(0, Offset(width * .4f, height * .5f), 200) }
        touch { down(1, Offset(width * .6f, height * .3f)); move(100); up(1); up(0) }
        compose.waitForIdle()
        assertTrue(reported.isEmpty())
        assertEquals(0, sounds)
    }

    @Test fun `taps, buttons and keys show the turn and count once each`() {
        open(5)
        compose.mainClock.autoAdvance = false
        turns.tryEmit(Turn.NEXT)
        compose.mainClock.advanceTimeBy(300)
        assertTrue(reported.isEmpty())
        compose.picture("turn-by-button", view)
        // A second press finishes the first turn rather than losing it.
        turns.tryEmit(Turn.NEXT)
        compose.mainClock.advanceTimeBy(900)
        assertEquals(listOf(6, 7), reported)
        assertEquals(2, sounds)
        compose.mainClock.autoAdvance = true
        touch { click(Offset(width * .95f, height * .95f)) }
        compose.waitForIdle()
        touch { click(Offset(width * .05f, height * .5f)) }
        compose.waitForIdle()
        assertEquals(listOf(6, 7, 8, 7), reported)
        touch { click(center) }
        compose.waitForIdle()
        assertEquals(1, middles)
    }

    @Test fun `nothing past either end`() {
        open(1)
        touch { slide(.1f, .8f) }
        compose.picture("turn-first-page", view)
        touch { up(); click(Offset(5f, 500f)) }
        compose.waitForIdle()
        turns.tryEmit(Turn.PREVIOUS)
        compose.waitForIdle()
        assertTrue(reported.isEmpty())
        jumps.tryEmit(212)
        compose.waitForIdle()
        touch { slide(.9f, .2f); up() }
        compose.waitForIdle()
        assertTrue(reported.isEmpty())
        assertEquals(0, sounds)
    }

    @Test fun `a jump is silent and does not turn anything`() {
        open(5)
        jumps.tryEmit(90)
        compose.waitForIdle()
        assertEquals(0, sounds)
        turns.tryEmit(Turn.NEXT)
        compose.waitForIdle()
        assertEquals(listOf(91), reported)
    }

    @Test fun `zoomed in, one finger moves around and only turns at the edge of the page`() {
        open(5)
        touch {
            down(0, center + Offset(-40f, 0f)); down(1, center + Offset(40f, 0f))
            for (i in 1..10) { updatePointerTo(0, center + Offset(-40f - 16 * i, 0f)); updatePointerTo(1, center + Offset(40f + 16 * i, 0f)); move(16) }
            up(0); up(1)
        }
        compose.waitForIdle()
        touch { slide(.8f, .5f); up() }
        compose.waitForIdle()
        assertTrue(reported.isEmpty())
        repeat(9) { touch { slide(.9f, .1f); up() }; compose.waitForIdle(); if (reported.isNotEmpty()) return@repeat }
        assertTrue(reported.isNotEmpty())
        assertEquals(6, reported.first())
    }

    @Test @Config(qualifiers = "w1180dp-h780dp-land-240dpi") fun `two pages turn as one leaf in both directions`() {
        open(74, double = true, coverAlone = true)
        touch { slide(.85f, .42f, endY = .6f) }
        compose.picture("turn-spread-forward", view)
        touch { up() }
        compose.waitForIdle()
        assertEquals(listOf(76), reported)
        touch { slide(.15f, .56f, y = .3f) }
        compose.picture("turn-spread-back", view)
        touch { up() }
        compose.waitForIdle()
        assertEquals(listOf(76, 74), reported)
    }

    @Test @Config(qualifiers = "w1180dp-h780dp-land-240dpi") fun `the cover stands alone and opens`() {
        open(1, double = true, coverAlone = true, dark = true)
        touch { slide(.72f, .4f) }
        compose.picture("turn-cover-dark", view)
        touch { up() }
        compose.waitForIdle()
        assertEquals(listOf(2), reported)
    }

    /** Remembers what was asked for. Every third page lies on its side. */
    private class Watched : PageSource {
        override val pageCount = 400
        val drawn = mutableListOf<Triple<Int, Int, Int>>()
        override suspend fun aspect(page: Int) = if (page % 3 == 2) 1.414f else .707f
        override suspend fun render(page: Int, width: Int, height: Int): Bitmap {
            synchronized(drawn) { drawn += Triple(page, width, height) }
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3355AA.toInt()) }
        }
    }

    @Test fun `only nearby pages are drawn, each at its own shape`() {
        val pages = Watched()
        open(201, pages = pages)
        assertEquals((197..203).toSet(), pages.drawn.map { it.first }.toSet())
        for ((page, w, h) in pages.drawn) {
            assertEquals(if (page % 3 == 2) 1.414f else .707f, w.toFloat() / h, .01f)
            assertTrue(w.toLong() * h < 6_100_000)
        }
        compose.picture("turn-landscape-page", view)
        assertEquals(.707f, PageDrag.typicalAspect((0 until 400 step 44).map { if (it % 3 == 2) 1.414f else .707f }), 0f)
        turns.tryEmit(Turn.NEXT)
        compose.waitForIdle()
        assertEquals((197..204).toSet(), pages.drawn.map { it.first }.toSet())
    }
}
