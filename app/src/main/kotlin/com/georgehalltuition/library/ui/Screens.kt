package com.georgehalltuition.library.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.georgehalltuition.library.BuildConfig
import com.georgehalltuition.library.R
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.Inbox
import com.georgehalltuition.library.core.InboxItem
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.core.Shelf
import com.georgehalltuition.library.data.OfflineRow
import com.georgehalltuition.library.data.ProgressRow
import com.georgehalltuition.library.data.book
import java.time.Instant
import java.time.LocalTime

// Every screen here is a plain function of its data, so it can be drawn and tested without a server.

@Composable
fun SignInScreen(notice: String?, busy: Boolean, configured: Boolean, onSignIn: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(32.dp),
        Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(112.dp).clip(RoundedCornerShape(28.dp)).background(Navy), Alignment.Center) {
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(150.dp))
        }
        Text(
            "George Hall Library", Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center,
        )
        Text(
            "Sign in with your George Hall Tuition Microsoft 365 account.",
            Modifier.widthIn(max = 380.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        val message = notice
            ?: "This copy of the app hasn’t been set up to connect to the library yet.".takeIf { !configured }
        message?.let { Banner(Icons.Outlined.ErrorOutline, it, Modifier.widthIn(max = 420.dp).padding(top = 8.dp)) }
        Button(
            onSignIn, Modifier.padding(top = 16.dp).widthIn(min = 260.dp),
            enabled = !busy && configured, contentPadding = PaddingValues(24.dp, 14.dp),
        ) {
            if (busy) CircularProgressIndicator(Modifier.padding(end = 12.dp).size(18.dp), strokeWidth = 2.dp)
            Text(if (busy) "Signing in…" else "Sign in with Microsoft")
        }
        Text(
            "You’ll sign in on the library website, then tap Connect.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun BlockedScreen(message: String, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        EmptyMessage(Icons.Outlined.ErrorOutline, "This app can’t connect", message)
        OutlinedButton(onBack) { Text("Back to sign-in") }
    }
}

@Composable
fun HomeScreen(
    me: Me,
    books: List<Book>?,
    progress: List<ProgressRow>,
    inbox: Inbox,
    saved: Set<String>,
    online: Boolean,
    onRead: (String) -> Unit,
    onBook: (String) -> Unit,
    onInboxItem: (InboxItem) -> Unit,
    onLibrary: () -> Unit,
    onInbox: () -> Unit,
    hour: Int = LocalTime.now().hour,
) {
    val byId = remember(books) { books.orEmpty().associateBy { it.id } }
    val reading = remember(byId, progress) { progress.mapNotNull { p -> byId[p.bookId]?.let { it to p } }.take(12) }
    val newest = remember(books) { books.orEmpty().sortedByDescending { it.createdInstant }.take(12) }
    val sent = inbox.items.take(3)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            val part = if (hour < 12) "Good morning" else if (hour < 18) "Good afternoon" else "Good evening"
            Text(
                if (me.firstName.isEmpty()) part else "$part, ${me.firstName}",
                Modifier.padding(20.dp, 20.dp, 20.dp, 4.dp), style = MaterialTheme.typography.headlineLarge,
            )
            if (!online) {
                Banner(
                    Icons.Outlined.CloudOff, "You’re offline. Books kept on this device are still here to read.",
                    Modifier.padding(20.dp, 12.dp, 20.dp, 0.dp),
                )
            }
        }
        if (reading.isNotEmpty()) {
            item {
                Section("Continue reading")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(reading, key = { it.first.id }) { (book, p) ->
                        Column(Modifier.width(132.dp)) {
                            BookTile(book, book.id in saved, { onRead(book.id) })
                            LinearProgressIndicator(
                                { p.page.toFloat() / p.total.coerceAtLeast(1) },
                                Modifier.fillMaxWidth().padding(4.dp, 8.dp, 4.dp, 0.dp),
                                color = MaterialTheme.colorScheme.secondary, drawStopIndicator = {},
                            )
                        }
                    }
                }
            }
        }
        item {
            Section("Sent to you", "See all", onInbox)
            if (sent.isEmpty()) {
                Text(
                    "When someone sends you a book, it will appear here.",
                    Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(sent, key = { it.id }) { InboxRow(it) { onInboxItem(it) } }
        item {
            Section("New in the library", "Browse all", onLibrary)
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(newest, key = { it.id }) { BookTile(it, it.id in saved, { onBook(it.id) }, Modifier.width(132.dp)) }
            }
        }
    }
}

@Composable
fun LibraryScreen(
    /** Already filtered by [query] and [shelfId]; null while the first copy is loading. */
    books: List<Book>?,
    shelves: List<Shelf>,
    query: String,
    shelfId: String?,
    saved: Set<String>,
    syncing: Boolean,
    syncError: String?,
    onQuery: (String) -> Unit,
    onShelf: (String?) -> Unit,
    onBook: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            query, onQuery, Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 4.dp),
            placeholder = { Text("Title, author, series or ISBN") }, singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Filled.Close, "Clear search") }
            },
            shape = RoundedCornerShape(28.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(shelfId == null, { onShelf(null) }, { Text("All books") })
            shelves.sortedWith(compareBy({ it.sortOrder }, { it.name })).forEach {
                FilterChip(shelfId == it.id, { onShelf(if (shelfId == it.id) null else it.id) }, { Text(it.name) })
            }
        }
        if (syncing) LinearProgressIndicator(Modifier.fillMaxWidth()) else HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        when {
            books == null || (books.isEmpty() && syncing) -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            books.isEmpty() && syncError != null && query.isEmpty() ->
                EmptyMessage(Icons.Outlined.CloudOff, "The library couldn’t be loaded", syncError)
            books.isEmpty() -> EmptyMessage(Icons.Outlined.SearchOff, "No books found", "Try a different word or shelf.")
            else -> LazyVerticalGrid(
                GridCells.Adaptive(132.dp), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 32.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(books, key = { it.id }) { BookTile(it, it.id in saved, { onBook(it.id) }) }
            }
        }
    }
}

@Composable
fun BookScreen(
    book: Book,
    fullCover: ImageBitmap?,
    offline: OfflineRow?,
    /** Null when nothing is downloading. */
    download: Float?,
    canRead: Boolean,
    canSend: Boolean,
    started: Boolean,
    onRead: () -> Unit,
    onKeep: () -> Unit,
    onRemove: () -> Unit,
    onSend: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp, 12.dp, 24.dp, 40.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
    ) {
        if (fullCover != null) {
            Image(
                fullCover, "Cover of ${book.title}", Modifier.widthIn(max = 200.dp).clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.FillWidth,
            )
        } else {
            BookCover(book, Modifier.width(190.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(book.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            if (book.authors.isNotEmpty()) {
                Text(book.authorLine, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(book.formatLabel, Modifier.padding(10.dp, 3.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        if (canRead) {
            Button(onRead, Modifier.fillMaxWidth().widthIn(max = 420.dp), contentPadding = PaddingValues(14.dp)) {
                Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.padding(end = 10.dp))
                Text(if (started) "Continue reading" else "Read now")
            }
            when {
                download != null -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    if (download > 0f) LinearProgressIndicator({ download }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Saving to this device…", style = MaterialTheme.typography.bodySmall)
                }
                offline == null -> OutlinedButton(onKeep, Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.DownloadForOffline, null, Modifier.padding(end = 10.dp))
                    Text("Keep offline")
                }
                else -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    OutlinedButton(onRemove, Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.DeleteOutline, null, Modifier.padding(end = 10.dp))
                        Text("Remove from this device")
                    }
                    Text(
                        "Kept offline until ${date(Instant.ofEpochMilli(offline.keepUntil))} · " +
                            "${fileSize(offline.sizeBytes)} of encrypted storage",
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Banner(Icons.Outlined.ErrorOutline, "Your account can’t open books in the app.")
        }
        if (canSend) {
            OutlinedButton(onSend, Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.padding(end = 10.dp))
                Text("Send book")
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(20.dp)) {
            book.summary?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BookFacts(book)
        }
    }
}

@Composable
fun InboxScreen(inbox: Inbox, onItem: (InboxItem) -> Unit, onReadAll: () -> Unit) {
    if (inbox.items.isEmpty()) {
        EmptyMessage(Icons.Outlined.Inbox, "Nothing here yet", "Books people send you will arrive here.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(20.dp, 8.dp, 8.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (inbox.unread == 0) "All read" else "${inbox.unread} unread", Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onReadAll, enabled = inbox.unread > 0) { Text("Mark all read") }
            }
        }
        items(inbox.items, key = { it.id }) {
            InboxRow(it) { onItem(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
fun DownloadsScreen(
    rows: List<OfflineRow>,
    online: Boolean,
    renewing: Boolean,
    onRead: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRenewAll: () -> Unit,
) {
    if (rows.isEmpty()) {
        EmptyMessage(
            Icons.Outlined.DownloadForOffline, "No books on this device",
            "Open a book and choose Keep offline to read it without a connection.",
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp, 8.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (rows.size == 1) "1 book" else "${rows.size} books", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${fileSize(rows.sumOf { it.sizeBytes })} of encrypted storage",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onRenewAll, enabled = online && !renewing) { Text(if (renewing) "Renewing…" else "Renew all") }
            }
        }
        items(rows.sortedBy { it.book().title.lowercase() }, key = { it.bookId }) { row ->
            val book = remember(row.bookJson) { row.book() }
            Row(
                Modifier.fillMaxWidth().clickable { onRead(row.bookId) }.padding(20.dp, 10.dp, 8.dp, 10.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                BookCover(book, Modifier.width(56.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Until ${date(Instant.ofEpochMilli(row.keepUntil))} · ${fileSize(row.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton({ onRemove(row.bookId) }) { Icon(Icons.Outlined.DeleteOutline, "Remove ${book.title}") }
            }
        }
        item {
            Text(
                "Books renew for another 30 days whenever you’re online.",
                Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun AccountScreen(me: Me, saved: List<OfflineRow>, onSignOut: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(4.dp)) {
                Text(me.displayName, style = MaterialTheme.typography.titleLarge)
                Text(me.email)
                if (me.role.isNotBlank()) {
                    Text(
                        me.role.replace('_', ' ').replaceFirstChar { it.uppercase() },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        ListItem(
            { Text("Books on this device") },
            supportingContent = { Text("${saved.size} kept offline · ${fileSize(saved.sumOf { it.sizeBytes })}") },
        )
        ListItem({ Text("App version") }, supportingContent = { Text(BuildConfig.VERSION_NAME) })
        OutlinedButton({ confirming = true }, Modifier.fillMaxWidth()) { Text("Sign out") }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Sign out?") },
            text = { Text("Books kept offline on this device will be deleted. You can save them again after signing in.") },
            confirmButton = { TextButton({ confirming = false; onSignOut() }) { Text("Sign out") } },
            dismissButton = { TextButton({ confirming = false }) { Text("Cancel") } },
        )
    }
}
