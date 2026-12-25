package com.georgehalltuition.library

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.georgehalltuition.library.core.PageLayout
import com.georgehalltuition.library.core.Recipient
import com.georgehalltuition.library.reader.PageSource
import com.georgehalltuition.library.reader.PdfReader
import com.georgehalltuition.library.reader.ReaderFrame
import com.georgehalltuition.library.reader.ReaderLook
import com.georgehalltuition.library.ui.AppFrame
import com.georgehalltuition.library.ui.BookScreen
import com.georgehalltuition.library.ui.DownloadsScreen
import com.georgehalltuition.library.ui.HomeScreen
import com.georgehalltuition.library.ui.InboxScreen
import com.georgehalltuition.library.ui.LibraryScreen
import com.georgehalltuition.library.ui.Look
import com.georgehalltuition.library.ui.PickLookScreen
import com.georgehalltuition.library.ui.SendBookScreen
import com.georgehalltuition.library.ui.SettingsScreen
import com.georgehalltuition.library.ui.SignInScreen
import com.georgehalltuition.library.ui.Tab
import com.georgehalltuition.library.update.UpdateState
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w400dp-h840dp-port-420dpi"
private const val TABLET = "w1180dp-h780dp-land-320dpi"

@Composable
private fun Framed(tab: Tab?, title: String, content: @Composable () -> Unit) =
    AppFrame(title, tab, 2, true, {}, {}, {}, {}) { Box(Modifier.padding(it)) { content() } }

@Composable
private fun Home() = Framed(Tab.HOME, "George Hall Library") {
    HomeScreen(Samples.manager, Samples.books, Samples.shelves, Samples.progress, Samples.inbox, Samples.saved, true, {}, {}, {}, {}, {}, {}, hour = 9)
}

@Composable
private fun Library(shelf: String? = null) = Framed(Tab.LIBRARY, "Library") {
    LibraryScreen(Samples.books, Samples.shelves, "", shelf, Samples.saved, false, null, {}, {}, {})
}

@Composable
private fun Settings() = Framed(null, "Settings") {
    SettingsScreen(Samples.manager, Samples.offline, UpdateState.UpToDate, true, {}, {}, {}, {})
}

/** Every look draws every main screen, with its working parts present. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE, application = android.app.Application::class)
class LooksTest(private val look: Look) {
    @get:Rule val compose = createComposeRule()

    private fun name(screen: String) = "${look.name.lowercase()}-$screen"
    private fun says(text: String) = compose.onNodeWithText(text, substring = true).assertExists()

    @Test fun home() = compose.shoot(name("home"), look, check = { compose.onNodeWithContentDescription("Settings").assertExists() }) { Home() }

    @Test fun library() = compose.shoot(name("library"), look, check = { compose.onNodeWithContentDescription("Settings").assertExists() }) { Library() }

    @Test fun book() = compose.shoot(name("book"), look, check = { says("Send book"); says("Kept offline until") }) {
        Framed(null, "") {
            BookScreen(Samples.books[1], null, Samples.offline[1], null, true, true, false, {}, {}, {}, {})
        }
    }

    @Test fun settings() = compose.shoot(name("settings"), look, check = { says("Update automatically"); says("Sign out"); says("Change") }) { Settings() }

    @Test fun inbox() = compose.shoot(name("inbox"), look, check = { says("Mark all read") }) {
        Framed(Tab.INBOX, "Inbox") { InboxScreen(Samples.inbox, {}, {}) }
    }

    @Test fun signIn() = compose.shoot(name("sign-in"), look, check = { says("Sign in with Microsoft") }) { SignInScreen(null, false) {} }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun looks() = Look.entries.map { arrayOf<Any>(it) }
    }
}

/** The remaining screens, and what choosing a look does. Pictures are saved with `-Pscreenshots`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE, application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun says(text: String) = compose.onNodeWithText(text, substring = true).assertExists()

    @Test fun homeDark() = compose.shoot("android14-home-dark", Look.ANDROID14, true, { says("Good morning, Sam") }) { Home() }

    @Test fun picker() = compose.shoot("pick-look", Look.PLAYGROUND, check = { says("Use Playground") }) { PickLookScreen(Look.PLAYGROUND, null) {} }

    @Test fun pickingALook() {
        var picked: Look? = null
        compose.setContent { PickLookScreen(Look.PLAYGROUND, null) { picked = it } }
        compose.onNodeWithContentDescription("Comic Strip.", substring = true).performClick()
        assertEquals(null, picked)
        compose.onNodeWithText("Use Comic Strip").performClick()
        assertEquals(Look.COMIC, picked)
    }

    @Test fun changingLookWhileOpen() {
        var look by mutableStateOf(Look.ANDROID14)
        compose.setContent { com.georgehalltuition.library.ui.LibraryTheme(look) { Home() } }
        Look.entries.forEach {
            look = it
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Settings").assertExists()
        }
    }

    @Test fun downloads() = compose.shoot("playground-downloads", Look.PLAYGROUND, check = { says("Renew all") }) {
        Framed(Tab.DOWNLOADS, "Downloads") { DownloadsScreen(Samples.offline, true, false, {}, {}, {}) }
    }

    @Test fun shelf() = compose.shoot("playground-shelf", Look.PLAYGROUND) { Library("s1") }

    @Test fun sendBook() = compose.shoot("playground-send-book", Look.PLAYGROUND, check = { says("Note (optional)") }) {
        val people = listOf("Ada Student", "Ben Student", "Cleo Student", "Dev Student", "Robin Tutor")
            .mapIndexed { i, n -> Recipient("p$i", "${n.substringBefore(' ').lowercase()}@example.com", n) }
        SendBookScreen(
            Samples.books[0], false, Samples.books, "", {}, {}, null, people, people.take(2), "", {}, {},
            "Have a go at chapter 3 before Thursday.", {}, null, false, {}, {},
        )
    }

    @Test @Config(qualifiers = TABLET) fun homeTablet() = compose.shoot("paper-home-tablet", Look.PAPER) { Home() }

    @Test @Config(qualifiers = TABLET) fun libraryTablet() = compose.shoot("playground-library-tablet", Look.PLAYGROUND) { Library() }

    @Test @Config(qualifiers = TABLET) fun bookTablet() = compose.shoot("story-book-tablet", Look.STORY) {
        Framed(null, "") { BookScreen(Samples.books[2], null, null, null, true, true, false, {}, {}, {}, {}) }
    }

    @Test @Config(qualifiers = TABLET) fun readerTablet() = compose.shoot("reader-tablet", Look.PLAYGROUND, check = { says("Page 74 of 212") }) {
        val look = ReaderLook(false, PageLayout.AUTO, 100)
        ReaderFrame(Samples.books[0], 74 to 212, look, true, true, false, {}, {}, {}) {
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
