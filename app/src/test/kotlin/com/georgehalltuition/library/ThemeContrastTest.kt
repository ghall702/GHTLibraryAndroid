package com.georgehalltuition.library

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.georgehalltuition.library.ui.DarkColors
import com.georgehalltuition.library.ui.LightColors
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    private fun ratio(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + .05f) / (lo + .05f)
    }

    private fun check(c: ColorScheme) = mapOf(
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
        assertTrue("$name is only $r:1", r >= 4.5f)
    }

    @Test fun `light theme meets AA`() = check(LightColors)
    @Test fun `dark theme meets AA`() = check(DarkColors)
}
