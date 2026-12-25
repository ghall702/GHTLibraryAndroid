package com.georgehalltuition.library.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.Inbox
import com.georgehalltuition.library.core.InboxItem
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.core.Shelf
import com.georgehalltuition.library.core.parseInstant
import com.georgehalltuition.library.data.ProgressRow

/** The book at the top of the home screen. [place] is null when nothing has been started yet. */
private class Hero(val book: Book, val place: ProgressRow?, val look: Look, val open: () -> Unit, val details: () -> Unit) {
    val page = place?.let { "Page ${it.page} of ${it.total}" } ?: "Ready when you are"
    val part = place?.let { it.page.toFloat() / it.total.coerceAtLeast(1) }
    val button = if (place != null) look.style.carryOn else look.style.start
}

@Composable
fun LookHome(
    me: Me, books: List<Book>?, shelves: List<Shelf>, progress: List<ProgressRow>, inbox: Inbox, saved: Set<String>, online: Boolean,
    onRead: (String) -> Unit, onBook: (String) -> Unit, onInboxItem: (InboxItem) -> Unit,
    onLibrary: () -> Unit, onShelf: (String) -> Unit, onInbox: () -> Unit, hour: Int,
) {
    val look = LocalLook.current
    val byId = remember(books) { books.orEmpty().associateBy { it.id } }
    val reading = remember(byId, progress) { progress.mapNotNull { p -> byId[p.bookId]?.let { it to p } }.take(12) }
    val newest = remember(books) { books.orEmpty().sortedByDescending { it.createdInstant }.take(12) }
    val sent = inbox.items.take(3)
    val top = reading.firstOrNull()
    val hero = (top?.first ?: newest.firstOrNull())?.let { book ->
        Hero(book, top?.second, look, { if (top != null) onRead(book.id) else onBook(book.id) }, { onBook(book.id) })
    }
    val tiles = shelves.sortedWith(compareBy({ it.sortOrder }, { it.name })).take(4)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalTabsHeight.current + 24.dp)) {
        item(key = "top") {
            Column(Modifier.topArt(look)) {
                if (look != Look.PREMIERE || hero == null) {
                    LookHeader(
                        look.greeting(me.firstName, hour), size = if (look == Look.COVER) 62f else if (look == Look.SCRAPBOOK) 44f else 38f,
                        color = if (look == Look.PAPER) Color(0xFFFFF1E0) else LocalContentColor.current,
                    )
                }
                if (look == Look.ARCADE) Level(progress.sumOf { it.page })
                if (!online) Banner(
                    Icons.Outlined.CloudOff, "You’re offline. Books kept on this device are still here to read.",
                    Modifier.padding(20.dp, if (look == Look.PREMIERE) 56.dp else 4.dp, 20.dp, 12.dp),
                )
                if (hero != null) Centred { HeroCard(hero) }
            }
        }
        if (tiles.isNotEmpty() && look in setOf(Look.PLAYGROUND, Look.COMIC, Look.AURORA, Look.ARCADE)) item(key = "subjects") {
            Centred(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) { Subjects(tiles, onShelf) }
        }
        item(key = "sent") {
            LookHeading(look.style.sent, action = "See all", onAction = onInbox)
            if (sent.isEmpty()) Text("When someone sends you a book, it will appear here.", Modifier.padding(horizontal = 20.dp))
        }
        itemsIndexed(sent, key = { _, it -> it.id }) { i, item ->
            Centred(Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp)) {
                if (look == Look.STORY && i == 0) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Canvas(Modifier.size(70.dp, 80.dp)) { owl() }
                    SentCard(item, byId[item.bookId], i, Modifier.weight(1f)) { onInboxItem(item) }
                } else {
                    SentCard(item, byId[item.bookId], i, Modifier.fillMaxWidth()) { onInboxItem(item) }
                }
            }
        }
        val others = reading.drop(1)
        if (others.isNotEmpty()) item(key = "reading") {
            LookHeading(if (look == Look.ARCADE) "Still in play" else "Also on the go")
            Covers(others.map { it.first }, saved, onRead)
        }
        if (newest.isNotEmpty()) item(key = "new") {
            LookHeading(look.style.newest, action = "Browse all", onAction = onLibrary)
            when (look) {
                Look.STACKS -> ShelfOfBooks(newest, onBook)
                Look.PREMIERE -> Numbered(newest.take(8), onBook)
                else -> Covers(newest, saved, onBook)
            }
        }
    }
}

/** Scenery behind the greeting and the first book. It scrolls away with them. */
private fun Modifier.topArt(look: Look): Modifier = when (look) {
    Look.STORY -> drawBehind {
        val w = size.width / density
        val h = size.height / density
        drawRect(Brush.verticalGradient(listOf(Color(0xFFFFB88A), Color(0xFFFFDDA6)), 0f, size.height * .75f))
        drawCircle(Color(0xFFFFF4D6), 44 * density, Offset(size.width * .8f, 122 * density))
        cloud(34f, 142f, .8f); cloud(w * .62f, 178f, .6f)
        fun hill(color: Color, y: Float, d: String) = shape(d, color, 0f, h - y, w / 360f)
        hill(Color(0xFFB9E5C4), 190f, "M0 30Q80-30 180 26T360 0V400H0Z")
        tree(w * .1f, h - 150f, .8f, Color(0xFF2E8B6B)); tree(w * .92f, h - 160f, .9f, Color(0xFF2E8B6B))
        hill(Color(0xFF9ADBC0), 120f, "M0 30Q120-20 230 26T360 20V400H0Z")
    }
    Look.PAPER -> drawBehind {
        val h = size.height / density
        val w = size.width / density
        paperEdge(Color(0xFF247BA0), h - 92f, 34f)
        paperEdge(Color(0xFF30336B), h - 210f, 34f, flip = true)
        drawCircle(Color(0xFF1D2342).copy(alpha = .2f), 36 * density, Offset(size.width - 62 * density, 134 * density))
        drawCircle(Color(0xFFF7B267), 36 * density, Offset(size.width - 62 * density, 130 * density))
        leaf(22f, h - 24f, 16f, 1.25f, Color(0xFF2A9D8F)); leaf(w - 16f, h - 20f, -24f, 1.5f, Color(0xFFF25C54))
    }
    Look.COVER -> background(Color(0xFFF4C430))
    Look.COMIC -> drawBehind {
        drawRect(Color(0xFF29A3E0), size = Size(size.width, (size.height - 318 * density).let { if (it > 0) it else size.height }))
    }
    else -> this
}

@Composable
private fun HeroCard(hero: Hero) {
    val book = hero.book
    val look = hero.look
    val ink = look.inkFor(book.id)
    val black = Color(0xFF141414)
    when (look) {
        Look.PLAYGROUND -> Box(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(250.dp).clip(RoundedCornerShape(32.dp)).background(Color(0xFF2B4BFF))
                .drawBehind {
                    drawCircle(Color(0xFFFF7AB8), 112 * density, Offset(size.width - 34 * density, 34 * density))
                    shape("M0-75H150V75H0Z", Color(0xFFFFC629), -50f, 250f, degrees = -20f)
                }.clickable(onClick = hero.details),
        ) {
            LookCover(book, Modifier.align(Alignment.CenterEnd).padding(end = 22.dp).width(136.dp).rotate(6f))
            Column(Modifier.padding(20.dp, 20.dp, 170.dp, 0.dp), Arrangement.spacedBy(6.dp)) {
                Text(hero.page, color = Color.White, style = MaterialTheme.typography.labelLarge)
                Text(book.title, color = Color.White, style = lettering(26f), maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Row(
                    Modifier.align(Alignment.BottomStart).padding(18.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xFF16163A))
                        .clickable(role = Role.Button, onClick = hero.open).padding(16.dp, 14.dp, 20.dp, 14.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), Color(0xFFC9F25C))
                    Text(hero.button, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        Look.PREMIERE -> Box(Modifier.fillMaxWidth().height(500.dp).clipToBounds()) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(ink.bg)
                motif(Motif.of(book), ink, width = size.width)
            }
            if (book.coverThumbUrl != null) AsyncImage(book.coverThumbUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Color(0xA008090D), .25f to Color.Transparent, .45f to Color.Transparent, .72f to Color(0xE608090D), 1f to Color(0xFF08090D)),
                ),
            )
            LookHeader(look.greeting("", 0), size = 22f)
            Column(Modifier.align(Alignment.BottomCenter).padding(24.dp, 0.dp, 24.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Text(if (hero.place != null) "Continue with" else "Tonight’s feature", color = Color(0xFFFFB938), style = MaterialTheme.typography.labelLarge)
                Text(book.title, style = lettering(36f), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(hero.page, color = look.style.onCardMuted)
                Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                    LookButton("Read", hero.open, icon = Icons.Filled.PlayArrow, compact = true)
                    LookButton("Details", hero.details, loud = false, compact = true)
                }
            }
        }
        Look.COMIC -> Box(
            Modifier.padding(12.dp, 10.dp, 12.dp, 4.dp).fillMaxWidth().height(300.dp).background(Color(0xFFFF5A4E)).clipToBounds()
                .drawBehind {
                    sunburst(center, Color(0xFFFFA63D))
                    halftone(black.copy(alpha = .13f))
                }.border(4.dp, black).clickable(onClick = hero.details),
        ) {
            LookCover(book, Modifier.padding(24.dp, 28.dp).width(160.dp).rotate(-4f))
            Burst(
                hero.place?.let { "Page\n${it.page}!" } ?: "New!", Color(0xFFFFE03A), 124,
                Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 10.dp).rotate(10f),
            )
            LookButton(hero.button, hero.open, Modifier.align(Alignment.BottomEnd).padding(18.dp).rotate(-2f))
        }
        Look.STORY -> Box(Modifier.padding(20.dp, 40.dp, 20.dp, 44.dp).fillMaxWidth()) {
            LookCard(Modifier.fillMaxWidth(), onClick = hero.details) {
                Column(Modifier.padding(172.dp, 20.dp, 16.dp, 22.dp).heightIn(min = 160.dp), Arrangement.spacedBy(10.dp)) {
                    Text(book.title, style = lettering(23f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(hero.page, color = mutedOnCard())
                    hero.part?.let { LookProgress(it) }
                    LookButton(hero.button, hero.open, Modifier.fillMaxWidth(), compact = true)
                }
            }
            LookCover(book, Modifier.offset(16.dp, (-22).dp).width(140.dp).rotate(-4f))
        }
        Look.AURORA -> LookCard(Modifier.padding(20.dp, 14.dp).fillMaxWidth(), onClick = hero.details) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                LookCover(book, Modifier.width(164.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Text(book.title, style = lettering(20f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(hero.page, color = mutedOnCard())
                    }
                    Box(
                        Modifier.size(58.dp).clip(CircleShape).background(Color.White)
                            .clickable(role = Role.Button, onClick = hero.open).semantics { contentDescription = hero.button },
                        Alignment.Center,
                    ) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(30.dp), Color(0xFF3A1BB0)) }
                }
            }
        }
        Look.COVER -> Column {
            val art = CoverInk(Color(0xFFF4C430), Color(0xFFE5231B), Color(0xFF111111), Color.White, Color(0xFF111111))
            Column(Modifier.padding(horizontal = 20.dp)) {
                Box(Modifier.fillMaxWidth().height(2.dp).background(black))
                Text(
                    if (hero.place != null) "You’re on page ${hero.place.page}. What happens next?" else "Your first read of the season.",
                    Modifier.padding(vertical = 10.dp), black, style = lettering(17f).copy(fontFamily = PlayfairItalic, fontWeight = FontWeight(800)),
                )
            }
            Box(Modifier.fillMaxWidth().height(280.dp).clipToBounds().clickable(onClick = hero.details)) {
                Canvas(Modifier.fillMaxSize()) { motif(Motif.of(book), art, width = size.height * 200f / 204f) }
                if (book.coverThumbUrl != null) LookCover(book, Modifier.align(Alignment.CenterEnd).padding(end = 24.dp).width(180.dp).rotate(4f))
            }
            Column(Modifier.fillMaxWidth().background(Color.White).padding(20.dp, 22.dp, 20.dp, 6.dp), Arrangement.spacedBy(18.dp)) {
                Text(book.title, style = lettering(43f).copy(lineHeight = lettering(43f).fontSize * .98f), maxLines = 4, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Text(
                        if (book.authors.isEmpty()) "" else "by ${book.authorLine}", Modifier.weight(1f),
                        fontFamily = PlayfairItalic, style = MaterialTheme.typography.bodyLarge, maxLines = 2,
                    )
                    LookButton(hero.button, hero.open, compact = true)
                }
            }
        }
        Look.SCRAPBOOK -> Box(Modifier.padding(24.dp, 22.dp, 14.dp, 8.dp).fillMaxWidth().height(280.dp)) {
            LookCover(book, Modifier.width(184.dp).rotate(-5f).clickable(onClick = hero.details))
            Tape(Color(0xFFFF8FA3), -9f, Modifier.offset(44.dp, (-14).dp))
            val note = hero.place?.let { p ->
                val left = p.total - p.page
                "You got to page ${p.page}. " + if (hero.part!! > .5f) "Only $left to go!" else "Good going!"
            } ?: "Try this one first!"
            Text(
                note,
                Modifier.align(Alignment.TopEnd).padding(top = 26.dp).width(134.dp).rotate(5f).shadow(5.dp).background(Color(0xFFFFF3A3)).padding(14.dp),
                black, style = lettering(17f),
            )
            LookButton(hero.button, hero.open, Modifier.align(Alignment.BottomEnd).padding(bottom = 34.dp).rotate(-2f), compact = true)
            Sticker(Color(0xFFFFD166), 46.dp, Modifier.align(Alignment.TopStart).offset(x = 158.dp, y = 6.dp))
        }
        Look.ARCADE -> LookCard(Modifier.padding(16.dp, 4.dp).fillMaxWidth(), index = 3, onClick = hero.details) {
            Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
                LookCover(book, Modifier.width(146.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                    Text("Main quest", color = Color(0xFF22E6FF), style = lettering(15f).copy(shadow = null))
                    Text(book.title, style = lettering(22f).copy(shadow = null), maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Text(hero.page, color = mutedOnCard())
                    hero.part?.let { LookProgress(it) }
                    LookButton(hero.button, hero.open, Modifier.fillMaxWidth().padding(top = 6.dp), compact = true)
                }
            }
        }
        Look.STACKS -> Column {
            Row(Modifier.padding(26.dp, 8.dp, 20.dp, 0.dp), Arrangement.spacedBy(20.dp)) {
                LookCover(book, Modifier.width(176.dp).onShelf().clickable(onClick = hero.details))
                Column(Modifier.weight(1f).padding(top = 18.dp), Arrangement.spacedBy(12.dp)) {
                    Text(book.title, style = lettering(24f), maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Text(hero.page, color = Color(0xFFFFE0B3))
                    hero.part?.let { LookProgress(it) }
                    LookButton(hero.button, hero.open, Modifier.fillMaxWidth(), compact = true)
                }
            }
            Plank()
        }
        Look.PAPER -> Box(Modifier.fillMaxWidth().padding(40.dp, 26.dp, 40.dp, 26.dp), Alignment.TopCenter) {
            LookCard(Modifier.fillMaxWidth(), onClick = hero.details) {
                Column(Modifier.fillMaxWidth().padding(18.dp, 224.dp, 18.dp, 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    Text(book.title, style = lettering(23f), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    LookButton(hero.place?.let { "On to page ${(it.page + 1).coerceAtMost(it.total)}" } ?: hero.button, hero.open, compact = true)
                }
            }
            LookCover(book, Modifier.offset(y = (-18).dp).width(164.dp).rotate(-3f))
        }
        Look.ANDROID14 -> Unit
    }
}

/** Turned slightly, as a book standing on a shelf. */
fun Modifier.onShelf() = graphicsLayer {
    rotationY = 14f
    cameraDistance = 14f * density
}

@Composable
fun Burst(text: String, color: Color, size: Int, modifier: Modifier = Modifier) = Box(modifier.size(size.dp), Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
        val path = burstPath(this.size)
        drawPath(path, color)
        drawPath(path, Color(0xFF141414), style = Stroke(3 * density))
    }
    Text(text, color = Color(0xFF141414), style = lettering(size * .17f), textAlign = TextAlign.Center)
}

/** Fifty pages a level. */
@Composable
private fun Level(pages: Int) = Row(
    Modifier.padding(20.dp, 0.dp, 20.dp, 12.dp).fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val yellow = Color(0xFFFFF34D)
    Text("Level ${pages / 50 + 1}", color = yellow, style = lettering(16f).copy(shadow = null))
    Canvas(Modifier.weight(1f).height(16.dp).border(2.dp, yellow, RoundedCornerShape(8.dp)).padding(4.dp)) {
        val part = (pages % 50) / 50f
        drawRoundRect(yellow, size = Size(size.width * part.coerceAtLeast(.04f), size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
    }
}

@Composable
private fun SentCard(item: InboxItem, book: Book?, index: Int, modifier: Modifier, onClick: () -> Unit) =
    LookCard(modifier, index, onClick) {
        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            if (book != null) LookCover(book, Modifier.width(if (LocalLook.current == Look.STORY) 52.dp else 60.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                SentText(item)
            }
            if (!item.isRead) Box(
                Modifier.size(12.dp).clip(CircleShape).background(unreadDot()).semantics { contentDescription = "Unread" },
            )
        }
    }

@Composable
fun unreadDot() = when (LocalLook.current) {
    Look.AURORA -> Color(0xFFFFD28B)
    Look.STACKS -> Color(0xFFB83722)
    Look.ARCADE -> Color(0xFFFFF34D)
    else -> MaterialTheme.colorScheme.secondary
}

@Composable
fun SentText(item: InboxItem) {
    Text(item.bookTitle ?: item.title, style = lettering(18f).copy(shadow = null), maxLines = 2, overflow = TextOverflow.Ellipsis)
    val line = listOfNotNull(item.senderName?.let { "From $it" }, parseInstant(item.createdAt)?.let(::relative)).joinToString(" · ")
    if (line.isNotEmpty()) Text(line, color = mutedOnCard(), style = MaterialTheme.typography.bodySmall)
    item.body?.takeIf { it.isNotBlank() }?.let {
        Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Covers(books: List<Book>, saved: Set<String>, onClick: (String) -> Unit) = LazyRow(
    contentPadding = PaddingValues(20.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    itemsIndexed(books, key = { _, it -> it.id }) { i, it -> LookTile(it, it.id in saved, { onClick(it.id) }, Modifier.width(126.dp), i) }
}

/** Big outlined numerals tucked behind each cover. */
@Composable
fun Numbered(books: List<Book>, onBook: (String) -> Unit) = LazyRow(
    contentPadding = PaddingValues(20.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    itemsIndexed(books, key = { _, it -> it.id }) { i, book ->
        Box(Modifier.height(172.dp)) {
            Text(
                "${i + 1}", Modifier.align(Alignment.BottomStart).offset(y = 18.dp), Color(0xFF8A90A6),
                style = lettering(124f).copy(drawStyle = Stroke(6f)),
            )
            LookTile(book, false, { onBook(book.id) }, Modifier.padding(start = 52.dp).width(120.dp))
        }
    }
}

/** A row of spines standing on a plank. */
@Composable
fun ShelfOfBooks(books: List<Book>, onBook: (String) -> Unit) = Column {
    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        items(books, key = { it.id }) {
            val n = Math.floorMod(it.id.hashCode(), 7)
            Spine(it, (48 + n % 3 * 4).dp, (158 + n * 5).dp, { onBook(it.id) })
        }
    }
    Plank()
}

@Composable
private fun Subjects(shelves: List<Shelf>, onShelf: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    shelves.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { SubjectTile(it, Modifier.weight(1f)) { onShelf(it.id) } }
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
    }
}

@Composable
fun SubjectTile(shelf: Shelf, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    val motif = Motif.of(shelf.name)
    // Neighbouring subjects should differ, so colour goes by picture rather than by chance.
    val ink = look.style.covers[motif.ordinal % look.style.covers.size].let { if (look == Look.AURORA) CoverInk(Color.Transparent, it.a, it.b, it.c, Color.White) else it }
    val shape = RoundedCornerShape(if (look == Look.COMIC) 0.dp else look.style.corner)
    Box(
        modifier.aspectRatio(1.36f).clip(shape).background(if (look == Look.AURORA) look.style.card else ink.bg)
            .then(
                when (look) {
                    Look.COMIC -> Modifier.drawBehind { halftone(Color.Black.copy(alpha = .12f)) }.border(4.dp, Color(0xFF141414))
                    Look.ARCADE -> Modifier.border(2.dp, ink.a, shape)
                    Look.AURORA -> Modifier.border(1.dp, Color.White.copy(alpha = .4f), shape)
                    else -> Modifier
                },
            ).clickable(role = Role.Button, onClick = onClick),
    ) {
        Canvas(Modifier.align(Alignment.TopEnd).padding(10.dp).size(76.dp)) { motif(motif, ink, look.style.coverStroke * 1.3f) }
        Text(
            shelf.name, Modifier.align(Alignment.BottomStart).padding(14.dp, 10.dp), ink.ink,
            style = lettering(21f).copy(shadow = null), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}
