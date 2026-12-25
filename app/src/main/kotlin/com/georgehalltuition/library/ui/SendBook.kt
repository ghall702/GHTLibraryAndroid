package com.georgehalltuition.library.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.CatalogueSearch
import com.georgehalltuition.library.core.LibraryException
import com.georgehalltuition.library.core.Recipient
import com.georgehalltuition.library.core.ShareRequest
import com.georgehalltuition.library.core.userMessage
import com.georgehalltuition.library.data.UserLibrary
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_PEOPLE = 50
private const val MAX_NOTE = 2000

/** With a [bookId] the book is fixed; without one, a book is chosen first. */
@Composable
fun SendBookRoute(library: UserLibrary, bookId: String?, done: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val books by library.books.collectAsStateWithLifecycle()
    val fixed by produceState<Book?>(null, bookId) {
        value = try {
            bookId?.let { library.book(it) }
        } catch (_: IOException) {
            null
        } catch (_: LibraryException) {
            null
        }
    }
    var picked by remember { mutableStateOf<Book?>(null) }
    var bookQuery by remember { mutableStateOf("") }
    var peopleQuery by remember { mutableStateOf("") }
    var people by remember { mutableStateOf(emptyList<Recipient>()) }
    var chosen by remember { mutableStateOf(emptyList<Recipient>()) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val book = if (bookId != null) fixed else picked

    LaunchedEffect(peopleQuery) {
        delay(200)
        try {
            people = library.api.recipients(peopleQuery.trim())
            error = null
        } catch (e: IOException) {
            error = e.userMessage()
        } catch (e: LibraryException) {
            error = e.userMessage()
        }
    }

    SendBookScreen(
        book = book,
        pickBook = bookId == null && picked == null,
        books = remember(books, bookQuery) { CatalogueSearch.filter(books.orEmpty(), bookQuery) },
        bookQuery = bookQuery, onBookQuery = { bookQuery = it },
        onBook = { picked = it },
        onChangeBook = if (bookId == null) ({ picked = null }) else null,
        people = people, chosen = chosen,
        peopleQuery = peopleQuery, onPeopleQuery = { peopleQuery = it },
        onPerson = { person ->
            chosen = if (chosen.any { it.id == person.id }) chosen.filter { it.id != person.id }
            else (chosen + person).take(MAX_PEOPLE)
        },
        note = note, onNote = { note = it.take(MAX_NOTE) },
        error = error, sending = sending,
        onSend = {
            val target = book ?: return@SendBookScreen
            sending = true
            error = null
            scope.launch {
                try {
                    library.api.share(ShareRequest(target.id, chosen.map { it.id }, note.trim().ifEmpty { null }))
                    val to = if (chosen.size == 1) chosen[0].displayName else "${chosen.size} people"
                    android.widget.Toast.makeText(context, "Sent to $to", android.widget.Toast.LENGTH_SHORT).show()
                    done()
                } catch (e: IOException) {
                    error = e.userMessage()
                } catch (e: LibraryException) {
                    error = e.userMessage()
                } finally {
                    sending = false
                }
            }
        },
        onClose = done,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SendBookScreen(
    book: Book?,
    pickBook: Boolean,
    books: List<Book>,
    bookQuery: String,
    onBookQuery: (String) -> Unit,
    onBook: (Book) -> Unit,
    /** Null when the book is fixed. */
    onChangeBook: (() -> Unit)?,
    people: List<Recipient>,
    chosen: List<Recipient>,
    peopleQuery: String,
    onPeopleQuery: (String) -> Unit,
    onPerson: (Recipient) -> Unit,
    note: String,
    onNote: (String) -> Unit,
    error: String?,
    sending: Boolean,
    onSend: () -> Unit,
    onClose: () -> Unit,
) = Scaffold(
    topBar = {
        TopAppBar(
            { Text(if (pickBook) "Choose a book" else "Send book") },
            navigationIcon = { IconButton(onClose) { Icon(Icons.Filled.Close, "Close") } },
            actions = {
                if (!pickBook) {
                    Button(onSend, Modifier.padding(end = 12.dp), enabled = book != null && chosen.isNotEmpty() && !sending) {
                        Text(if (sending) "Sending…" else "Send")
                    }
                }
            },
        )
    },
) { inner ->
    LazyColumn(Modifier.fillMaxSize().padding(inner).imePadding()) {
        if (pickBook) {
            item { SearchField(bookQuery, onBookQuery, "Search books") }
            items(books, key = { it.id }) {
                ListItem(
                    { Text(it.title) }, Modifier.clickable { onBook(it) },
                    supportingContent = { Text(it.authorLine) },
                    leadingContent = { BookCover(it, Modifier.width(44.dp)) },
                )
            }
            return@LazyColumn
        }
        item {
            Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
                Row(Modifier.padding(14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    if (book != null) {
                        BookCover(book, Modifier.width(60.dp))
                        Column(Modifier.weight(1f)) {
                            Text(book.title, style = MaterialTheme.typography.titleMedium)
                            Text(book.authorLine, style = MaterialTheme.typography.bodySmall)
                        }
                        onChangeBook?.let { TextButton(it) { Text("Change") } }
                    } else {
                        Text("Loading book…")
                    }
                }
            }
            OutlinedTextField(
                note, onNote, Modifier.fillMaxWidth().padding(16.dp, 4.dp),
                label = { Text("Note (optional)") }, minLines = 2, maxLines = 6,
                supportingText = { if (note.length > MAX_NOTE - 200) Text("${note.length} of $MAX_NOTE") },
            )
            if (error != null) Text(error, Modifier.padding(20.dp, 4.dp), color = MaterialTheme.colorScheme.error)
            FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                chosen.forEach {
                    InputChip(true, { onPerson(it) }, { Text(it.displayName) }, trailingIcon = { Icon(Icons.Filled.Close, "Remove") })
                }
            }
            SearchField(peopleQuery, onPeopleQuery, "Search people")
            if (chosen.size == MAX_PEOPLE) {
                Text("You can send to $MAX_PEOPLE people at a time.", Modifier.padding(horizontal = 20.dp))
            }
        }
        if (people.isEmpty() && error == null && peopleQuery.isNotBlank()) {
            item { EmptyMessage(Icons.Outlined.PersonSearch, "Nobody found", "Try a name or email address.") }
        }
        items(people, key = { it.id }) { person ->
            ListItem(
                { Text(person.displayName) }, Modifier.clickable { onPerson(person) },
                supportingContent = { Text(person.email) },
                trailingContent = { Checkbox(chosen.any { it.id == person.id }, onCheckedChange = null) },
            )
        }
    }
}

@Composable
private fun SearchField(value: String, onValue: (String) -> Unit, hint: String) = OutlinedTextField(
    value, onValue, Modifier.fillMaxWidth().padding(16.dp, 8.dp), placeholder = { Text(hint) },
    leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true,
)
