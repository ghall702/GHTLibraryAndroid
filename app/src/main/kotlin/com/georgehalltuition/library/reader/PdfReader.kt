package com.georgehalltuition.library.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.georgehalltuition.library.core.Spreads
import kotlin.math.sqrt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop

enum class Turn { NEXT, PREVIOUS }

private val invert = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -.9f, 0f, 0f, 0f, 245f,
            0f, -.9f, 0f, 0f, 245f,
            0f, 0f, -.9f, 0f, 245f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** Pages that follow the finger, one or two to a screen, never stretched. */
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
) = key(double, coverAlone) {
    val spreads = remember { Spreads.build(pages.pageCount, double, coverAlone) }
    val start = remember { spreads.indexOfFirst { page - 1 in it }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = start) { spreads.size }
    val currentPage by rememberUpdatedState(page)
    val report by rememberUpdatedState(onPage)
    val tapMiddle by rememberUpdatedState(onTapMiddle)
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { index ->
            zoom = 1f
            offset = Offset.Zero
            // Changing the layout can regroup the same page; that is not a page turn.
            if (currentPage - 1 !in spreads[index]) report(spreads[index].first() + 1)
        }
    }
    LaunchedEffect(pager) {
        turns.collect { turn ->
            val target = pager.targetPage + if (turn == Turn.NEXT) 1 else -1
            if (target in spreads.indices) pager.animateScrollToPage(target)
        }
    }
    val tapTurns = remember { kotlinx.coroutines.channels.Channel<Turn>(kotlinx.coroutines.channels.Channel.CONFLATED) }
    LaunchedEffect(pager) {
        for (turn in tapTurns) {
            val target = pager.targetPage + if (turn == Turn.NEXT) 1 else -1
            if (target in spreads.indices) pager.animateScrollToPage(target)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Pinch to zoom, then drag to move around. One finger at normal size turns pages.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1 || zoom > 1f) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                            val limit = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
                            val moved = offset + event.calculatePan()
                            offset = Offset(
                                moved.x.coerceIn(-limit.x, limit.x),
                                moved.y.coerceIn(-limit.y, limit.y),
                            )
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { at ->
                    when {
                        zoom > 1f -> tapMiddle()
                        at.x < size.width * EDGE -> tapTurns.trySend(Turn.PREVIOUS)
                        at.x > size.width * (1 - EDGE) -> tapTurns.trySend(Turn.NEXT)
                        else -> tapMiddle()
                    }
                }
            },
    ) {
        HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            userScrollEnabled = zoom == 1f,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            val shown = index == pager.settledPage
            Row(
                Modifier.fillMaxSize().graphicsLayer {
                    if (shown) {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = offset.x
                        translationY = offset.y
                    }
                },
            ) {
                val spread = spreads[index]
                spread.forEachIndexed { side, number ->
                    PdfPage(
                        pages, number, dark,
                        sharp = shown && zoom > 1.3f,
                        alignment = when {
                            spread.size == 1 -> Alignment.Center
                            side == 0 -> Alignment.CenterEnd
                            else -> Alignment.CenterStart
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

const val EDGE = 0.22f
private const val MAX_PIXELS = 14_000_000f

@Composable
private fun PdfPage(
    pages: PageSource,
    index: Int,
    dark: Boolean,
    sharp: Boolean,
    alignment: Alignment,
    modifier: Modifier,
) = BoxWithConstraints(modifier, contentAlignment = alignment) {
    val aspect by produceState<Float?>(null, pages, index) { value = pages.aspect(index) }
    val ratio = aspect ?: return@BoxWithConstraints
    val boxW = constraints.maxWidth
    val boxH = constraints.maxHeight
    if (boxW <= 0 || boxH <= 0) return@BoxWithConstraints
    val w = minOf(boxW.toFloat(), boxH * ratio).coerceAtLeast(1f)
    val h = (w / ratio).coerceAtLeast(1f)
    val quality = (if (sharp) 2.5f else 1f).coerceAtMost(sqrt(MAX_PIXELS / (w * h)).coerceAtLeast(.5f))

    var bitmap by remember(index) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pages, index, w, h, quality) {
        pages.render(index, (w * quality).toInt().coerceAtLeast(1), (h * quality).toInt().coerceAtLeast(1))
            ?.let { bitmap = it }
    }
    val size = with(LocalDensity.current) { Modifier.size(w.toDp(), h.toDp()) }
    Box(size.semantics { contentDescription = "Page ${index + 1}" }, contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(
                it.asImageBitmap(), null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit, colorFilter = if (dark) invert else null,
            )
        } ?: CircularProgressIndicator()
    }
}
