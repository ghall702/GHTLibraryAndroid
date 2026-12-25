package com.georgehalltuition.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithText
import com.georgehalltuition.library.copilot.CopilotActions
import com.georgehalltuition.library.copilot.CopilotScreen
import com.georgehalltuition.library.copilot.SheetsState
import com.georgehalltuition.library.core.ChatItem
import com.georgehalltuition.library.core.ChatState
import com.georgehalltuition.library.core.CopilotCard
import com.georgehalltuition.library.core.CopilotFile
import com.georgehalltuition.library.core.CopilotWords
import com.georgehalltuition.library.core.PageLayout
import com.georgehalltuition.library.data.CopilotSheets
import com.georgehalltuition.library.reader.PdfReader
import com.georgehalltuition.library.reader.ReaderFrame
import com.georgehalltuition.library.reader.ReaderLook
import com.georgehalltuition.library.ui.Look
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h840dp-port-420dpi", application = android.app.Application::class)
class CopilotScreenTest {
    @get:Rule val compose = createComposeRule()

    private val title = "Brenda's Boring Egg"
    private val cards = CopilotCard.standard(title) + listOf(
        CopilotCard("ask", "Why is Brenda's egg so boring?", "Why is Brenda's egg so boring?"),
        CopilotCard("ask", "What does 'bulrushes' mean?", "What does 'bulrushes' mean?"),
        CopilotCard("ask", "How does Brenda feel at the end?", "How does Brenda feel at the end?"),
    )
    private val sheet = CopilotFile("f1", "b", "flashcards", "Flashcards", "Brenda flashcards", "Brenda flashcards.pdf")
    private val quiz = CopilotFile("f2", "b", "recap", "Recap", "Brenda recap quiz", "Brenda recap quiz.pdf")
    private val fresh = ChatState(Instant.EPOCH, cards = cards, hasEarlier = true)
    private val talking = fresh.copy(
        items = listOf(
            ChatItem(1, true, "What does 'bulrushes' mean?"),
            ChatItem(2, false, "**Bulrushes** are tall plants that grow beside ponds and rivers.\n\nIn the story they:\n\n- hide Brenda's nest\n- keep the *wind* away\n\n> Down by the bulrushes, tucked in a nest, lay Brenda the duck."),
            ChatItem(3, true, "Make me flashcards for Brenda's Boring Egg"),
            ChatItem(4, false, "Here are your flashcards. Try saying each answer before you turn the card over.", listOf(sheet, quiz)),
        ),
    )

    private fun says(text: String) = compose.onNodeWithText(text, substring = true).assertExists()
    private fun shoot(name: String, state: ChatState, sheets: SheetsState = SheetsState(), actions: CopilotActions = CopilotActions(), check: () -> Unit = {}) =
        compose.shoot(name, Look.PLAYGROUND, true, check) { CopilotScreen(title, state, sheets, actions) }

    @Test fun `a new chat greets, offers cards and a way back to earlier chats`() {
        val sent = mutableListOf<String>()
        var reviewed = 0
        var closed = 0
        shoot("copilot-new", fresh, actions = CopilotActions(send = { sent += it }, review = { reviewed++ }, close = { closed++ })) {
            says("Hi! I'm Copilot. I can help you with Brenda's Boring Egg. I can make:")
            says("Pick a button below or type your own question.")
            says("Copilot can get things wrong. Check important answers against the book.")
        }
        compose.onNodeWithText("Make me flashcards").performClick()
        compose.onNodeWithText("Review previous Copilot conversation").performClick()
        compose.onNodeWithContentDescription("Send question").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Ask Copilot about this book").performTextInput("Who is Brenda?")
        compose.onNodeWithContentDescription("Send question").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Close Copilot").performClick()
        assertEquals(listOf("Make me flashcards for Brenda's Boring Egg", "Who is Brenda?"), sent)
        assertEquals(1, reviewed)
        assertEquals(1, closed)
    }

    @Test fun `answers read as Markdown with sheets beneath`() {
        var opened: CopilotFile? = null
        shoot("copilot-chat", talking, SheetsState(ready = setOf("f2")), CopilotActions(openSheet = { opened = it })) {
            says("Brenda flashcards"); says("Open")
            assertEquals(0, compose.onAllNodesWithText("**", substring = true).fetchSemanticsNodes().size)
        }
        compose.onNodeWithText("Download PDF").performClick()
        assertEquals(sheet, opened)
    }

    @Test @Config(qualifiers = "w1180dp-h780dp-land-320dpi") fun `wide screens have a sidebar`() =
        shoot("copilot-new-tablet", fresh) { says("New chat"); says("Review previous Copilot conversation") }

    @Test @Config(qualifiers = "w1180dp-h780dp-land-320dpi") fun `no earlier chats`() =
        shoot("copilot-loading-tablet", fresh.copy(hasEarlier = false, cards = null)) {
            says("No earlier chats yet."); says("Copilot is reading the book to suggest questions…")
        }

    @Test @Config(qualifiers = "w1180dp-h780dp-land-320dpi") fun reviewing() =
        shoot("copilot-chat-tablet", talking.copy(reviewing = true)) { says("Showing your earlier chat.") }

    @Test fun thinking() = shoot("copilot-thinking", fresh.copy(asking = true, items = listOf(ChatItem(1, true, "Why?"), ChatItem(2, false, busy = true)))) {
        says("Copilot is thinking…")
    }

    @Test fun `trouble can be tried again`() {
        var retried = 0
        val items = listOf(ChatItem(1, true, "Why?"), ChatItem(2, false, "Because the", problem = CopilotWords.BROKE_OFF, canRetry = true))
        shoot("copilot-broke-off", fresh.copy(items = items), actions = CopilotActions(retry = { retried++ })) { says(CopilotWords.BROKE_OFF) }
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, retried)
    }

    @Test fun offline() = shoot("copilot-offline", fresh.copy(online = false), SheetsState(ready = setOf("f1"), saved = listOf(sheet))) {
        says("Copilot needs an internet connection. Your downloaded sheets are still here."); says("Brenda flashcards")
        compose.onNodeWithContentDescription("Send question").assertIsNotEnabled()
    }

    @Test @Config(fontScale = 1.8f) fun `large writing still fits`() = shoot("copilot-large", fresh) { says("Hi! I'm Copilot") }

    @Test fun `the reader has a Copilot button beside its others`() {
        var opened = 0
        compose.shoot("reader-phone", Look.PLAYGROUND, check = { says("Page 74 of 212") }) {
            ReaderFrame(
                Samples.books[0], 74 to 212, ReaderLook(false, PageLayout.AUTO, 100), true, true, false, {}, {}, {},
                onCopilot = { opened++ }, onJump = {},
            ) { PdfReader(SamplePages, 74, false, false, false, emptyFlow(), {}, {}) }
        }
        for (label in listOf("Back", "About this book", "Send book", "Display", "Previous page", "Next page")) {
            compose.onNodeWithContentDescription(label).assertExists()
        }
        compose.onNodeWithContentDescription("Ask Copilot").performClick()
        assertEquals(1, opened)
    }

    @Test fun `the sound choice is remembered`() {
        val context = RuntimeEnvironment.getApplication()
        assertTrue(ReaderLook.load(context, false).sound)
        ReaderLook.load(context, false).copy(sound = false).save(context)
        assertFalse(ReaderLook.load(context, false).sound)
        assertEquals("off", context.getSharedPreferences("reader", 0).getString("ghl-sound", null))
        ReaderLook.load(context, false).copy(sound = true).save(context)
        assertTrue(ReaderLook.load(context, false).sound)
    }

    @Test fun `sheets are kept per person and book, and wiped on leaving`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val mine = CopilotSheets(context, "../person-1")
        mine.save(sheet, "%PDF-1".toByteArray())
        mine.save(quiz.copy(id = "../../f2", bookId = "other"), "%PDF-2".toByteArray())
        assertTrue(mine.has("f1"))
        assertEquals(listOf(sheet), mine.forBook("b"))
        assertFalse(CopilotSheets(context, "person-2").has("f1"))
        val root = File(context.filesDir, "copilot")
        assertTrue(mine.file("../../f2").canonicalPath.startsWith(root.canonicalPath))
        assertEquals(4, root.walk().count { it.isFile })
        CopilotSheets.wipe(context)
        assertFalse(root.exists())
    }
}
