package com.georgehalltuition.library.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.georgehalltuition.library.core.Inbox
import com.georgehalltuition.library.core.InboxItem
import com.georgehalltuition.library.data.OfflineRow
import com.georgehalltuition.library.data.book
import java.time.Instant

@Composable
fun LookSignIn(notice: String?, busy: Boolean, onSignIn: () -> Unit) {
    val look = LocalLook.current
    val scheme = MaterialTheme.colorScheme
    StatusIcons(look.style.lightPage)
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            lookPage(look, Tab.HOME)
            if (look == Look.PLAYGROUND) {
                val w = size.width / density
                val h = size.height / density
                drawCircle(Color(0xFFFFC629), 150 * density, Offset(size.width, 40 * density))
                drawCircle(Color(0xFFFF7AB8), 62 * density, Offset(size.width, 40 * density))
                shape("M-110-110H110V110H-110Z", Color(0xFFC9F25C), 0f, h, degrees = 24f)
                shape("M0-90L90 70H-90Z", Color(0xFF2B4BFF), w - 30f, h - 20f, degrees = -14f)
            }
        }
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(28.dp),
                Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(300.dp, 230.dp), Alignment.Center) {
                    listOf(Motif.CELL to 1, Motif.MATHS to 0, Motif.ROCKET to 3).forEachIndexed { i, (motif, tone) ->
                        val ink = look.style.covers[tone % look.style.covers.size]
                        Canvas(
                            Modifier.offset(x = listOf(-82, 82, 0)[i].dp, y = listOf(14, 14, 0)[i].dp).size(132.dp, 185.dp)
                                .rotate(listOf(-11f, 11f, 0f)[i]).clip(RoundedCornerShape(look.style.coverCorner)).background(ink.bg),
                        ) { motif(motif, ink, look.style.coverStroke); drawRect(ink.bg, Offset(0f, size.width * 1.02f)) }
                    }
                }
                Text("George Hall Library", style = lettering(43f), textAlign = TextAlign.Center)
                Text(
                    "Sign in with your George Hall Tuition Microsoft 365 account.", Modifier.widthIn(max = 380.dp),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                )
                notice?.let { Banner(Icons.Outlined.ErrorOutline, it, Modifier.widthIn(max = 420.dp)) }
                LookButton(if (busy) "Signing in…" else "Sign in with Microsoft", onSignIn, Modifier.widthIn(min = 280.dp), enabled = !busy)
                Text("You’ll sign in on the library website, then tap Connect.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun LookInbox(inbox: Inbox, onItem: (InboxItem) -> Unit, onReadAll: () -> Unit) = LazyColumn(
    Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalTabsHeight.current + 24.dp),
) {
    item { LookHeader("Inbox") }
    if (inbox.items.isEmpty()) {
        item { EmptyMessage(Icons.Outlined.Inbox, "Nothing here yet", "Books people send you will arrive here.") }
        return@LazyColumn
    }
    item {
        Centred(Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(if (inbox.unread == 0) "All read" else "${inbox.unread} unread", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleMedium)
                if (inbox.unread > 0) LookButton("Mark all read", onReadAll, loud = false, compact = true)
            }
        }
    }
    itemsIndexed(inbox.items, key = { _, it -> it.id }) { i, item ->
        Centred(Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp)) {
            LookCard(Modifier.fillMaxWidth(), i, { onItem(item) }) {
                Row(Modifier.fillMaxWidth().padding(18.dp, 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { SentText(item) }
                    if (!item.isRead) Box(Modifier.size(12.dp).clip(CircleShape).background(unreadDot()).semantics { contentDescription = "Unread" })
                }
            }
        }
    }
}

@Composable
fun LookDownloads(
    rows: List<OfflineRow>, online: Boolean, renewing: Boolean, onRead: (String) -> Unit, onRemove: (String) -> Unit, onRenewAll: () -> Unit,
) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalTabsHeight.current + 24.dp)) {
    item { LookHeader("Downloads") }
    if (rows.isEmpty()) {
        item {
            EmptyMessage(
                Icons.Outlined.DownloadForOffline, "No books on this device",
                "Open a book and choose Keep offline to read it without a connection.",
            )
        }
        return@LazyColumn
    }
    item {
        Centred(Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.padding(start = 4.dp)) {
                    Text(if (rows.size == 1) "1 book" else "${rows.size} books", style = MaterialTheme.typography.titleMedium)
                    Text("${fileSize(rows.sumOf { it.sizeBytes })} of encrypted storage", style = MaterialTheme.typography.bodyMedium)
                }
                LookButton(if (renewing) "Renewing…" else "Renew all", onRenewAll, loud = false, compact = true, enabled = online && !renewing)
            }
        }
    }
    itemsIndexed(rows.sortedBy { it.book().title.lowercase() }, key = { _, it -> it.bookId }) { i, row ->
        val book = remember(row.bookJson) { row.book() }
        Centred(Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp)) {
            LookCard(Modifier.fillMaxWidth(), i, { onRead(row.bookId) }) {
                Row(Modifier.padding(14.dp, 14.dp, 6.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    LookCover(book, Modifier.width(66.dp))
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Text(book.title, style = lettering(18f).copy(shadow = null), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Until ${date(Instant.ofEpochMilli(row.keepUntil))} · ${fileSize(row.sizeBytes)}",
                            color = mutedOnCard(), style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton({ onRemove(row.bookId) }) { Icon(Icons.Outlined.DeleteOutline, "Remove ${book.title}") }
                }
            }
        }
    }
    item {
        Text(
            "Books renew for another 30 days whenever you’re online.", Modifier.fillMaxWidth().padding(20.dp),
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
    }
}
