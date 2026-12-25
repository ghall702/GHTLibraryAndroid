package com.georgehalltuition.library

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.Inbox
import com.georgehalltuition.library.core.InboxItem
import com.georgehalltuition.library.core.LibraryJson
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.core.PageLayout
import com.georgehalltuition.library.core.Recipient
import com.georgehalltuition.library.core.Series
import com.georgehalltuition.library.core.Shelf
import com.georgehalltuition.library.data.OfflineRow
import com.georgehalltuition.library.data.ProgressRow
import com.georgehalltuition.library.reader.PageSource
import com.georgehalltuition.library.reader.PdfReader
import com.georgehalltuition.library.reader.ReaderFrame
import com.georgehalltuition.library.reader.ReaderLook
import com.georgehalltuition.library.ui.AccountScreen
import com.georgehalltuition.library.ui.AppFrame
import com.georgehalltuition.library.ui.BookScreen
import com.georgehalltuition.library.ui.DownloadsScreen
import com.georgehalltuition.library.ui.HomeScreen
import com.georgehalltuition.library.ui.InboxScreen
import com.georgehalltuition.library.ui.LibraryScreen
import com.georgehalltuition.library.ui.LibraryTheme
import com.georgehalltuition.library.ui.SendBookScreen
import com.georgehalltuition.library.ui.SignInScreen
import com.georgehalltuition.library.ui.Tab
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w400dp-h840dp-port-420dpi"
private const val TABLET = "w1180dp-h780dp-land-320dpi"

/**
 * Draws the real screens with invented sample books, and checks each has its key content.
 * Run with `-Pscreenshots` to refresh the pictures in docs/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE, application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val shelves = listOf("Maths", "Science", "English", "History", "Exam practice")
        .mapIndexed { i, n -> Shelf("s$i", n, sortOrder = i.toDouble()) }

    private fun sample(i: Int, title: String, author: String, shelf: Int, format: String, pages: Int) = Book(
        "sample-$i", title = title, authors = listOf(author), format = format, pageCount = pages,
        shelves = listOf(shelves[shelf]), createdAt = "2026-11-${10 + i}T09:00:00+00:00",
        summary = "A clear, friendly guide with worked examples, short exercises and full answers at the back.",
    )

    private val books = listOf(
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

    private val manager = Me("me", "sam@example.com", "Sam Example", "supervisor", canSendBooks = true)

    private fun ago(hours: Long) = Instant.now().minus(hours, ChronoUnit.HOURS).toString()
    private val inbox = Inbox(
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
    private val progress = listOf(0 to 74, 4 to 31, 2 to 140, 8 to 12)
        .map { (i, p) -> ProgressRow("sample-$i", p, books[i].pageCount!!, 0, 0f, 0) }
    private val offline = listOf(0, 1, 6).map { i ->
        OfflineRow(
            "sample-$i", "me", "$i.ghl", ByteArray(0), Instant.parse("2027-01-22T09:00:00Z").toEpochMilli(), 0,
            (i + 2) * 4_300_000L, books[i].format, LibraryJson.encodeToString(Book.serializer(), books[i]),
        )
    }
    private val saved = offline.map { it.bookId }.toSet()

    private fun shoot(name: String, expect: String, dark: Boolean = false, content: @Composable () -> Unit) {
        lateinit var view: android.view.View
        compose.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            LibraryTheme(dark) { Surface(content = content) }
        }
        compose.waitForIdle()
        compose.onNodeWithText(expect, substring = true).assertExists()
        val out = System.getProperty("screenshots") ?: return
        compose.runOnIdle {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(out).mkdirs()
            File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Composable
    private fun Framed(tab: Tab?, title: String, content: @Composable () -> Unit) =
        AppFrame(title, tab, 2, true, {}, {}, {}, {}) { Box(Modifier.padding(it)) { content() } }

    @Composable
    private fun Home() = Framed(Tab.HOME, "George Hall Library") {
        HomeScreen(manager, books, progress, inbox, saved, true, {}, {}, {}, {}, {}, hour = 9)
    }

    @Composable
    private fun Library() = Framed(Tab.LIBRARY, "Library") {
        LibraryScreen(books, shelves, "", null, saved, false, null, {}, {}, {})
    }

    @Test fun signIn() = shoot("sign-in", "Sign in with Microsoft") { SignInScreen(null, false, true) {} }
    @Test fun home() = shoot("home", "Good morning, Sam") { Home() }
    @Test fun homeDark() = shoot("home-dark", "Good morning, Sam", dark = true) { Home() }
    @Test fun library() = shoot("library", "Exam practice") { Library() }
    @Test fun inbox() = shoot("inbox", "Mark all read") { Framed(Tab.INBOX, "Inbox") { InboxScreen(inbox, {}, {}) } }
    @Test fun account() = shoot("account", "Sign out") { Framed(null, "Account") { AccountScreen(manager, offline) {} } }

    @Test fun downloads() = shoot("downloads", "Renew all") {
        Framed(Tab.DOWNLOADS, "Downloads") { DownloadsScreen(offline, true, false, {}, {}, {}) }
    }

    @Test fun book() = shoot("book", "Remove from this device") {
        Framed(null, "") { BookScreen(books[0], null, offline[0], null, true, true, true, {}, {}, {}, {}) }
    }

    @Test fun sendBook() = shoot("send-book", "Note (optional)") {
        val people = listOf("Ada Student", "Ben Student", "Cleo Student", "Dev Student", "Robin Tutor")
            .mapIndexed { i, n -> Recipient("p$i", "${n.substringBefore(' ').lowercase()}@example.com", n) }
        SendBookScreen(
            books[0], false, books, "", {}, {}, null, people, people.take(2), "", {}, {},
            "Have a go at chapter 3 before Thursday.", {}, null, false, {}, {},
        )
    }

    @Test @Config(qualifiers = TABLET) fun libraryTablet() = shoot("library-tablet", "Exam practice") { Library() }

    @Test @Config(qualifiers = TABLET) fun readerTablet() = shoot("reader-tablet", "Page 74 of 212") {
        val look = ReaderLook(false, PageLayout.AUTO, 100)
        ReaderFrame(books[0], 74 to 212, look, true, true, false, {}, {}, {}) {
            PdfReader(SamplePages, 74, true, true, false, emptyFlow(), {}, {})
        }
    }

    /** Invented pages, drawn the way a PDF page would be. */
    private object SamplePages : PageSource {
        override val pageCount = 212
        override suspend fun aspect(page: Int) = .707f
        override suspend fun render(page: Int, width: Int, height: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap).apply { drawColor(0xFFFFFFFF.toInt()) }
            val u = width / 100f
            fun text(s: String, x: Float, y: Float, size: Float, face: android.graphics.Typeface = android.graphics.Typeface.SERIF) =
                c.drawText(s, x * u, y * u, android.graphics.Paint(1).apply { textSize = size * u; typeface = face; color = 0xFF222222.toInt() })
            val bold = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
            val lines = if (page % 2 == 1) listOf(
                "Solving two-step equations", "An equation is a balance. Whatever you do to one",
                "side, do the same to the other.", "", "Example 1", "Solve  3x + 5 = 20", "",
                "Subtract 5 from both sides:      3x = 15", "Divide both sides by 3:             x = 5", "",
                "Check:  3 × 5 + 5 = 20, as it should.", "", "Example 2", "Solve  2(x − 4) = 10", "",
                "Divide both sides by 2:         x − 4 = 5", "Add 4 to both sides:                x = 9",
            ) else listOf(
                "Exercise 3A", "Solve each equation. Show every step.", "", "1.   2x + 7 = 15", "", "2.   5x − 3 = 22", "",
                "3.   4(x + 1) = 28", "", "4.   x ÷ 3 + 2 = 8", "", "5.   9 − 2x = 1", "", "6.   3(2x − 5) = 9", "",
                "Answers are on page 198.",
            )
            lines.forEachIndexed { i, s ->
                val heading = i == 0 || s.startsWith("Example")
                text(s, 11f, 18f + i * 6.4f, if (i == 0) 5.2f else 3.7f, if (heading) bold else android.graphics.Typeface.SERIF)
            }
            text("${page + 1}", 48f, 134f, 3f)
            return bitmap
        }
    }
}
