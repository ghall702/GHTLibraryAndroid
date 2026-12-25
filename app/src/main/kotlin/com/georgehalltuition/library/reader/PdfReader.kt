package com.georgehalltuition.library.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.georgehalltuition.library.core.BookSpreads
import com.georgehalltuition.library.core.PageDrag
import com.georgehalltuition.library.core.Point
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

enum class Turn { NEXT, PREVIOUS }

const val EDGE = 0.22f

/** How many pages either side of the ones on show stay drawn. */
private const val NEARBY = 3
private const val MAX_PIXELS = 6_000_000f
private const val MAX_SHARP_PIXELS = 14_000_000f
private const val MAX_SHADOW = .45f

/** A book whose pages curl under the finger, one or two to a screen, never stretched. */
@Composable
fun PdfReader(
    pages: PageSource,
    page: Int,
    double: Boolean,
    coverAlone: Boolean,
    dark: Boolean,
    turns: Flow<Turn>,
    onPage: (Int) -> Unit,
    onTapMiddle: () -> Unit,
    modifier: Modifier = Modifier,
    jumps: Flow<Int> = emptyFlow(),
    onTurned: () -> Unit = {},
) = key(pages, double, coverAlone) {
    BoxWithConstraints(modifier.fillMaxSize().background(if (dark) DarkDesk else LightDesk).clipToBounds()) {
        val aspect by produceState<Float?>(null) {
            val every = (pages.pageCount / 9).coerceAtLeast(1)
            value = PageDrag.typicalAspect((0 until pages.pageCount step every).map { pages.aspect(it) })
        }
        val shape = aspect
        if (shape == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
        else Book(
            pages, page, double, coverAlone, dark, turns, jumps, onPage, onTurned, onTapMiddle, shape,
            constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(),
        )
    }
}

val LightDesk = Color(0xFFE6E0D4)
val DarkDesk = Color(0xFF07090C)

@Composable
private fun Book(
    pages: PageSource,
    page: Int,
    double: Boolean,
    coverAlone: Boolean,
    dark: Boolean,
    turns: Flow<Turn>,
    jumps: Flow<Int>,
    onPage: (Int) -> Unit,
    onTurned: () -> Unit,
    onTapMiddle: () -> Unit,
    aspect: Float,
    screenW: Float,
    screenH: Float,
) {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val report by rememberUpdatedState(onPage)
    val sound by rememberUpdatedState(onTurned)
    val tapMiddle by rememberUpdatedState(onTapMiddle)

    // Every page gets the same slot, and sits in the middle of it at its own shape.
    val margin = 10 * density
    val across = if (double) 2 else 1
    val (slotW, slotH) = PageDrag.fit(
        aspect, ((screenW - 2 * margin) / across).coerceAtLeast(1f), (screenH - 2 * margin).coerceAtLeast(1f),
    )
    val spine = if (double) screenW / 2 else (screenW - slotW) / 2
    val top = (screenH - slotH) / 2

    val turner = remember {
        val spreads = BookSpreads(pages.pageCount, double, coverAlone)
        PageTurner(spreads, spreads.of(page - 1), scope) {
            report(spreads.pages(it).first() + 1)
            sound()
        }
    }
    SideEffect { turner.setSize(slotW, slotH) }
    LaunchedEffect(turner) { turns.collect { turner.turn(it == Turn.NEXT) } }
    LaunchedEffect(turner) { jumps.collect { turner.jump(turner.spreads.of(it - 1)) } }

    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // Only pages near the open ones are kept. Changing any of these keys drops work that is out of date.
    val drawn = remember { mutableStateMapOf<Int, Bitmap>() }
    val showing = turner.spreads.pages(turner.spread)
    val sharp = zoom > 1.3f
    LaunchedEffect(turner.spread, slotW, slotH, sharp) {
        val near = (showing.first() - NEARBY..showing.last() + NEARBY).filter { it in 0 until pages.pageCount }
        drawn.keys.retainAll(near.toSet())
        for (index in near.sortedBy { i -> showing.minOf { abs(it - i) } }) {
            val (w, h) = PageDrag.fit(pages.aspect(index), slotW, slotH)
            val fine = sharp && index in showing
            val quality = (if (fine) 2.5f else 1f)
                .coerceAtMost(sqrt((if (fine) MAX_SHARP_PIXELS else MAX_PIXELS) / (w * h)))
            val bw = (w * quality).toInt().coerceAtLeast(1)
            val bh = (h * quality).toInt().coerceAtLeast(1)
            val have = drawn[index]
            if (have == null || have.width != bw || have.height != bh) pages.render(index, bw, bh)?.let { drawn[index] = it }
        }
    }

    val artist = remember(dark, density) { PageArtist(dark, density) }
    Box(
        Modifier
            .fillMaxSize()
            .semantics {
                contentDescription = showing.joinToString(" and ", if (showing.size > 1) "Pages " else "Page ") { "${it + 1}" }
                customActions = listOf(
                    CustomAccessibilityAction("Next page") { turner.turn(true); true },
                    CustomAccessibilityAction("Previous page") { turner.turn(false); true },
                )
            }
            // One place decides what a touch means, so a turn can't be counted twice.
            .pointerInput(turner, spine, slotW) {
                val middle = Offset(size.width / 2f, size.height / 2f)
                fun onPage(at: Offset) = (at - middle - offset) / zoom + middle
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                    val start = onPage(down.position)
                    val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    var mode = Touch.WAITING
                    var last = down.position
                    var interrupted = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val finger = event.changes.firstOrNull { it.id == down.id }
                        // When something else takes a touch over, its last event arrives already used.
                        if (finger != null && !finger.pressed && finger.isConsumed) interrupted = true
                        if (event.changes.count { it.pressed } > 1 && mode != Touch.PINCHING) {
                            if (mode == Touch.TURNING) turner.cancel()
                            mode = Touch.PINCHING
                        }
                        if (finger != null && mode != Touch.PINCHING) {
                            velocity.addPosition(finger.uptimeMillis, finger.position)
                            last = finger.position
                            val moved = last - down.position
                            if (mode == Touch.WAITING && moved.getDistance() > viewConfiguration.touchSlop) {
                                val sideways = abs(moved.x) > abs(moved.y)
                                val spare = size.width * (zoom - 1) / 2
                                // Zoomed in, a drag moves around the page until there is no more of it that way.
                                val atEdge = if (moved.x < 0) offset.x <= -spare + 1 else offset.x >= spare - 1
                                val turnable = sideways && (zoom == 1f || atEdge)
                                mode = when {
                                    turnable && turner.begin(moved.x < 0, start.y - top) -> Touch.TURNING
                                    zoom > 1f -> Touch.PINCHING
                                    else -> Touch.IGNORED
                                }
                            }
                            if (mode == Touch.TURNING) {
                                turner.drag(onPage(last).x - spine, moved.x / zoom, moved.y / zoom)
                            }
                        }
                        if (mode == Touch.PINCHING) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                            val limit = middle * (zoom - 1)
                            val to = offset + event.calculatePan()
                            offset = Offset(to.x.coerceIn(-limit.x, limit.x), to.y.coerceIn(-limit.y, limit.y))
                        }
                        event.changes.forEach { it.consume() }
                        if (event.changes.none { it.pressed }) break
                        if (finger == null && mode == Touch.TURNING) {
                            turner.cancel()
                            mode = Touch.IGNORED
                        }
                    }
                    when {
                        interrupted -> turner.cancel()
                        mode == Touch.TURNING -> turner.release(
                            (last.x - down.position.x) / zoom, velocity.calculateVelocity().x / zoom,
                            far = zoom > 1f && abs(last.x - down.position.x) > size.width * .4f,
                        )
                        mode != Touch.WAITING -> Unit
                        zoom == 1f && last.x < size.width * EDGE -> turner.turn(false, start.y - top)
                        zoom == 1f && last.x > size.width * (1 - EDGE) -> turner.turn(true, start.y - top)
                        else -> tapMiddle()
                    }
                }
            }
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = offset.x
                translationY = offset.y
            }
            .drawBehind {
                drawIntoCanvas { artist.draw(it.nativeCanvas, turner, drawn, spine, top, slotW, slotH) }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (showing.any { it !in drawn }) CircularProgressIndicator()
    }
}

private enum class Touch { WAITING, TURNING, PINCHING, IGNORED }

/** Draws the open book, the page being turned, and their shadows. */
private class PageArtist(private val dark: Boolean, private val density: Float) {
    private val paperColour = if (dark) 0xFF0F1012.toInt() else 0xFFFFFDF7.toInt()
    private val paper = Paint().apply { color = paperColour }
    private val ink = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        // White becomes the paper's own colour, so a page that doesn't fill its slot has no visible edge.
        colorFilter = ColorMatrixColorFilter(
            if (dark) ColorMatrix(
                floatArrayOf(-.9f, 0f, 0f, 0f, 244.5f, 0f, -.9f, 0f, 0f, 245.5f, 0f, 0f, -.9f, 0f, 247.5f, 0f, 0f, 0f, 1f, 0f),
            ) else ColorMatrix().apply { setScale(1f, .992f, .969f, 1f) },
        )
    }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (dark) 0x80E4DFD3.toInt() else 0x80584F40.toInt()
        textSize = 10 * density
        textAlign = Paint.Align.RIGHT
    }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }

    fun draw(c: Canvas, turner: PageTurner, drawn: Map<Int, Bitmap>, spine: Float, top: Float, w: Float, h: Float) {
        val spreads = turner.spreads
        val turning = turner.turning
        val leaf = turning?.let { spreads.leaf(turner.spread, it.next) }
        val left = if (leaf != null) leaf.leftUnder else spreads.left(turner.spread)
        val right = if (leaf != null) leaf.rightUnder else spreads.right(turner.spread)

        c.save()
        c.translate(spine, top)
        bookShadow(c, if (left != null) -w else 0f, if (right != null) w else 0f, h)
        fun face(page: Int, mirror: Boolean = false, spineLeft: Boolean = true) =
            face(c, page, drawn[page], w, h, mirror, spineLeft, spreads.double)
        if (left != null) {
            c.save()
            c.translate(-w, 0f)
            face(left, spineLeft = false)
            c.restore()
        }
        if (right != null) face(right)

        if (turning != null && leaf != null) {
            val fold = turner.fold(turning)
            val mirrored = turner.isMirrored(turning)
            if (mirrored) c.scale(-1f, 1f)
            val lying = if (mirrored) leaf.back else leaf.front
            val turned = if (mirrored) leaf.front else leaf.back
            val lifted = path(fold.lifted)
            val flap = path(fold.flap)
            val n = fold.normal
            val reach = kotlin.math.hypot(w - fold.at.x, fold.grabY - fold.at.y) / 2
            val strength = minOf(1f, fold.progress * 5, (1 - fold.progress) * 5)

            // The part still lying flat.
            if (lying != null) {
                c.save()
                c.clipOutPath(lifted)
                face(lying, mirror = mirrored, spineLeft = !mirrored)
                c.restore()
            }
            if (!fold.isFlat) {
                // The shadow the bend throws on the page being uncovered.
                c.save()
                c.clipRect(0f, 0f, w, h)
                c.clipPath(lifted)
                across(c, fold.crease, n, minOf(reach, w * .3f) + 1, black(MAX_SHADOW * strength), black(.12f * strength), 0)
                c.restore()

                // The turned-over part. With one page it slips away past the spine.
                val alpha = if (spreads.double) 1f else (1 + turning.x / w).coerceIn(0f, 1f)
                if (alpha < 1f) c.saveLayerAlpha(-w - 1, -h, w + 1, 2 * h, (alpha * 255).toInt()) else c.save()
                c.save()
                c.clipOutPath(flap)
                for (i in 1..6) {
                    soft.color = black(.035f * strength)
                    soft.strokeWidth = i * 3.2f * density
                    c.drawPath(flap, soft)
                }
                c.restore()
                c.clipPath(flap)
                c.save()
                c.concat(reflection(fold.crease, n))
                if (turned != null) {
                    face(turned, mirror = !mirrored, spineLeft = mirrored)
                } else {
                    // Bare paper, with the print just showing through.
                    face(lying!!, spineLeft = true)
                    c.drawRect(0f, 0f, w, h, Paint(paper).apply { this.alpha = 236 })
                }
                c.restore()
                bend(c, fold.crease, Point(-n.x, -n.y), reach + 1, strength)
                c.restore()
                // The crease itself, which also hides the seam between the two halves.
                val ends = fold.lifted.filter { abs((it.x - fold.crease.x) * n.x + (it.y - fold.crease.y) * n.y) < .5f }
                if (ends.size > 1) {
                    shade.shader = null
                    shade.color = if (dark) 0xFF050607.toInt() else 0xFFA09D96.toInt()
                    shade.strokeWidth = 1.2f * density
                    c.drawLine(ends.first().x, ends.first().y, ends.last().x, ends.last().y, shade)
                    shade.color = 0xFF000000.toInt()
                }
            }
        }
        c.restore()
    }

    private fun face(c: Canvas, page: Int, bitmap: Bitmap?, w: Float, h: Float, mirror: Boolean, spineLeft: Boolean, double: Boolean) {
        c.save()
        if (mirror) {
            c.translate(w, 0f)
            c.scale(-1f, 1f)
        }
        c.drawRect(0f, 0f, w, h, paper)
        if (bitmap != null) {
            val (bw, bh) = PageDrag.fit(bitmap.width.toFloat() / bitmap.height, w, h)
            c.drawBitmap(bitmap, null, RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), ink)
        }
        c.drawText("${page + 1}", w - 8 * density, h - 7 * density, number)
        if (double) {
            // The pages dip where they meet.
            val inner = if (spineLeft) 0f else w
            val outer = if (inner == 0f) w * .07f else w * .93f
            shade.shader = LinearGradient(inner, 0f, outer, 0f, black(if (dark) .35f else .16f), 0, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, shade)
        }
        c.restore()
    }

    /** Light and dark across the curve of the paper, so the page looks bent and not just folded. */
    private fun bend(c: Canvas, from: Point, way: Point, width: Float, strength: Float) {
        val shine = (if (dark) .10f else .55f) * strength
        shade.shader = LinearGradient(
            from.x, from.y, from.x + way.x * width, from.y + way.y * width,
            intArrayOf(black(.30f * strength), black(.10f * strength), white(shine), black(.05f * strength), black(.10f * strength)),
            floatArrayOf(0f, .12f, .30f, .62f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawPaint(shade)
    }

    private fun across(c: Canvas, from: Point, way: Point, width: Float, a: Int, b: Int, end: Int) {
        shade.shader = LinearGradient(
            from.x, from.y, from.x + way.x * width, from.y + way.y * width,
            intArrayOf(a, b, end), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawPaint(shade)
    }

    private fun bookShadow(c: Canvas, left: Float, right: Float, h: Float) {
        if (left == right) return
        soft.color = black(if (dark) .10f else .028f)
        for (i in 1..7) {
            soft.strokeWidth = i * 3.4f * density
            c.drawRect(left + 5 * density, 6 * density, right - 5 * density, h + 1 * density, soft)
        }
    }

    private fun path(points: List<Point>) = Path().apply {
        points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }

    private fun reflection(on: Point, n: Point) = Matrix().apply {
        val d = 2 * (on.x * n.x + on.y * n.y)
        setValues(
            floatArrayOf(
                1 - 2 * n.x * n.x, -2 * n.x * n.y, d * n.x,
                -2 * n.x * n.y, 1 - 2 * n.y * n.y, d * n.y,
                0f, 0f, 1f,
            ),
        )
    }

    private fun black(alpha: Float) = Color.Black.copy(alpha = alpha.coerceIn(0f, 1f)).toArgb()
    private fun white(alpha: Float) = Color.White.copy(alpha = alpha.coerceIn(0f, 1f)).toArgb()
}
