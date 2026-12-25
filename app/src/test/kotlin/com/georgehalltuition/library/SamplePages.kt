package com.georgehalltuition.library

import android.graphics.Bitmap
import android.graphics.Canvas
import com.georgehalltuition.library.reader.PageSource

/** Invented pages, drawn the way a PDF page would be. */
internal object SamplePages : PageSource {
    override val pageCount = 212
    override suspend fun aspect(page: Int) = .707f
    override suspend fun render(page: Int, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap).apply { drawColor(0xFFFFFFFF.toInt()) }
        val u = width / 100f
        fun text(s: String, x: Float, y: Float, size: Float, face: android.graphics.Typeface = android.graphics.Typeface.SERIF) =
            c.drawText(s, x * u, y * u, android.graphics.Paint(1).apply { textSize = size * u; typeface = face; color = 0xFF222222.toInt() })
        val bold = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
        val lines = if (page % 2 == 1) listOf(
            "Solving two-step equations", "An equation is a balance. Whatever you do to one",
            "side, do the same to the other.", "", "Example 1", "Solve  3x + 5 = 20", "",
            "Subtract 5 from both sides:      3x = 15", "Divide both sides by 3:             x = 5", "",
            "Check:  3 × 5 + 5 = 20, as it should.", "", "Example 2", "Solve  2(x − 4) = 10", "",
            "Divide both sides by 2:         x − 4 = 5", "Add 4 to both sides:                x = 9",
        ) else listOf(
            "Exercise 3A", "Solve each equation. Show every step.", "", "1.   2x + 7 = 15", "", "2.   5x − 3 = 22", "",
            "3.   4(x + 1) = 28", "", "4.   x ÷ 3 + 2 = 8", "", "5.   9 − 2x = 1", "", "6.   3(2x − 5) = 9", "",
            "Answers are on page 198.",
        )
        lines.forEachIndexed { i, s ->
            val heading = i == 0 || s.startsWith("Example")
            text(s, 11f, 18f + i * 6.4f, if (i == 0) 5.2f else 3.7f, if (heading) bold else android.graphics.Typeface.SERIF)
        }
        text("${page + 1}", 48f, 134f, 3f)
        return bitmap
    }
}
