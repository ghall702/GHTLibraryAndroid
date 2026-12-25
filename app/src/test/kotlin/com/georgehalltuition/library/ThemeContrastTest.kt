package com.georgehalltuition.library

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.georgehalltuition.library.ui.DarkColors
import com.georgehalltuition.library.ui.LightColors
import com.georgehalltuition.library.ui.Look
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    private fun ratio(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + .05f) / (lo + .05f)
    }

    private fun check(c: ColorScheme, look: String = "") = mapOf(
        "primary" to (c.primary to c.onPrimary),
        "primaryContainer" to (c.primaryContainer to c.onPrimaryContainer),
        "secondary" to (c.secondary to c.onSecondary),
        "secondaryContainer (chips)" to (c.secondaryContainer to c.onSecondaryContainer),
        "surface" to (c.surface to c.onSurface),
        "surface muted (icons, chips)" to (c.surface to c.onSurfaceVariant),
        "bars muted" to (c.surfaceContainer to c.onSurfaceVariant),
        "cards" to (c.surfaceContainerHighest to c.onSurfaceVariant),
        "text buttons" to (c.surface to c.primary),
        "errors" to (c.surface to c.error),
    ).forEach { (name, pair) ->
        val r = ratio(pair.first, pair.second)
        assertTrue("$look $name is only $r:1", r >= 4.5f)
    }

    @Test fun `every look can be read`() = Look.entries.forEach { look ->
        val s = look.style
        check(s.colors, look.label)
        fun need(name: String, a: Color, b: Color, least: Float) {
            val r = ratio(a, b)
            assertTrue("${look.label} $name is only $r:1", r >= least)
        }
        // Glass takes on the colour behind it.
        val card = s.card.compositeOver(s.colors.background)
        need("card", card, s.onCard, 4.5f)
        need("card muted", card, s.onCardMuted, 4.5f)
        need("tabs", s.bar, s.onBar, 4.5f)
        need("chosen tab", s.barPick.compositeOver(s.bar), s.onBarPick, 4.5f)
        // Titles on covers are large.
        s.covers.forEachIndexed { i, it -> need("cover $i", it.bg, it.ink, 4f) }
    }

    @Test fun `light theme meets AA`() = check(LightColors)
    @Test fun `dark theme meets AA`() = check(DarkColors)
}
