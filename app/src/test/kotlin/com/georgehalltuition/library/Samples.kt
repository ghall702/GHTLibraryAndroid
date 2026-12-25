package com.georgehalltuition.library

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.Inbox
import com.georgehalltuition.library.core.InboxItem
import com.georgehalltuition.library.core.LibraryJson
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.core.Series
import com.georgehalltuition.library.core.Shelf
import com.georgehalltuition.library.data.OfflineRow
import com.georgehalltuition.library.data.ProgressRow
import com.georgehalltuition.library.ui.LibraryTheme
import com.georgehalltuition.library.ui.Look
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Invented books and people. */
object Samples {
    val shelves = listOf("Maths", "Science", "English", "History", "Exam practice")
        .mapIndexed { i, n -> Shelf("s$i", n, sortOrder = i.toDouble()) }

    private fun sample(i: Int, title: String, author: String, shelf: Int, format: String, pages: Int) = Book(
        "sample-$i", title = title, authors = listOf(author), format = format, pageCount = pages,
        shelves = listOf(shelves[shelf]), createdAt = "2026-11-${10 + i}T09:00:00+00:00",
        summary = "A clear, friendly guide with worked examples, short exercises and full answers at the back.",
    )

    val books = listOf(
        sample(0, "Algebra, Step by Step", "R. Example", 0, "pdf", 212),
        sample(1, "The Living Cell", "J. Sample", 1, "epub", 184),
        sample(2, "Reading Poetry Closely", "A. Placeholder", 2, "epub", 156),
        sample(3, "Forces and Motion", "J. Sample", 1, "pdf", 240),
        sample(4, "Life in Tudor England", "M. Specimen", 3, "epub", 198),
        sample(5, "Geometry Problems", "R. Example", 0, "pdf", 128),
        sample(6, "Practice Papers: Set A", "George Hall Tuition", 4, "pdf", 64),
        sample(7, "Writing to Persuade", "A. Placeholder", 2, "pdf", 142),
        sample(8, "Atoms and Bonds", "J. Sample", 1, "pdf", 176),
    ).let { it.toMutableList().apply { this[0] = this[0].copy(series = Series(title = "Step by Step", index = 1.0)) } }

    val manager = Me("me", "sam@example.com", "Sam Example", "supervisor", canSendBooks = true)

    private fun ago(hours: Long) = Instant.now().minus(hours, ChronoUnit.HOURS).toString()
    val inbox = Inbox(
        2,
        listOf(
            InboxItem("1", body = "Try chapter 3 before Thursday’s lesson.", bookId = "sample-0",
                bookTitle = books[0].title, senderName = "Alex Teacher", createdAt = ago(2)),
            InboxItem("2", body = "This one goes well with our cells topic.", bookId = "sample-1",
                bookTitle = books[1].title, senderName = "Alex Teacher", createdAt = ago(26)),
            InboxItem("3", isRead = true, bookId = "sample-6", bookTitle = books[6].title,
                senderName = "Robin Tutor", createdAt = ago(80)),
        ),
    )
    val progress = listOf(0 to 74, 4 to 31, 2 to 140, 8 to 12)
        .map { (i, p) -> ProgressRow("sample-$i", p, books[i].pageCount!!, 0, 0f, 0) }
    val offline = listOf(0, 1, 6).map { i ->
        OfflineRow(
            "sample-$i", "me", "$i.ghl", ByteArray(0), Instant.parse("2027-01-22T09:00:00Z").toEpochMilli(), 0,
            (i + 2) * 4_300_000L, books[i].format, LibraryJson.encodeToString(Book.serializer(), books[i]),
        )
    }
    val saved = offline.map { it.bookId }.toSet()
}

/** Draws [content], runs [check], and saves a picture if this run was asked for them. */
fun ComposeContentTestRule.shoot(name: String, look: Look, dark: Boolean = false, check: () -> Unit = {}, content: @Composable () -> Unit) {
    lateinit var view: android.view.View
    setContent {
        view = LocalView.current
        LibraryTheme(look, dark) { Surface(content = content) }
    }
    waitForIdle()
    check()
    picture(name, view)
}

/** Saves what [view] shows at this moment, when run with `-Pscreenshots`. */
fun ComposeContentTestRule.picture(name: String, view: android.view.View) {
    val out = System.getProperty("screenshots") ?: return
    runOnUiThread {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(out).mkdirs()
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
