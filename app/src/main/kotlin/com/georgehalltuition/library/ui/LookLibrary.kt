package com.georgehalltuition.library.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.Shelf

@Composable
fun LookLibrary(
    books: List<Book>?, shelves: List<Shelf>, query: String, shelfId: String?, saved: Set<String>, syncing: Boolean, syncError: String?,
    onQuery: (String) -> Unit, onShelf: (String?) -> Unit, onBook: (String) -> Unit,
) {
    val look = LocalLook.current
    val sorted = remember(shelves) { shelves.sortedWith(compareBy({ it.sortOrder }, { it.name })) }
    val shelf = sorted.firstOrNull { it.id == shelfId }
    val browsing = query.isBlank() && shelf == null && !books.isNullOrEmpty()

    LazyVerticalGrid(
        GridCells.Adaptive(142.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, LocalTabsHeight.current + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        wide("top") {
            Column(Modifier.headerArt(look, shelf)) {
                LookHeader(
                    shelf?.name ?: look.style.libraryTitle, Modifier.edgeToEdge(),
                    color = when (look) { Look.PLAYGROUND -> Color.White; else -> LocalContentColor.current },
                    size = if (look == Look.PLAYGROUND) 44f else if (look == Look.SCRAPBOOK) 40f else 34f,
                )
                LookSearch(query, onQuery)
                Row(
                    Modifier.padding(top = 12.dp).edgeToEdge().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp),
                ) {
                    Pill("All", shelfId == null, 0) { onShelf(null) }
                    sorted.forEachIndexed { i, it -> Pill(it.name, shelfId == it.id, i + 1) { onShelf(if (shelfId == it.id) null else it.id) } }
                }
            }
        }
        when {
            books == null || (books.isEmpty() && syncing) ->
                wide("loading") { Box(Modifier.fillMaxWidth().height(240.dp), Alignment.Center) { CircularProgressIndicator() } }
            books.isEmpty() && syncError != null && query.isEmpty() ->
                wide("error") { EmptyMessage(Icons.Outlined.CloudOff, "The library couldn’t be loaded", syncError) }
            books.isEmpty() -> wide("none") { EmptyMessage(Icons.Outlined.SearchOff, "No books found", "Try a different word or shelf.") }
            else -> {
                if (browsing) {
                    landing(look, books, sorted, onShelf, onBook)
                    if (look in withLanding && sorted.isNotEmpty()) wide("all") { LookHeading("All books", Modifier.edgeToEdge()) }
                }
                itemsIndexed(books, key = { _, it -> it.id }) { i, it -> LookTile(it, it.id in saved, { onBook(it.id) }, index = i) }
            }
        }
    }
}

private val withLanding = setOf(Look.PREMIERE, Look.STORY, Look.COVER, Look.ARCADE, Look.STACKS, Look.PAPER)

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key, { GridItemSpan(maxLineSpan) }, "wide") { Column { content() } }

/** Lets a full-width child ignore the grid's side padding. */
private fun Modifier.edgeToEdge() = layout { child, limits ->
    val out = 20.dp.roundToPx()
    val placed = child.measure(limits.copy(minWidth = limits.maxWidth + 2 * out, maxWidth = limits.maxWidth + 2 * out))
    layout(limits.maxWidth, placed.height) { placed.place(-out, 0) }
}

/** What each look shows before anything has been searched for or chosen. */
private fun LazyGridScope.landing(look: Look, books: List<Book>, shelves: List<Shelf>, onShelf: (String) -> Unit, onBook: (String) -> Unit) {
    fun on(shelf: Shelf) = books.filter { b -> b.shelves.any { it.id == shelf.id } }
    when (look) {
        Look.PREMIERE -> {
            wide("latest") {
                LookHeading("Latest arrivals", Modifier.edgeToEdge())
                Numbered(books.sortedByDescending { it.createdInstant }.take(8), onBook)
            }
            shelves.forEach { s ->
                val row = on(s)
                if (row.isNotEmpty()) wide("row-${s.id}") {
                    LookHeading("In ${s.name}", Modifier.edgeToEdge(), "See all") { onShelf(s.id) }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(row, key = { it.id }) { LookTile(it, false, { onBook(it.id) }, Modifier.width(118.dp)) }
                    }
                }
            }
        }
        Look.STACKS -> shelves.forEach { s ->
            val row = on(s)
            if (row.isNotEmpty()) wide("row-${s.id}") {
                Column {
                    Text(
                        s.name,
                        Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFF3C969)).clickable { onShelf(s.id) }.padding(14.dp, 12.dp),
                        Color(0xFF3A1D10), style = lettering(16f),
                    )
                    ShelfOfBooks(row, onBook)
                }
            }
        }
        Look.STORY -> if (shelves.isNotEmpty()) wide("map") { Centred { Islands(shelves.take(6)) { onShelf(it) } } }
        Look.PAPER -> if (shelves.isNotEmpty()) wide("bands") { Bands(shelves.take(6), onShelf) }
        Look.ARCADE -> shelves.take(6).chunked(2).forEach { pair ->
            wide("worlds-${pair[0].id}") {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    pair.forEach { SubjectTile(it, Modifier.weight(1f)) { onShelf(it.id) } }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
        Look.COVER -> books.maxByOrNull { it.createdInstant }?.let { book ->
            wide("feature") {
                Row(Modifier.fillMaxWidth().clickable { onBook(book.id) }, Arrangement.spacedBy(18.dp)) {
                    LookCover(book, Modifier.width(190.dp))
                    Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
                        Text(book.title, style = lettering(28f), maxLines = 5, overflow = TextOverflow.Ellipsis)
                        book.summary?.takeIf { it.isNotBlank() }?.let { Text(it, maxLines = 5, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) }
                        Text(book.authorLine, fontFamily = PlayfairItalic, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        else -> Unit
    }
}

/** Colour behind the title, search and shelves. It reaches past the grid's padding to the screen edges. */
private fun Modifier.headerArt(look: Look, shelf: Shelf?): Modifier = when (look) {
    Look.PLAYGROUND -> drawBehind {
        val ink = shelf?.let { look.style.covers[Motif.of(it.name).ordinal % look.style.covers.size] }
        // Only backgrounds white lettering can be read on.
        val fill = ink?.bg?.takeIf { it in darkEnough } ?: Color(0xFF5B2BE0)
        val out = 20 * density
        val h = 128 * density + (size.height - 236 * density).coerceAtLeast(0f)
        drawRect(fill, Offset(-out, 0f), Size(size.width + 2 * out, h))
        drawContext.canvas.save()
        drawContext.canvas.clipRect(-out, 0f, size.width + out, h)
        drawCircle(Color(0xFFFFC629), 92 * density, Offset(size.width * .94f, h + 6 * density))
        drawCircle(Color(0xFFFF7AB8), 42 * density, Offset(size.width * .94f, h + 6 * density))
        drawContext.canvas.restore()
    }
    Look.PAPER -> drawBehind {
        val out = 20 * density
        translate(-out) {
            val whole = Size(size.width + 2 * out, size.height)
            val h = (size.height - 74 * density)
            val p = Path().apply {
                moveTo(0f, 0f); lineTo(whole.width, 0f); lineTo(whole.width, h)
                cubicTo(whole.width * .75f, h + 34 * density, whole.width * .6f, h + 26 * density, whole.width * .48f, h)
                cubicTo(whole.width * .3f, h - 30 * density, whole.width * .15f, h + 10 * density, 0f, h + 14 * density)
                close()
            }
            drawPath(p, Color(0xFFF25C54))
        }
    }
    else -> this
}

private val darkEnough = setOf(Color(0xFF2B4BFF), Color(0xFF007F5F), Color(0xFF5B2BE0), Color(0xFF16163A))

@Composable
fun LookSearch(value: String, onValue: (String) -> Unit, hint: String = "Title, author, series or ISBN") {
    val look = LocalLook.current
    val s = look.style
    val black = Color(0xFF141414)
    val shape = RoundedCornerShape(
        when (look) { Look.COMIC, Look.COVER -> 0.dp; Look.PREMIERE, Look.STACKS, Look.ARCADE -> 12.dp; else -> 26.dp },
    )
    val glass = look == Look.AURORA
    val fill = when (look) {
        Look.AURORA -> Color.White.copy(alpha = .17f)
        Look.PREMIERE -> Color(0xFF1C1E27)
        Look.ARCADE -> Color(0xFF120630)
        Look.PLAYGROUND -> Color.White
        else -> s.card
    }
    val ink = if (glass || look == Look.PREMIERE || look == Look.ARCADE) Color.White else s.onCard
    val line = when (look) {
        Look.COMIC -> Modifier.border(3.dp, black)
        Look.COVER -> Modifier.border(2.dp, black)
        Look.ARCADE -> Modifier.border(2.dp, Color(0xFF22E6FF), shape)
        Look.AURORA -> Modifier.border(1.dp, Color.White.copy(alpha = .5f), shape)
        Look.PLAYGROUND, Look.SCRAPBOOK -> Modifier.border(2.dp, s.onCard, shape)
        else -> Modifier
    }
    Row(
        Modifier.fillMaxWidth()
            .then(if (look == Look.COMIC) Modifier.drawBehind { drawRect(black, Offset(4 * density, 4 * density), size) } else Modifier)
            .clip(shape).background(fill).then(line).height(52.dp).padding(start = 16.dp, end = 4.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = ink)
        BasicTextField(
            value, onValue, Modifier.weight(1f).semantics { contentDescription = hint }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink), cursorBrush = SolidColor(ink),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, color = ink.copy(alpha = .78f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            },
        )
        if (value.isNotEmpty()) IconButton({ onValue("") }) { Icon(Icons.Filled.Close, "Clear search", tint = ink) }
    }
}

@Composable
private fun Pill(text: String, on: Boolean, index: Int, onClick: () -> Unit) {
    val look = LocalLook.current
    val s = look.style
    val scheme = MaterialTheme.colorScheme
    val black = Color(0xFF141414)
    val square = look == Look.COMIC || look == Look.COVER || look == Look.SCRAPBOOK
    val shape = RoundedCornerShape(if (square) 0.dp else 22.dp)
    val notes = listOf(Color(0xFFFFD166), Color(0xFFFFB3C6), Color(0xFFB5E48C), Color(0xFFCDB4FF), Color(0xFFA9D8F0))
    val (fill, ink) = when (look) {
        Look.PLAYGROUND -> if (on) Color(0xFF16163A) to Color.White else s.card to s.onCard
        Look.PREMIERE -> if (on) scheme.secondary to scheme.onSecondary else Color(0xFF1C1E27) to Color.White
        Look.COMIC -> if (on) Color(0xFFC81E1E) to Color.White else Color.White to black
        Look.AURORA -> if (on) Color.White to Color(0xFF3A1BB0) else Color.White.copy(alpha = .15f) to Color.White
        Look.COVER -> if (on) black to Color.White else Color.White to black
        Look.SCRAPBOOK -> notes[index % notes.size] to s.onCard
        Look.STACKS -> if (on) Color(0xFFF3C969) to Color(0xFF3A1D10) else Color(0xFF331709) to Color(0xFFFFE9C9)
        Look.STORY -> if (on) Color(0xFF5543CC) to Color.White else Color.White to s.onCard
        Look.ARCADE -> if (on) Color(0xFF22E6FF) to Color(0xFF120630) else Color(0xFF120630) to Color.White
        else -> if (on) scheme.primary to scheme.onPrimary else Color.White to s.onCard
    }
    Box(
        Modifier.semantics { selected = on }
            .then(if (look == Look.SCRAPBOOK) Modifier.rotate(if (index % 2 == 0) -1.5f else 1.5f) else Modifier)
            .clip(shape).background(fill)
            .then(
                when {
                    look == Look.COMIC -> Modifier.border(3.dp, black)
                    look == Look.COVER || (look == Look.SCRAPBOOK && on) -> Modifier.border(2.dp, black)
                    look == Look.ARCADE -> Modifier.border(1.5.dp, Color(0xFF22E6FF), shape)
                    look == Look.AURORA -> Modifier.border(1.dp, Color.White.copy(alpha = .5f), shape)
                    else -> Modifier
                },
            ).clickable(role = Role.Button, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 16.dp),
        Alignment.Center,
    ) {
        if (square) Text(text, color = ink, style = lettering(17f)) else Text(text, color = ink, style = MaterialTheme.typography.labelLarge)
    }
}

/** Shelves as islands, joined by a dotted trail. */
@Composable
private fun Islands(shelves: List<Shelf>, onShelf: (String) -> Unit) {
    val step = 132
    Box(
        Modifier.fillMaxWidth().height((shelves.size * step + 30).dp).drawBehind {
            val trail = Path()
            shelves.indices.forEach { i ->
                val x = size.width * if (i % 2 == 0) .27f else .73f
                val y = (i * step + 92) * density
                if (i == 0) trail.moveTo(x, y) else {
                    val before = size.width * if (i % 2 == 0) .73f else .27f
                    trail.cubicTo(before, y - step * .4f * density, x, y - step * .7f * density, x, y)
                }
            }
            drawPath(
                trail, Color.White,
                style = Stroke(6 * density, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 16 * density))),
            )
            cloud(size.width / density * .68f, 40f, .7f)
        },
    ) {
        val land = listOf(0xFF8BD17C, 0xFFFFB8CF, 0xFFC5A6FF, 0xFFFFD36E, 0xFF7EDCC5, 0xFFFF9A76)
        Row {
            for (side in 0..1) Box(Modifier.weight(1f)) {
                shelves.forEachIndexed { i, shelf ->
                    if (i % 2 == side) {
                        val motif = Motif.of(shelf.name)
                        val sand = CoverInk(Color(land[i % land.size]), Color.White, Color(0xFFE4705A), Color(0xFF5C7CFA), Color(0xFF23305A))
                        Box(
                            Modifier.align(Alignment.TopCenter).offset(y = (i * step).dp).size(170.dp, 154.dp)
                                .clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button) { onShelf(shelf.id) },
                            Alignment.BottomCenter,
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawOval(Color(0xFF0A5A7A).copy(alpha = .22f), Offset(6 * density, 116 * density), Size(size.width - 12 * density, 34 * density))
                                shape("M-78 6q78-34 156 0q-10 40-78 42T-78 6Z", Color(0xFFE8C48A), 85f, 96f)
                                shape("M-78 4q78-40 156 0q-24 18-78 18T-78 4Z", sand.bg, 85f, 96f)
                                translate(42 * density, 4 * density) { motif(motif, sand, width = 86 * density) }
                            }
                            Text(
                                shelf.name, Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(14.dp, 4.dp),
                                Color(0xFF23305A), style = lettering(17f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Shelves as overlapping sheets of cut paper, edge to edge. */
@Composable
private fun Bands(shelves: List<Shelf>, onShelf: (String) -> Unit) {
    val tones = listOf(1, 2, 3, 4, 0, 6)
    Column {
        shelves.forEachIndexed { i, shelf ->
            val ink = Look.PAPER.style.covers[tones[i % tones.size]]
            Box(
                Modifier.fillMaxWidth().height(116.dp).clickable(role = Role.Button) { onShelf(shelf.id) }.drawBehind {
                    val out = 20 * density
                    val w = size.width + 2 * out
                    val deep = size.height + (if (i == shelves.lastIndex) 0f else 40 * density)
                    val lift = if (i % 2 == 0) 14 * density else -14 * density
                    fun sheet(dy: Float) = Path().apply {
                        moveTo(-out, dy)
                        cubicTo(w * .25f - out, dy - lift, w * .4f - out, dy - lift, w * .55f - out, dy)
                        cubicTo(w * .7f - out, dy + lift, w * .85f - out, dy + lift, w - out, dy - lift * .4f)
                        lineTo(w - out, deep); lineTo(-out, deep); close()
                    }
                    for (s in 1..4) drawPath(sheet(-s * 2f * density), Color(0xFF1D2342).copy(alpha = .05f))
                    drawPath(sheet(0f), ink.bg)
                },
            ) {
                Text(shelf.name, Modifier.align(Alignment.CenterStart).padding(end = 120.dp, top = 8.dp), ink.ink, style = lettering(33f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Canvas(Modifier.align(Alignment.CenterEnd).padding(top = 14.dp).size(92.dp)) { motif(Motif.of(shelf.name), ink) }
            }
        }
    }
}
