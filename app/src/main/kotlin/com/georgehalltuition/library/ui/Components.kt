package com.georgehalltuition.library.ui

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.InboxItem
import com.georgehalltuition.library.core.parseInstant
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val coverTones = listOf(
    Color(0xFF122952), Color(0xFF5A2A35), Color(0xFF1F4D43), Color(0xFF4A3A66),
    Color(0xFF6A4420), Color(0xFF23506E), Color(0xFF3F4A2A),
)

/** The public thumbnail, or a cloth-bound placeholder with the title on it. */
@Composable
fun BookCover(book: Book, modifier: Modifier = Modifier) {
    if (LocalLook.current != Look.ANDROID14) return LookCover(book, modifier)
    var loaded by remember(book.coverThumbUrl) { mutableStateOf(false) }
    val tone = coverTones[Math.floorMod(book.id.hashCode(), coverTones.size)]
    BoxWithConstraints(
        modifier.aspectRatio(.72f).shadow(3.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp))
            .background(tone).semantics { contentDescription = "Cover of ${book.title}" },
    ) {
        if (!loaded) {
            Box(
                Modifier.fillMaxHeight().width(10.dp).background(
                    Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .28f), Color.Transparent)),
                ),
            )
            // Too small to read: leave the cloth plain, with just the gold line.
            if (maxWidth < 90.dp) {
                Box(Modifier.align(Alignment.Center).size(18.dp, 2.dp).background(Gold))
            } else Column(
                Modifier.fillMaxSize().padding(14.dp, 14.dp, 8.dp, 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    book.title, color = Cream, fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp, lineHeight = 18.sp, maxLines = 5, overflow = TextOverflow.Ellipsis,
                )
                Column {
                    Box(Modifier.width(28.dp).padding(bottom = 6.dp).background(Gold).size(28.dp, 2.dp))
                    Text(
                        book.authorLine, color = Cream, fontSize = 10.sp, lineHeight = 13.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (book.coverThumbUrl?.startsWith("https://") == true) {
            AsyncImage(
                book.coverThumbUrl, null, Modifier.fillMaxSize(),
                onSuccess = { loaded = true }, contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
fun BookTile(book: Book, saved: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(4.dp)) {
        Box {
            BookCover(book, Modifier.fillMaxWidth())
            if (saved) SavedBadge(Modifier.align(Alignment.BottomEnd).padding(6.dp))
        }
        Text(
            book.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (book.authors.isNotEmpty()) {
            Text(
                book.authorLine, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SavedBadge(modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = Gold, contentColor = Navy) {
        Icon(Icons.Filled.DownloadDone, "Kept offline", Modifier.padding(4.dp).size(14.dp))
    }
}

@Composable
fun Section(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        if (action != null) TextButton(onAction) { Text(action) }
    }
}

@Composable
fun EmptyMessage(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(40.dp, 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.secondary)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(text, textAlign = TextAlign.Center)
    }
}

@Composable
fun Banner(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun InboxRow(item: InboxItem, onClick: () -> Unit) {
    val time = parseInstant(item.createdAt)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(20.dp, 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.padding(top = 7.dp).size(9.dp).clip(CircleShape)
                .background(if (item.isRead) Color.Transparent else MaterialTheme.colorScheme.secondary)
                .semantics { if (!item.isRead) contentDescription = "Unread" },
        )
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(
                item.bookTitle ?: item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.SemiBold,
            )
            val from = item.senderName?.let { "From $it" }
            val line = listOfNotNull(from, time?.let(::relative)).joinToString(" · ")
            if (line.isNotEmpty()) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item.body?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The details recorded for a book. Blank ones are left out. */
@Composable
fun BookFacts(book: Book, muted: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val facts = listOfNotNull(
        "Format" to book.formatLabel,
        book.pageCount?.takeIf { it > 0 }?.let { "Pages" to "$it" },
        book.series?.label?.takeIf { it.isNotBlank() }?.let { "Series" to it },
        book.shelves.takeIf { it.isNotEmpty() }?.let { s -> "Shelves" to s.joinToString { it.name } },
        book.isbn?.takeIf { it.isNotBlank() }?.let { "ISBN" to it },
        parseInstant(book.createdAt)?.let { "Added" to date(it) },
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        facts.forEach { (name, value) ->
            Row {
                Text(name, Modifier.width(96.dp), color = muted)
                Text(value, Modifier.weight(1f))
            }
        }
    }
}

fun date(at: Instant): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(at)

fun relative(at: Instant): String = DateUtils.getRelativeTimeSpanString(
    at.toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
).toString()

@Composable
fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
