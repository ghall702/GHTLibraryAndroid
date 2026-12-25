package com.georgehalltuition.library.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import com.georgehalltuition.library.core.Book
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Pictures drawn for a subject when a book has no cover of its own. */
enum class Motif(private vararg val words: String) {
    SHAPES("geometr", "shape", "trigon", "angle"),
    ATOM("chemi", "atom", "bond", "element", "nuclear"),
    ROCKET("physic", "force", "motion", "space", "energy", "engineer", "comput", "coding"),
    CELL("biolog", "cell", "scien", "life sci", "human body", "psycholog", "health"),
    POEM("poet", "poem", "drama", "shakespeare", "night", "music", "art", "relig"),
    HOUSE("histor", "tudor", "victorian", "geograph", "war", "ancient", "econom", "business"),
    PENCIL("writ", "english", "gramm", "spell", "essay", "vocab", "language", "literacy", "exam", "paper", "practice"),
    MATHS("math", "algebra", "number", "arithm", "fraction", "statist", "calcul"),
    ;

    companion object {
        private fun match(text: String): Motif? {
            val lower = " ${text.lowercase()}"
            // Whole beginnings of words only, so that "party" isn't "art".
            return entries.firstOrNull { m -> m.words.any { lower.contains(Regex("[^a-z]" + it)) } }
        }

        fun of(name: String): Motif = match(name) ?: entries[Math.floorMod(name.hashCode(), entries.size)]

        fun of(book: Book): Motif =
            match(book.title) ?: book.shelves.firstNotNullOfOrNull { match(it.name) } ?: of(book.id)
    }
}

private val paths = HashMap<String, Path>()
private fun svg(d: String): Path = synchronized(paths) { paths.getOrPut(d) { PathParser().parsePathString(d).toPath() } }

/** Draws in a space 200 units wide, whatever size it ends up. */
private class Pen(val scope: DrawScope, val ink: CoverInk, val outline: Float) {
    private fun outline(path: Path) {
        if (outline > 0f) scope.drawPath(path, ink.ink, style = Stroke(outline, join = StrokeJoin.Round, cap = StrokeCap.Round))
    }

    fun shape(d: String, color: Color) = svg(d).let { scope.drawPath(it, color); outline(it) }

    fun oval(x: Float, y: Float, rx: Float, ry: Float, color: Color, line: Boolean = true) {
        scope.drawOval(color, Offset(x - rx, y - ry), Size(rx * 2, ry * 2))
        if (line && outline > 0f) scope.drawOval(ink.ink, Offset(x - rx, y - ry), Size(rx * 2, ry * 2), style = Stroke(outline))
    }

    fun dot(x: Float, y: Float, r: Float, color: Color, line: Boolean = true) = oval(x, y, r, r, color, line)

    fun stroke(d: String, width: Float, color: Color = ink.ink) =
        scope.drawPath(svg(d), color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))

    fun at(x: Float, y: Float, degrees: Float, draw: Pen.() -> Unit) = scope.withTransform({
        translate(x, y)
        rotate(degrees, Offset.Zero)
    }) { Pen(this, ink, outline).draw() }
}

fun DrawScope.motif(motif: Motif, ink: CoverInk, outline: Float = 0f, width: Float = size.width) {
    withTransform({ scale(width / 200f, width / 200f, Offset.Zero) }) {
        Pen(this, ink, outline).apply { draw(motif) }
    }
}

private fun Pen.draw(motif: Motif) = with(ink) {
    when (motif) {
        Motif.MATHS -> {
            dot(142f, 80f, 58f, a)
            shape("M6 198L92 60L178 198Z", b)
            shape("M116 134H182V200H116Z", c)
            val mark = if (c == ink) bg else if (c.isLight() == ink.isLight()) bg else ink
            stroke("M133 151l32 32M165 151l-32 32", 9f, mark)
            stroke("M26 40h34M43 23v34", 8f)
        }
        Motif.CELL -> {
            shape("M22 108C20 40 92 18 142 44s64 104 14 140S26 188 22 108Z", a)
            dot(106f, 108f, 42f, b)
            dot(114f, 102f, 18f, c)
            at(54f, 92f, -40f) { oval(0f, 0f, 17f, 8f, c) }
            at(146f, 160f, 25f) { oval(0f, 0f, 19f, 8f, c) }
            dot(150f, 70f, 7f, bg, false)
            dot(66f, 160f, 9f, bg, false)
        }
        Motif.POEM -> {
            dot(138f, 66f, 42f, a)
            dot(154f, 56f, 36f, bg)
            shape("M0 170q50-46 100-8t100-14v56H0Z", b)
            shape("M0 196q60-34 110-4t90-8v20H0Z", c)
            stroke("M46 60q24-20 40 8M36 92q24-20 40 8", 5f, a)
            dot(30f, 36f, 4f, a, false); dot(84f, 28f, 3f, a, false); dot(184f, 120f, 3f, a, false)
        }
        Motif.ROCKET -> {
            shape("M0 204Q80 190 104 100T200 0V204Z", a)
            at(94f, 96f, 38f) {
                shape("M0-58q30 28 22 76h-44q-8-48 22-76Z", b)
                shape("M-22 6l-16 26 18-6zM22 6l16 26-18-6z", c)
                shape("M-11 20h22L0 56Z", c)
                dot(0f, -14f, 10f, bg)
            }
            stroke("M20 40h40M12 60h28M30 80h22", 5f, b)
        }
        Motif.HOUSE -> {
            shape("M38 84H162V204H38Z", a)
            shape("M26 88l74-62 74 62Z", b)
            stroke("M38 124h124M80 84v120M122 84v120M38 124l42 42M162 124l-42 42", 7f)
            shape("M88 150H114V204H88Z", c)
            dot(172f, 36f, 14f, c, false)
        }
        Motif.SHAPES -> {
            shape("M100 20l82 60-31 96H49L18 80Z", a)
            shape("M100 54l50 86H50Z", b)
            dot(100f, 112f, 24f, c)
            stroke("M20 194h160M30 187v14M60 187v14M90 187v14M120 187v14M150 187v14", 4f)
        }
        Motif.PENCIL -> {
            shape("M32 34H130Q136 34 136 40V178Q136 184 130 184H32Q26 184 26 178V40Q26 34 32 34Z", a)
            stroke("M44 64h74M44 88h74M44 112h50", 6f, b)
            at(140f, 120f, 35f) {
                shape("M-13-90H13V20H-13Z", b)
                shape("M-13 20h26L0 54Z", c)
                shape("M-13-90H13V-72H-13Z", c)
            }
        }
        Motif.ATOM -> {
            for (turn in listOf(0f, 60f, 120f)) at(100f, 106f, turn) {
                scope.drawOval(a, Offset(-84f, -30f), Size(168f, 60f), style = Stroke(7f))
            }
            dot(100f, 106f, 24f, b)
            dot(182f, 100f, 12f, c); dot(58f, 34f, 12f, c); dot(62f, 180f, 12f, c)
        }
    }
}

private fun Color.isLight() = red * .3f + green * .6f + blue * .1f > .5f

// ---- Scenery. Sizes are in dp unless said otherwise. ----

fun DrawScope.shape(d: String, color: Color, x: Float = 0f, y: Float = 0f, scale: Float = 1f, degrees: Float = 0f) {
    val unit = density
    withTransform({
        translate(x * unit, y * unit)
        rotate(degrees, Offset.Zero)
        scale(scale * unit, scale * unit, Offset.Zero)
    }) { drawPath(svg(d), color) }
}

/** Halftone dots over the whole area. */
fun DrawScope.halftone(color: Color, step: Float = 10f) {
    val s = step * density
    val area = size
    val points = buildList {
        var y = s / 2
        while (y < area.height) {
            var x = s / 2
            while (x < area.width) { add(Offset(x, y)); x += s }
            y += s
        }
    }
    drawPoints(points, PointMode.Points, color, s * .5f, StrokeCap.Round)
}

fun DrawScope.sunburst(center: Offset, color: Color, rays: Int = 18) {
    val far = size.width + size.height
    val step = 2 * PI.toFloat() / rays
    repeat(rays) {
        val from = it * step
        drawPath(
            Path().apply {
                moveTo(center.x, center.y)
                lineTo(center.x + far * cos(from), center.y + far * sin(from))
                lineTo(center.x + far * cos(from + step / 2), center.y + far * sin(from + step / 2))
                close()
            },
            color,
        )
    }
}

/** A spiky star filling the area, for shouting. */
fun burstPath(size: Size, points: Int = 14) = Path().apply {
    val c = Offset(size.width / 2, size.height / 2)
    repeat(points * 2) {
        val r = if (it % 2 == 0) size.minDimension / 2 else size.minDimension * .37f
        val a = it * PI.toFloat() / points
        if (it == 0) moveTo(c.x + r * cos(a), c.y + r * sin(a)) else lineTo(c.x + r * cos(a), c.y + r * sin(a))
    }
    close()
}

fun DrawScope.squaredPaper(line: Color) {
    val s = 20 * density
    var x = 0f
    while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height), density); x += s }
    var y = 0f
    while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y), density); y += s }
}

/** A neon floor running to the horizon, over the bottom of the area. */
fun DrawScope.neonFloor(color: Color) {
    val top = size.height * .62f
    for (i in -9..9) drawLine(color, Offset(size.width / 2, top), Offset(size.width / 2 + i * size.width * .32f, size.height), 1.5f * density)
    var gap = 6 * density
    var y = top + gap
    while (y < size.height) { drawLine(color, Offset(0f, y), Offset(size.width, y), 1.5f * density); gap *= 1.45f; y += gap }
}

fun DrawScope.tree(x: Float, y: Float, scale: Float, color: Color) {
    shape("M-4 0H4V22H-4Z", Color(0xFF8A5A3B), x, y, scale)
    shape("M0-50L24 4H-24ZM0-66L18-24H-18Z", color, x, y, scale)
}

fun DrawScope.cloud(x: Float, y: Float, scale: Float) {
    val d = density * scale
    val at = Offset(x * density, y * density)
    drawCircle(Color.White, 18 * d, at)
    drawCircle(Color.White, 22 * d, at + Offset(22 * d, -8 * d))
    drawCircle(Color.White, 17 * d, at + Offset(46 * d, 0f))
    drawRoundRect(Color.White, at + Offset(-4 * d, 0f), Size(54 * d, 18 * d), CornerRadius(9 * d))
}

fun DrawScope.leaf(x: Float, y: Float, degrees: Float, scale: Float, color: Color) = shape(
    "M0 0C-10-14-34-8-38-26-20-34-6-26-2-12-8-34-34-38-32-58-12-60 0-46 0-30-4-54-16-66-6-86 8-72 12-52 4-30 6-46 20-58 36-52 34-36 12-34 4-12 12-26 30-30 40-20 34-6 12-12 0 0Z",
    color, x, y, scale, degrees,
)

/** Fills an 80 by 92 area. */
fun DrawScope.owl() {
    val s = size.width / 80f / density
    fun p(d: String, color: Color) = shape(d, color, 40f * s, 48f * s, s)
    fun o(x: Float, y: Float, rx: Float, ry: Float, color: Color) {
        val u = size.width / 80f
        drawOval(color, Offset((40 + x - rx) * u, (48 + y - ry) * u), Size(rx * 2 * u, ry * 2 * u))
    }
    p("M-32-28l4-20 20 10zM32-28l-4-20-20 10z", Color(0xFF7B4BC4))
    o(0f, 0f, 34f, 42f, Color(0xFF8A5BD1))
    o(0f, 14f, 20f, 24f, Color(0xFFD9C2FF))
    for (side in listOf(-1f, 1f)) {
        o(13f * side, -14f, 14f, 14f, Color.White)
        o(11f * side, -13f, 6f, 6f, Color(0xFF23305A))
    }
    p("M-5-4h10L0 6z", Color(0xFFFFB13D))
    p("M-34 22h30l4 5 4-5h30v20H4l-4 4-4-4h-30z", Color(0xFFE5483A))
    p("M-30 25h24v13h-24zM6 25h24v13H6z", Color.White)
}

/** The bottom edge of a sheet of cut paper, [y] down and [height] dp deep, with a little shadow. */
fun DrawScope.paperEdge(color: Color, y: Float, wave: Float, flip: Boolean = false) {
    val w = size.width
    val base = y * density
    val h = wave * density * if (flip) -1 else 1
    fun path(dy: Float) = Path().apply {
        moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, base + dy)
        cubicTo(w * .75f, base + h + dy, w * .62f, base + h + dy, w * .5f, base + dy)
        cubicTo(w * .32f, base - h + dy, w * .2f, base + h + dy, 0f, base + dy)
        close()
    }
    for (i in 4 downTo 1) drawPath(path(i * 2.2f * density), Color(0xFF1D2342).copy(alpha = .06f))
    drawPath(path(0f), color)
}

fun DrawScope.glow(color: Color, center: Offset, radius: Float) = drawCircle(
    androidx.compose.ui.graphics.Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center,
)

fun DrawScope.wood(planks: Boolean = true) {
    drawRect(
        androidx.compose.ui.graphics.Brush.radialGradient(
            listOf(Color(0xFF6E3A1C), Color(0xFF4A2412), Color(0xFF331709)),
            Offset(size.width / 2, size.height * .08f), size.maxDimension,
        ),
    )
    if (planks) {
        var x = 58 * density
        while (x < size.width) { drawLine(Color.Black.copy(alpha = .16f), Offset(x, 0f), Offset(x, size.height), 2 * density); x += 60 * density }
    }
    // Lamplight.
    val light = Path().apply {
        moveTo(size.width * .64f, 0f); lineTo(size.width * .2f, 400 * density); lineTo(size.width * 1.08f, 400 * density); close()
    }
    drawPath(light, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0x30FFDF9A), Color(0x00FFDF9A)), 0f, 400 * density))
}

/** A hand-drawn wavy underline. */
fun DrawScope.squiggle(color: Color) = drawPath(
    Path().apply {
        val step = size.width / 8
        val middle = size.height / 2
        moveTo(2 * density, middle)
        repeat(4) { relativeQuadraticTo(step * .48f, -middle, step * .96f, 0f); relativeQuadraticTo(step * .48f, middle, step * .96f, 0f) }
    },
    color, style = Stroke(4 * density, cap = StrokeCap.Round),
)
