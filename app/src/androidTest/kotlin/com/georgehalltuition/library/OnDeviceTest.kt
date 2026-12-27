package com.georgehalltuition.library

import android.net.Uri
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.core.content.FileProvider
import com.georgehalltuition.library.copilot.asPageImage
import com.georgehalltuition.library.copilot.picture
import com.georgehalltuition.library.core.CopilotFile
import com.georgehalltuition.library.data.CopilotSheets
import com.georgehalltuition.library.reader.EpubPageView
import com.georgehalltuition.library.reader.PageSound
import com.georgehalltuition.library.reader.ReaderActivity
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.BookDownloader
import com.georgehalltuition.library.core.LibraryApi
import com.georgehalltuition.library.core.LibraryJson
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.core.OAuthClient
import com.georgehalltuition.library.core.TokenManager
import com.georgehalltuition.library.core.TokenSet
import com.georgehalltuition.library.data.BookRow
import com.georgehalltuition.library.data.LibraryDatabase
import com.georgehalltuition.library.data.OfflineVault
import com.georgehalltuition.library.data.SessionManager
import com.georgehalltuition.library.data.SessionState
import com.georgehalltuition.library.reader.PdfBook
import com.georgehalltuition.library.security.KeystoreSealer
import com.georgehalltuition.library.security.SecureStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real app on a real Android, with a made-up reader and books. Turn the device's internet off
 * first: the made-up reader isn't known to the library, so the test won't run while online.
 */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LibraryApp
    private val sealer = KeystoreSealer()
    private val store = SecureStore(app, sealer)
    private val me = Me("test-${System.nanoTime()}", "sam@example.com", "Sam Example", isStudent = true)
    private val pdfBook = Book("pdf-1", slug = "algebra-test", title = "Algebra Test Book", format = "pdf", pageLayout = "spread_from_2")
    private val epubBook = Book("epub-1", title = "Story Test Book", format = "epub")

    private val pdf = ByteArrayOutputStream().also { out ->
        val document = PdfDocument()
        repeat(5) { i ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(400, 560, i + 1).create())
            page.canvas.drawRect(100f, 100f, 300f, 300f, Paint().apply { color = Color.RED })
            page.canvas.drawText("Down by the bulrushes, on page ${i + 1}, lay Brenda the duck.", 30f, 60f, Paint().apply { textSize = 12f })
            document.finishPage(page)
        }
        document.writeTo(out)
        document.close()
    }.toByteArray()

    private val epub = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            fun add(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            val container = """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="c.opf"/></rootfiles></container>"""
            add("mimetype", "application/epub+zip")
            add("META-INF/container.xml", container)
            add(
                "c.opf",
                """<package xmlns="http://www.idpf.org/2007/opf"><manifest>
                <item id="a" href="a.xhtml" media-type="application/xhtml+xml"/><item id="b" href="b.xhtml" media-type="application/xhtml+xml"/>
                </manifest><spine><itemref idref="a"/><itemref idref="b"/></spine></package>""",
            )
            val text = "<p>${"Once upon a time there was a test. ".repeat(40)}</p>".repeat(12)
            for (n in "ab") add("$n.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>$n</title></head><body>$text</body></html>""")
        }
    }.toByteArray()

    /** Answers in place of the library. */
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val path = chain.request().url.encodedPath
        val format = if ("epub" in path) "epub" else "pdf"
        val body = if (path.startsWith("/file")) if (format == "epub") epub else pdf else {
            """{"book_id":"$format-1","url":"https://example.invalid/file/$format","format":"$format","offline":{
               "key":"${Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })}","algorithm":"AES-256-GCM",
               "keep_until":"${java.time.Instant.now().plusSeconds(864_000)}"}}""".toByteArray()
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/octet-stream".toMediaType())).build()
    }.build()

    /** Between two screens there is briefly nothing to search, which isn't a failure. */
    private fun waitFor(what: SemanticsMatcher) = compose.waitUntil("${what.description} is shown", WAIT) {
        runCatching { compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    }

    private fun waitFor(text: String) = waitFor(hasText(text, substring = true))
    private fun tap(text: String) {
        waitFor(text)
        compose.onAllNodesWithText(text).onFirst().performClick()
    }

    private fun tapCover(title: String) {
        waitFor(hasContentDescription(title))
        compose.onAllNodesWithContentDescription(title).onFirst().performClick()
    }

    /** A finger on the glass, because EPUB pages aren't drawn by Compose. */
    private fun swipe(from: Float, to: Float) {
        val screen = app.resources.displayMetrics
        val y = screen.heightPixels / 2
        shell("input swipe ${(screen.widthPixels * from).toInt()} $y ${(screen.widthPixels * to).toInt()} $y 250")
    }

    private fun showBars() {
        val screen = app.resources.displayMetrics
        if (compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isEmpty()) {
            shell("input tap ${screen.widthPixels / 2} ${screen.heightPixels / 2}")
        }
        waitFor(hasContentDescription("Back"))
    }

    /** Draws the EPUB view into a picture, as the reading screen can't be photographed. */
    private fun wordsAreDrawn(): Boolean {
        var dark = 0
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        Thread.sleep(2_000)
        instrumentation.runOnMainSync {
            val reader = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).first()
            fun search(view: View): WebView? = view as? WebView
                ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { search(g.getChildAt(it)) } }
            val page = search(reader.window.decorView)!!
            val picture = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            page.draw(Canvas(picture).apply { translate(-page.scrollX.toFloat(), 0f) })
            for (x in 0 until picture.width step 3) for (y in 0 until picture.height step 3) {
                val c = picture.getPixel(x, y)
                if (Color.alpha(c) > 128 && Color.red(c) < 100) dark++
            }
        }
        return dark > 500
    }

    private fun epubPicture(): Boolean {
        var url: String? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { url = epubView().picture()?.asPageImage() }
        return url?.startsWith("data:image/jpeg;base64,") == true
    }

    private fun shell(command: String) =
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { result ->
            ParcelFileDescriptor.AutoCloseInputStream(result).readBytes()
        }

    /** Where the reader is in [book], once it's no longer [from]. */
    private fun waitForTurn(book: Book, from: Pair<Int, Float>): Pair<Int, Float> {
        fun place() = app.session.library!!.progress.value.firstOrNull { it.bookId == book.id }?.let { it.chapter to it.fraction }
        runCatching { compose.waitUntil(WAIT) { place() != null && place() != from } }
            .onFailure { throw AssertionError("The page didn't turn from ${place()}") }
        return place()!!.also { Log.i("OnDeviceTest", "Turned from $from to $it") }
    }

    @Test fun readsPdfFromMemory() = runBlocking {
        val book = PdfBook.open(pdf.copyOf())
        assertEquals(5, book.pageCount)
        assertEquals(400f / 560, book.aspect(0), .01f)
        val picture = book.render(0, 400, 560)!!
        assertEquals(Color.RED, picture.getPixel(200, 200))
        assertEquals(Color.WHITE, picture.getPixel(20, 20))
        assertEquals("Down by the bulrushes, on page 3, lay Brenda the duck.", book.text(2).trim())
        val both = picture(book, listOf(1, 2))!!
        assertTrue(maxOf(both.width, both.height) in 1000..1030)
        assertTrue(both.asPageImage()!!.startsWith("data:image/jpeg;base64,/9j/"))
    }

    @Test fun theRecordedPageTurnLoads() {
        val sound = PageSound(app)
        val loaded = PageSound::class.java.getDeclaredField("loaded").apply { isAccessible = true }
        compose.waitUntil(WAIT) { loaded.getBoolean(sound) }
        repeat(4) { sound.play() }
        sound.release()
        sound.play() // Too late to be heard, and harmless.
    }

    private fun inFront(): android.app.Activity? {
        var top: android.app.Activity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            top = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
        }
        return top
    }

    private fun sheetFolder() = File(app.filesDir, "copilot")

    /** The page tips up from its far edge: left edge fixed going on, right edge fixed going back. */
    private fun checkTilt() {
        // A slow test phone can miss the whole of a half-second tilt.
        shell("settings put global animator_duration_scale 10")
        Thread.sleep(1_000)
        try {
            watchTilt()
        } finally {
            shell("settings put global animator_duration_scale 1")
        }
    }

    private fun watchTilt() {
        for (by in listOf(1, -1)) {
            val angles = mutableListOf<Float>()
            var nearer = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync { epubView().turn(by) }
            repeat(120) {
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    val page = epubView()
                    angles += page.rotationY
                    if (page.rotationY != 0f) {
                        assertEquals(if (by > 0) 0f else page.width.toFloat(), page.pivotX, 1f)
                        val x = if (by > 0) page.width.toFloat() else 0f
                        val edge = floatArrayOf(x, 0f, x, page.height.toFloat()).also(page.matrix::mapPoints)
                        nearer = nearer || edge[3] - edge[1] > page.height
                    }
                }
                Thread.sleep(50)
            }
            Log.i("OnDeviceTest", "Tilt $by from ${angles.min()} to ${angles.max()}")
            assertTrue("Tilt $by: ${angles.min()}..${angles.max()}", if (by > 0) angles.min() < -3 && angles.max() <= 0 else angles.max() > 3 && angles.min() >= 0)
            assertTrue("The moving edge should come nearer", nearer)
            assertEquals(0f, angles.last(), 0f)
        }
    }

    private fun epubView(): EpubPageView {
        val reader = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).first()
        fun search(view: View): EpubPageView? = view as? EpubPageView
            ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { search(g.getChildAt(it)) } }
        return search(reader.window.decorView)!!
    }

    @Test fun signsInPicksALookAndReadsOffline() {
        assumeFalse("Turn the internet off first", app.online.value)
        runBlocking {
            app.session.signOut().join()
            // The app keeps its tokens in memory too, so they go in through its own copy.
            val tokens = SessionManager::class.java.getDeclaredField("tokens").apply { isAccessible = true }.get(app.session)
            (tokens as TokenManager).set(TokenSet("not-real", "not-real", Long.MAX_VALUE))
            store.putText(SecureStore.PERSON, LibraryJson.encodeToString(Me.serializer(), me))
            store.putText(SecureStore.OWNER, me.id)
            val db = LibraryDatabase.open(app, me.id, store)
            db.dao().replaceBooks(
                listOf(pdfBook, epubBook).mapIndexed { i, b -> BookRow(b.id, i, LibraryJson.encodeToString(Book.serializer(), b)) },
            )
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val base = "https://example.invalid/v1"
            val api = LibraryApi(http, base, TokenManager(store, OAuthClient(http, base, "test")))
            val vault = OfflineVault(
                File(app.filesDir, OfflineVault.DIRECTORY), me.id, db.dao(), api, BookDownloader(http), sealer, scope, { true },
            )
            vault.keep(pdfBook)
            vault.keep(epubBook)
            withTimeout(WAIT) { vault.entries.first { it.size == 2 } }
            db.close()

            // Nothing readable reached the disk, and the database is encrypted.
            app.dataDir.walk().filter { it.isFile && "code_cache" !in it.path }.forEach { file ->
                val text = String(file.readBytes(), Charsets.ISO_8859_1)
                for (secret in listOf("%PDF", "Once upon a time", "Algebra Test Book", "not-real", "sam@example.com", "SQLite format 3\u0000ghl")) {
                    assertFalse("${file.name} contains $secret", secret in text)
                }
            }
            CopilotSheets(app, me.id).save(
                CopilotFile("sheet-1", pdfBook.id, "flashcards", "Flashcards", "Brenda flashcards", "Brenda flashcards.pdf"), pdf,
            )
            app.session.start().join()
            assertTrue(app.session.state.value is SessionState.SignedIn)
        }

        val link = Intent(Intent.ACTION_VIEW, Uri.parse("ghlibrary://book/algebra-test"), app, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(link).use {
            waitFor("Pick your look")
            compose.onNodeWithContentDescription("Comic Strip.", substring = true).performClick()
            tap("Use Comic Strip")

            // The book in the link waited for the look to be picked.
            waitFor("Page 1 of 5")
            showBars()
            compose.onNodeWithContentDescription("Back").performClick()
            waitFor(hasContentDescription("Settings"))

            tap("Library")
            tapCover("Algebra Test Book")
            tap("Start reading!")
            waitFor("Page 1 of 5")
            compose.onNodeWithText("Page 1 of 5").assertExists()
            compose.onAllNodesWithText("Algebra Test Book").onFirst().assertExists()
            waitFor(hasContentDescription("Page 1"))
            compose.onNodeWithContentDescription("Page 1").performTouchInput { swipeLeft() }
            waitFor("Page 2 of 5")

            // On its side, a tablet follows the library: the cover alone, then pairs.
            shell("wm density 160")
            shell("wm size 1280x800")
            try {
                waitFor(hasContentDescription("Pages 2 and 3"))
            } finally {
                shell("wm size reset")
                shell("wm density reset")
            }
            waitFor(hasContentDescription("Page 2"))

            // Copilot opens over the book, says it is offline, and still shows a sheet downloaded before.
            showBars()
            compose.onNodeWithContentDescription("Ask Copilot").performClick()
            waitFor("Copilot needs an internet connection. Your downloaded sheets are still here.")
            tap("Open")
            waitFor(hasContentDescription("Page 1 of 5"))
            for (action in listOf("Save", "Share", "Print")) compose.onNodeWithContentDescription(action).assertExists()
            val lent = FileProvider.getUriForFile(app, "${app.packageName}.sheets", CopilotSheets(app, me.id).file("sheet-1"), "Brenda flashcards.pdf")
            app.contentResolver.query(lent, null, null, null, null)!!.use {
                it.moveToFirst()
                assertEquals("Brenda flashcards.pdf", it.getString(it.getColumnIndexOrThrow("_display_name")))
            }
            assertArrayEquals(pdf, app.contentResolver.openInputStream(lent)!!.use { it.readBytes() })
            val vaultFile = File(app.filesDir, OfflineVault.DIRECTORY).walk().first { it.isFile }
            assertThrows(IllegalArgumentException::class.java) { FileProvider.getUriForFile(app, "${app.packageName}.sheets", vaultFile) }
            shell("screencap -p /sdcard/sheet.png")
            compose.onNodeWithContentDescription("Close").performClick()
            compose.waitUntil(WAIT) { inFront() is ReaderActivity }
            Thread.sleep(1_000)
            waitFor(hasContentDescription("Close Copilot"))
            shell("input keyevent 4")
            waitFor("Page 2 of 5")
            showBars()
            compose.onNodeWithContentDescription("Back").performClick()

            waitFor("Remove")
            compose.onNodeWithContentDescription("Back").performClick()
            tapCover("Story Test Book")
            tap("Start reading!")
            waitFor("Page 1 of")
            assertTrue("The words aren't drawn", wordsAreDrawn())
            swipe(from = .85f, to = .1f)
            val swiped = waitForTurn(epubBook, from = 0 to 0f)
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_PAGE_DOWN)
            assertEquals("A long chapter should be many pages", 0, swiped.first)
            waitForTurn(epubBook, from = swiped)
            checkTilt()
            assertTrue("A picture of the page can be taken", epubPicture())

            // A link from the website takes over from the book being read.
            shell("am start -a android.intent.action.VIEW -d https://library.georgehalltuition.com/book/algebra-test ${app.packageName}")
            waitFor("Page 2 of 5")
            showBars()
            compose.onNodeWithContentDescription("Back").performClick()
            waitFor(hasContentDescription("Story Test Book"))
            compose.onNodeWithContentDescription("Settings").assertExists()
            tapCover("Story Test Book")
            tap("Start reading!")
            waitFor("Page ")
            showBars()
            compose.onNodeWithContentDescription("Back").performClick()

            waitFor("Remove")
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithContentDescription("Settings").performClick()
            tap("Change")
            compose.onNodeWithContentDescription("Playground.", substring = true).performClick()
            tap("Use Playground")
            waitFor("Update automatically")
            compose.onNodeWithText("Sign out").performScrollTo().performClick()
            waitFor("Sign out?")
            compose.onAllNodesWithText("Sign out").onLast().performClick()
            waitFor("Sign in with Microsoft")
            compose.waitUntil(WAIT) {
                app.databaseList().none { it.startsWith("ghl_") } &&
                    File(app.filesDir, OfflineVault.DIRECTORY).walk().none { it.extension == "ghl" } && !sheetFolder().exists()
            }
        }
    }

    private companion object { const val WAIT = 40_000L }
}
