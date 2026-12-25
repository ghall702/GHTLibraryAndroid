package com.georgehalltuition.library.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.ErrorOutline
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.data.OfflineRow
import java.time.Instant

@Composable
fun LookBookScreen(
    book: Book, fullCover: ImageBitmap?, offline: OfflineRow?, download: Float?, canRead: Boolean, canSend: Boolean, started: Boolean,
    onRead: () -> Unit, onKeep: () -> Unit, onRemove: () -> Unit, onSend: () -> Unit,
) {
    val look = LocalLook.current
    val s = look.style
    val ink = look.inkFor(book.id)
    // The night sky, the shelf and so on need light icons over them even where the page is light.
    StatusIcons(look in setOf(Look.COMIC, Look.SCRAPBOOK), s.lightPage)
    val sheet = look in setOf(Look.PLAYGROUND, Look.STORY, Look.AURORA, Look.STACKS)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(
            Modifier.fillMaxWidth().height(if (look == Look.STACKS) 396.dp else 420.dp).clipToBounds()
                .then(if (look == Look.COMIC) Modifier.statusBarsPadding().padding(12.dp, 6.dp).background(ink.bg).clipToBounds() else Modifier)
                .drawBehind { bookScene(look, ink, book) }
                .then(if (look == Look.COMIC) Modifier.border(4.dp, Color(0xFF141414)) else Modifier),
        ) {
            BookOnStage(look, book, fullCover)
        }
        val body: @Composable () -> Unit = {
            Column(
                Modifier.padding(22.dp, if (sheet) 26.dp else 18.dp, 22.dp, 32.dp), Arrangement.spacedBy(14.dp),
                if (look == Look.ARCADE || look == Look.PREMIERE) Alignment.CenterHorizontally else Alignment.Start,
            ) { BookDetails(look, book, offline, download, canRead, canSend, started, onRead, onKeep, onRemove, onSend) }
        }
        Centred {
            when (look) {
                Look.PLAYGROUND, Look.STORY -> Box(
                    Modifier.fillMaxWidth().offset(y = (-34).dp).clip(RoundedCornerShape(36.dp, 36.dp, 0.dp, 0.dp)).background(Color.White),
                ) { CompositionLocalProvider(LocalContentColor provides s.onCard, content = body) }
                Look.AURORA, Look.STACKS -> LookCard(Modifier.fillMaxWidth().padding(14.dp, 4.dp, 14.dp, 28.dp)) { body() }
                else -> body()
            }
        }
    }
}

private fun DrawScope.bookScene(look: Look, ink: CoverInk, book: Book) {
    val w = size.width / density
    val h = size.height / density
    when (look) {
        Look.PLAYGROUND -> {
            drawRect(Color(0xFFD9401F))
            drawCircle(Color(0xFFFFC629), 124 * density, Offset(24 * density, 150 * density))
            shape("M-120-120H120V120H-120Z", Color(0xFF2B4BFF), w - 30f, 330f, degrees = 18f)
        }
        Look.PREMIERE -> {
            glow(ink.a.copy(alpha = .75f), Offset(size.width / 2, size.height * .42f), size.width * .8f)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF08090D)), size.height * .6f, size.height))
        }
        Look.COMIC -> {
            sunburst(center, Color.White.copy(alpha = .5f))
            halftone(Color.Black.copy(alpha = .12f))
        }
        Look.STORY -> {
            drawRect(Color(0xFF3B3F8F))
            repeat(40) {
                drawCircle(Color.White.copy(alpha = .8f), (1 + it % 3) * density * .8f, Offset((it * 97 % 360) / 360f * size.width, (it * 53 % 300) * density))
            }
            drawCircle(Color(0xFFFFE9A8), 44 * density, Offset(size.width * .84f, 116 * density))
            shape("M0 60Q100-10 200 50T360 20V400H0Z", Color(0xFF565BC0), 0f, h - 150f, w / 360f)
            tree(w * .09f, h - 92f, .9f, Color(0xFF2F3380)); tree(w * .95f, h - 108f, 1.1f, Color(0xFF2F3380))
        }
        Look.COVER -> {
            drawRect(ink.bg)
            motif(Motif.of(book), ink, width = size.width)
        }
        Look.ARCADE -> glow(ink.a.copy(alpha = .5f), Offset(size.width / 2, size.height * .52f), size.width * .62f)
        Look.PAPER -> {
            drawRect(Color(0xFFFFF1E0))
            paperEdge(Color(0xFFF4A261), h - 24f, 26f)
            paperEdge(Color(0xFFCFE5C4), h - 130f, 40f, flip = true)
            paperEdge(Color(0xFF1B7A6E), 84f, 26f)
            leaf(34f, h - 40f, -12f, 1.5f, Color(0xFF1B7A6E)); leaf(w - 30f, h - 44f, 14f, 1.7f, Color(0xFFF25C54)); leaf(w - 78f, h - 36f, -18f, .95f, Color(0xFF30336B))
        }
        else -> Unit
    }
}

@Composable
private fun BoxScope.BookOnStage(look: Look, book: Book, full: ImageBitmap?) {
    val stage = if (look == Look.COMIC) Modifier else Modifier.statusBarsPadding()
    @Composable
    fun Book(modifier: Modifier) {
        if (full != null) Image(
            full, "Cover of ${book.title}", modifier.shadow(10.dp, RoundedCornerShape(look.style.coverCorner)).clip(RoundedCornerShape(look.style.coverCorner))
                .then(if (look in setOf(Look.STORY, Look.SCRAPBOOK, Look.PLAYGROUND)) Modifier.border(5.dp, Color.White, RoundedCornerShape(look.style.coverCorner)) else Modifier),
            contentScale = ContentScale.FillWidth,
        ) else LookCover(
            book, modifier.then(if (look == Look.PLAYGROUND) Modifier.border(5.dp, Color.White, RoundedCornerShape(18.dp)) else Modifier),
        )
    }
    when (look) {
        Look.COVER -> if (full != null || book.coverThumbUrl != null) Book(Modifier.align(Alignment.Center).then(stage).width(210.dp).rotate(3f))
        Look.STACKS -> Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            Book(Modifier.width(206.dp).onShelf())
            Plank()
        }
        Look.COMIC -> {
            Book(Modifier.align(Alignment.Center).padding(top = 10.dp).width(206.dp).rotate(-4f))
            Burst(book.pageCount?.takeIf { it > 0 }?.let { "$it\npages" } ?: book.formatLabel, Color(0xFFFF9BD2), 108, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 4.dp).rotate(8f))
        }
        Look.SCRAPBOOK -> {
            Box(Modifier.align(Alignment.Center).then(stage).padding(top = 20.dp, end = 44.dp)) {
                Book(Modifier.width(206.dp).rotate(3f))
                Tape(Color(0xFFFF8FA3), -4f, Modifier.align(Alignment.TopCenter).offset(y = (-10).dp))
                Sticker(Color(0xFFFFD166), 52.dp, Modifier.align(Alignment.BottomStart).offset((-22).dp, 14.dp))
            }
            book.pageCount?.takeIf { it > 0 }?.let {
                Text(
                    "$it pages. You’ve got this!",
                    Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 50.dp).width(100.dp).rotate(7f).shadow(5.dp).background(Color(0xFFFFF3A3)).padding(12.dp),
                    Color(0xFF2B2B3A), style = lettering(17f),
                )
            }
        }
        Look.STORY -> {
            Book(Modifier.align(Alignment.TopCenter).then(stage).padding(top = 22.dp).width(198.dp))
            Canvas(Modifier.align(Alignment.BottomEnd).padding(end = 26.dp, bottom = 40.dp).size(76.dp, 88.dp)) { owl() }
        }
        else -> Book(
            Modifier.align(Alignment.TopCenter).then(stage).padding(top = 28.dp).width(if (look == Look.PLAYGROUND) 196.dp else 212.dp)
                .rotate(if (look == Look.PLAYGROUND) -5f else if (look == Look.PAPER) 2f else 0f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetails(
    look: Look, book: Book, offline: OfflineRow?, download: Float?, canRead: Boolean, canSend: Boolean, started: Boolean,
    onRead: () -> Unit, onKeep: () -> Unit, onRemove: () -> Unit, onSend: () -> Unit,
) {
    val centred = look == Look.ARCADE || look == Look.PREMIERE
    val align = if (centred) TextAlign.Center else TextAlign.Start
    val onCard = look in setOf(Look.PLAYGROUND, Look.STORY, Look.AURORA, Look.STACKS)
    val muted = if (onCard) look.style.onCardMuted else MaterialTheme.colorScheme.onSurfaceVariant
    LookTitle(book.title, if (look == Look.COVER) 46f else 34f)
    if (book.authors.isNotEmpty()) Text("by ${book.authorLine}", color = muted, textAlign = align)

    val tags = listOfNotNull(book.pageCount?.takeIf { it > 0 }?.let { "$it pages" }, book.formatLabel, book.shelves.firstOrNull()?.name)
    val tints = when (look) {
        Look.PLAYGROUND -> listOf(0xFFC9F25C, 0xFFFFD9EA, 0xFFDDE2FF)
        Look.STORY -> listOf(0xFFFFD36E, 0xFFFFDCE7, 0xFFD6F2E7)
        Look.SCRAPBOOK -> listOf(0xFFFFD166, 0xFFB5E48C, 0xFFCDB4FF)
        Look.COMIC -> listOf(0xFFFFE03A, 0xFF5CE1A0, 0xFF4CC9FF)
        Look.PAPER -> listOf(0xFFFFDDB8, 0xFFDCECD3, 0xFFF9D0D8)
        Look.COVER -> listOf(0xFFF4C430, 0xFFF2B8C6, 0xFFBFD7EA)
        Look.STACKS -> listOf(0xFFF3DDB0)
        else -> null
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shape = RoundedCornerShape(if (look in setOf(Look.COMIC, Look.COVER, Look.SCRAPBOOK)) 0.dp else 18.dp)
        tags.forEachIndexed { i, tag ->
            val fill = tints?.let { Color(it[i % it.size]) } ?: Color.White.copy(alpha = .13f)
            Text(
                tag, Modifier.clip(shape).background(fill).then(if (look == Look.COMIC) Modifier.border(2.dp, Color(0xFF141414)) else Modifier).padding(14.dp, 8.dp),
                if (tints != null) look.style.onCard else Color.White, style = MaterialTheme.typography.labelLarge,
            )
        }
    }

    if (canRead) {
        LookButton(if (started) look.style.carryOn else look.style.start, onRead, Modifier.fillMaxWidth())
    } else {
        Banner(Icons.Outlined.ErrorOutline, "Your account can’t open books in the app.")
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(12.dp)) {
        if (canRead && download == null) {
            if (offline == null) LookButton("Keep offline", onKeep, Modifier.weight(1f), false, Icons.Outlined.DownloadForOffline, true)
            else LookButton(if (canSend) "Remove" else "Remove from device", onRemove, Modifier.weight(1f), false, Icons.Outlined.DeleteOutline, true)
        }
        if (canSend) LookButton("Send book", onSend, Modifier.weight(1f), false, Icons.AutoMirrored.Outlined.Send, true)
    }
    if (download != null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LookProgress(download)
        Text("Saving to this device…", color = muted)
    } else if (offline != null) Text(
        "Kept offline until ${date(Instant.ofEpochMilli(offline.keepUntil))} · ${fileSize(offline.sizeBytes)}",
        color = muted, style = MaterialTheme.typography.bodySmall, textAlign = align,
    )
    book.summary?.takeIf { it.isNotBlank() }?.let { text ->
        if (look == Look.COMIC) LookCard(Modifier.fillMaxWidth()) { Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
        else Text(text, Modifier.widthIn(max = 640.dp), style = MaterialTheme.typography.bodyLarge, textAlign = align)
    }
    val line = remember(look) { if (look.style.lightPage || look == Look.STACKS) Color.Black.copy(alpha = .14f) else Color.White.copy(alpha = .2f) }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(line))
    BookFacts(book, muted)
}
