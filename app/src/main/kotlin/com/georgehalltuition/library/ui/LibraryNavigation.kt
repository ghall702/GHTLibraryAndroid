package com.georgehalltuition.library.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.CatalogueSearch
import com.georgehalltuition.library.core.InboxItem
import com.georgehalltuition.library.core.LibraryException
import com.georgehalltuition.library.core.userMessage
import com.georgehalltuition.library.data.UserLibrary
import com.georgehalltuition.library.reader.ReaderActivity
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LibraryNavigation(library: UserLibrary, online: Boolean, onSignOut: () -> Unit) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val me by library.me.collectAsStateWithLifecycle()
    val books by library.books.collectAsStateWithLifecycle()
    val inbox by library.inbox.collectAsStateWithLifecycle()
    val offline by library.offline.collectAsStateWithLifecycle()
    val progress by library.progress.collectAsStateWithLifecycle()
    val saved = remember(offline) { offline.map { it.bookId }.toSet() }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(library) { library.vault.messages.collect { snackbar.showSnackbar(it) } }

    fun openTab(tab: Tab) = nav.navigate(tab.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    fun read(id: String) = ReaderActivity.open(context, id)
    fun openItem(item: InboxItem) {
        if (!item.isRead) library.markRead(item)
        (item.bookId ?: item.slug)?.let(::read)
    }

    val tab = Tab.entries.firstOrNull { it.route == route }
    val title = when {
        tab == Tab.HOME || route == null -> "George Hall Library"
        tab != null -> tab.label
        route == ACCOUNT -> "Account"
        else -> ""
    }
    AppFrame(
        title, tab, inbox.unread, me.canSendBooks,
        onTab = ::openTab, onBack = { nav.popBackStack() },
        onSend = { nav.navigate("send") }, onAccount = { nav.navigate(ACCOUNT) }, snackbar = snackbar,
        bare = route == SEND,
    ) { inner ->
        NavHost(nav, Tab.HOME.route, Modifier.padding(inner)) {
            composable(Tab.HOME.route) {
                HomeScreen(
                    me, books, progress, inbox, saved, online,
                    onRead = ::read, onBook = { nav.navigate("book/$it") }, onInboxItem = ::openItem,
                    onLibrary = { openTab(Tab.LIBRARY) }, onInbox = { openTab(Tab.INBOX) },
                )
            }
            composable(Tab.LIBRARY.route) {
                LibraryRoute(library, saved) { nav.navigate("book/$it") }
            }
            composable(Tab.INBOX.route) {
                InboxScreen(inbox, ::openItem) { library.markRead(null) }
            }
            composable(Tab.DOWNLOADS.route) {
                var renewing by remember { mutableStateOf(false) }
                DownloadsScreen(
                    offline, online, renewing, ::read,
                    onRemove = { id -> library.scope.launch { library.vault.remove(id) } },
                    onRenewAll = {
                        renewing = true
                        scope.launch {
                            library.scope.launch { library.vault.renewAll(force = true) }.join()
                            renewing = false
                        }
                    },
                )
            }
            composable(ACCOUNT) { AccountScreen(me, offline, onSignOut) }
            composable(BOOK) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                BookRoute(library, id, onRead = { read(id) }, onSend = { nav.navigate("send?book=$id") })
            }
            composable(
                SEND, listOf(navArgument("book") { type = NavType.StringType; nullable = true }),
            ) { entry ->
                SendBookRoute(library, entry.arguments?.getString("book")) { nav.popBackStack() }
            }
        }
    }
}

private const val ACCOUNT = "account"
private const val BOOK = "book/{id}"
private const val SEND = "send?book={book}"

@Composable
private fun LibraryRoute(library: UserLibrary, saved: Set<String>, onBook: (String) -> Unit) {
    val all by library.books.collectAsStateWithLifecycle()
    val shelves by library.shelves.collectAsStateWithLifecycle()
    val syncing by library.syncing.collectAsStateWithLifecycle()
    val syncError by library.syncError.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var shelf by rememberSaveable { mutableStateOf<String?>(null) }

    // The whole catalogue is on the device, so what's typed is matched here at once. The library's
    // own search then adds anything it knows about that a local match would miss.
    val shown by produceState<List<Book>?>(null, all, query, shelf) {
        val catalogue = all ?: return@produceState
        if (query.isNotEmpty() && value != null) delay(180)
        val local = withContext(Dispatchers.Default) { CatalogueSearch.filter(catalogue, query, shelf) }
        value = local
        if (query.trim().length < 2) return@produceState
        try {
            delay(220)
            val known = local.map { it.id }.toSet()
            val more = library.api.books(q = query.trim(), shelfId = shelf).books.filter { it.id !in known }
            if (more.isNotEmpty()) value = local + more
        } catch (_: IOException) {
        } catch (_: LibraryException) {
        }
    }
    LibraryScreen(shown, shelves, query, shelf, saved, syncing, syncError, { query = it }, { shelf = it }, onBook)
}

@Composable
private fun BookRoute(library: UserLibrary, id: String, onRead: () -> Unit, onSend: () -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }
    val book by produceState<Book?>(null, id) {
        try {
            value = library.book(id)
        } catch (e: IOException) {
            error = e.userMessage()
        } catch (e: LibraryException) {
            error = e.userMessage()
        }
    }
    val cover by produceState<ImageBitmap?>(null, id) {
        value = library.fullCover(id)?.let { bytes ->
            withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
    }
    val me by library.me.collectAsStateWithLifecycle()
    val offline by library.offline.collectAsStateWithLifecycle()
    val downloads by library.vault.progress.collectAsStateWithLifecycle()
    val progress by library.progress.collectAsStateWithLifecycle()

    val current = book
    when {
        current != null -> BookScreen(
            current, cover, offline.firstOrNull { it.bookId == current.id }, downloads[current.id],
            canRead = me.canOpenBooksInApp, canSend = me.canSendBooks,
            started = progress.any { it.bookId == current.id },
            onRead = onRead, onKeep = { library.vault.keep(current) },
            onRemove = { library.scope.launch { library.vault.remove(current.id) } }, onSend = onSend,
        )
        error != null -> EmptyMessage(Icons.Outlined.ErrorOutline, "This book couldn’t be opened", error!!)
        else -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    }
}
