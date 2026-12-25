package com.georgehalltuition.library.core

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CopilotTest {
    // The stream

    /** Hands over one byte at a time, so every object and every accent is split. */
    private class Drip(text: String) : Source {
        private val all = Buffer().writeUtf8(text)
        override fun read(sink: Buffer, byteCount: Long) = all.read(sink, 1)
        override fun timeout() = Timeout.NONE
        override fun close() = Unit
    }

    private fun events(text: String) = buildList { CopilotStream.read(Drip(text).buffer()) { add(it) } }

    @Test fun `lines survive any splitting, blanks and unknown kinds`() {
        val got = events(
            "{\"t\":\"delta\",\"text\":\"Café \"}\n\n  \n{\"t\":\"sparkle\",\"x\":1}\r\nnot json\n[1]\n" +
                "{\"t\":\"sheet\",\"name\":\"make_flashcards\",\"data\":{\"title\":\"B\"},\"file\":{\"id\":\"9\",\"title\":\"B\",\"new\":2}}\n" +
                "{\"t\":\"sheet\",\"name\":\"x\"}\n{\"t\":\"error\",\"message\":\"Oh\"}\n{\"t\":\"done\"}",
        )
        assertEquals(CopilotEvent.Delta("Café "), got[0])
        assertEquals(listOf(CopilotEvent.Unknown, CopilotEvent.Unknown, CopilotEvent.Unknown), got.subList(1, 4))
        assertEquals("9", (got[4] as CopilotEvent.Sheet).file?.id)
        assertNull((got[5] as CopilotEvent.Sheet).file)
        assertEquals(CopilotEvent.Error("Oh"), got[6])
        assertEquals(CopilotEvent.Done, got[7])
    }

    // History

    @Test fun `the sheet line comes off earlier answers`() {
        assertEquals("Here you go." to listOf("Brenda flashcards"), CopilotHistory.split("Here you go.\n\n(Sheet made: Brenda flashcards)\n"))
        assertEquals("" to listOf("A (part 1)", "B"), CopilotHistory.split("(Sheet made: A (part 1))\n(Sheet made: B)"))
        assertEquals("I (Sheet made: X) said" to emptyList<String>(), CopilotHistory.split("I (Sheet made: X) said"))
        assertEquals("(Sheet made: X)\nThen more" to emptyList<String>(), CopilotHistory.split("(Sheet made: X)\nThen more"))
    }

    // The page picture

    @Test fun `a page picture never goes over the limit`() {
        val tried = mutableListOf<Pair<Int, Int>>()
        val url = PageImage.dataUrl(limit = 1000) { edge, q -> tried += edge to q; ByteArray(edge) }
        assertEquals(1024 to 60, tried.first())
        assertEquals(512, tried.last().first)
        assertTrue(url!!.startsWith("data:image/jpeg;base64,") && url.length <= 1000)
        assertNull(PageImage.dataUrl(limit = 500) { _, _ -> ByteArray(5000) })
        assertNull(PageImage.dataUrl { _, _ -> null })
        assertTrue(PageImage.dataUrl { _, _ -> ByteArray(1_124_980) }!!.length <= 1_500_000)
    }

    // The conversation

    private class Fake : CopilotService {
        var cards: () -> List<CopilotCard> = { emptyList() }
        var messages = listOf<CopilotMessage>()
        var files = listOf<CopilotFile>()
        var exists = true
        var reply: Flow<CopilotEvent> = flow { emit(CopilotEvent.Delta("Hi")); emit(CopilotEvent.Done) }
        val asked = mutableListOf<CopilotQuestion>()
        override suspend fun cards() = cards.invoke()
        override suspend fun messages() = messages
        override suspend fun files() = files
        override suspend fun bookExists() = exists
        override fun ask(question: CopilotQuestion): Flow<CopilotEvent> { asked += question; return reply }
    }

    private val fake = Fake()
    private var clock = Instant.parse("2026-12-25T18:00:00Z")
    private var page = PageContext(3, 16, "Down by the bulrushes")
    private fun TestScope.chat() =
        CopilotChat(fake, "Brenda", CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)), { page }) { clock }

    private val old = listOf(
        CopilotMessage("1", "user", "Who is Brenda?", "2026-12-24T18:01:02.123Z"),
        CopilotMessage("2", "assistant", "A duck.\n\n(Sheet made: Cards)", "2026-12-24T18:01:06+00:00"),
    )
    private val made = CopilotFile("f1", title = "Cards", createdAt = "2026-12-24T18:01:05Z")
    private val stray = CopilotFile("f2", title = "Older", createdAt = "2026-11-01T18:01:05Z")

    @Test fun `opens as a new chat and only offers a review when there is one`() = runTest {
        assertFalse(chat().state.value.hasEarlier)
        fake.messages = old
        val c = chat()
        assertTrue(c.state.value.hasEarlier)
        assertTrue(c.state.value.items.isEmpty())
        assertFalse(c.state.value.reviewing)
        // A message from this very chat is not an earlier one.
        fake.messages = listOf(CopilotMessage("3", "user", "Now", "2026-12-25T18:00:01Z"))
        assertFalse(chat().state.value.hasEarlier)
    }

    @Test fun `since is sent for a new chat, left out while reviewing, and moves on for the next`() = runTest {
        fake.messages = old
        fake.files = listOf(made, stray)
        val c = chat()
        c.send("  One  ")
        assertEquals("One", fake.asked[0].question)
        assertEquals("2026-12-25T18:00:00Z", fake.asked[0].since)
        assertEquals("Down by the bulrushes", fake.asked[0].pageText)

        c.review()
        assertTrue(c.state.value.reviewing)
        assertEquals(
            listOf("Sheets you made earlier:", "Who is Brenda?", "A duck.", "One", "Hi"), c.state.value.items.map { it.text },
        )
        assertEquals(listOf("f2"), c.state.value.items[0].files.map { it.id })
        assertEquals(listOf("f1"), c.state.value.items[2].files.map { it.id })
        page = PageContext(4, 16, "Next page")
        c.send("Two")
        assertNull(fake.asked[1].since)
        assertEquals(4, fake.asked[1].page)

        clock = clock.plusSeconds(60)
        c.newChat()
        assertTrue(c.state.value.items.isEmpty())
        assertFalse(c.state.value.reviewing)
        c.send("Three")
        assertEquals("2026-12-25T18:01:00Z", fake.asked[2].since)
    }

    @Test fun `one question at a time, and leaving a chat cancels it`() = runTest {
        var cancelled = false
        fake.reply = flow {
            emit(CopilotEvent.Delta("Thinking"))
            try { awaitCancellation() } finally { cancelled = true }
        }
        val c = chat()
        c.send("One")
        c.send("Two")
        assertEquals(1, fake.asked.size)
        assertTrue(c.state.value.asking && c.state.value.items.last().busy)
        c.newChat()
        assertTrue(cancelled)
        assertFalse(c.state.value.asking)
        assertTrue(c.state.value.items.isEmpty())
    }

    @Test fun `answers, sheets and exactly one announcement`() = runTest {
        fake.reply = flow {
            emit(CopilotEvent.Delta("Here "))
            emit(CopilotEvent.Sheet("a", null, made))
            emit(CopilotEvent.Sheet("b", null, null))
            emit(CopilotEvent.Unknown)
            emit(CopilotEvent.Delta("you go."))
            emit(CopilotEvent.Done)
        }
        val c = chat()
        c.send("Cards please")
        val s = c.state.value
        assertEquals("Here you go.", s.items.last().text)
        assertEquals(listOf(made), s.items.last().files)
        assertNull(s.items.last().problem)
        assertEquals(1, s.finished)
        c.removeSheet("f1")
        assertTrue(c.state.value.items.last().files.isEmpty())
    }

    private fun TestScope.failing(reply: Flow<CopilotEvent>): ChatItem {
        fake.reply = reply
        return chat().run { send("Q"); assertFalse(state.value.asking); assertEquals(0, state.value.finished); state.value.items.last() }
    }

    @Test fun `every failure reads as written`() = runTest {
        fun refused(status: Int, message: String = "") = flow<CopilotEvent> { throw ApiException(status, "x", message) }
        failing(flow { emit(CopilotEvent.Delta("Half")) }).let {
            assertEquals("Half", it.text); assertEquals("Copilot lost connection. Please try again.", it.problem); assertTrue(it.canRetry)
        }
        failing(flow { emit(CopilotEvent.Delta("Half")); throw IOException() }).let {
            assertEquals("Copilot lost connection. Please try again.", it.problem); assertTrue(it.canRetry)
        }
        failing(flow { emit(CopilotEvent.Error("Broke")) }).let { assertEquals("Broke", it.problem); assertTrue(it.canRetry) }
        for (status in listOf(429, 502)) failing(refused(status)).let {
            assertEquals("Copilot is busy right now. Please try again in a moment.", it.problem); assertTrue(it.canRetry)
        }
        failing(refused(503)).let {
            assertEquals("Copilot isn't set up yet - ask the site owner to finish setup.", it.problem); assertFalse(it.canRetry)
        }
        failing(refused(400, "bad page")).let {
            assertEquals("Copilot couldn't answer just now. Please try again.", it.problem); assertFalse(it.canRetry)
        }
        failing(flow { throw IOException() }).let {
            assertEquals("Copilot couldn't answer just now. Please try again.", it.problem); assertTrue(it.canRetry)
        }
    }

    @Test fun `trying again asks once more in the same place`() = runTest {
        fake.reply = flow { throw ApiException(429, "copilot_busy", "") }
        val c = chat()
        c.send("Q")
        assertEquals(1, fake.asked.size) // Nothing is retried by itself.
        fake.reply = flow { emit(CopilotEvent.Delta("A")); emit(CopilotEvent.Done) }
        c.retry()
        assertEquals(listOf("Q", "Q"), fake.asked.map { it.question })
        assertEquals(listOf("Q", "A"), c.state.value.items.map { it.text })
        c.retry()
        assertEquals(2, fake.asked.size)
    }

    @Test fun `standard cards stand in, and a missing route is not a missing book`() = runTest {
        fake.cards = { throw ApiException(404, "not_found", "No such API route.") }
        chat().state.value.let {
            assertEquals("Make me a recap of Brenda so far", it.cards!![2].prompt)
            assertFalse(it.gone)
        }
        fake.exists = false
        assertTrue(chat().state.value.gone)
    }

    @Test fun `offline sends nothing and coming back asks for cards again`() = runTest {
        fake.cards = { throw IOException() }
        val c = chat()
        c.setOnline(false)
        c.send("Q")
        assertTrue(fake.asked.isEmpty())
        fake.cards = { listOf(CopilotCard("ask", "Why?", "Why?")) }
        c.setOnline(true)
        assertEquals("Why?", c.state.value.cards!!.single().label)
    }

    @Test fun `sheet file names are safe`() {
        assertEquals("a b.pdf", CopilotFile("1", filename = "a/b.pdf").safeFilename)
        assertEquals("etc passwd.pdf", CopilotFile("1", filename = "../etc/passwd").safeFilename.replace(Regex(" +"), " ").trim())
        assertEquals("Copilot sheet.pdf", CopilotFile("1").safeFilename)
    }

    // Markdown

    @Test fun `markdown becomes blocks`() {
        val b = Markdown.parse("## Hi *you*\nOne **bold** and\nnext\n\n- a\n  - b\n1. c\n> q\n> r\n\n---\n| A | B |\n|---|---|\n| 1 | 2 |\n```\nx * y\n```")
        assertEquals(MarkdownBlock.Heading(2, listOf(Run("Hi "), Run("you", italic = true))), b[0])
        assertEquals(MarkdownBlock.Paragraph(listOf(Run("One "), Run("bold", bold = true), Run(" and next"))), b[1])
        assertEquals(MarkdownBlock.Item(0, "•", listOf(Run("a"))), b[2])
        assertEquals(1, (b[3] as MarkdownBlock.Item).depth)
        assertEquals("1.", (b[4] as MarkdownBlock.Item).marker)
        assertEquals(MarkdownBlock.Quote(listOf(Run("q\nr"))), b[5])
        assertEquals(MarkdownBlock.Rule, b[6])
        assertEquals(2, (b[7] as MarkdownBlock.Table).rows.size)
        assertEquals(MarkdownBlock.Code("x * y"), b[8])
    }

    @Test fun `half-arrived and odd markdown stays readable`() {
        assertEquals(listOf(Run("3 * 4 * 5 = 60, snake_case_name")), Markdown.inline("3 * 4 * 5 = 60, snake_case_name"))
        assertEquals(listOf(Run("an **unfinished")), Markdown.inline("an **unfinished"))
        assertEquals(listOf(Run("see the site")), Markdown.inline("see [the site](https://x.invalid)"))
        assertEquals(listOf(Run("both", bold = true, italic = true)), Markdown.inline("***both***"))
        assertEquals("Hi\nbold", Markdown.plain("# Hi\n**bold**"))
        for (s in listOf("*", "**", "`", "[", "\\", "|", "***", "~~", "> ", "- ", "#", "![", "_", "a*")) Markdown.parse(s)
    }

    @Test fun `EPUB text comes without its tags`() {
        assertEquals(
            "One\nTom & “Jo” 😀 é\nend",
            EpubBook.plainText("<html><head><title>T</title></head><body><h1>One</h1><style>p{}</style>\n<p>Tom &amp; <b>&ldquo;Jo&rdquo;</b> &#128512; &#xe9;</p><!-- <p>no</p> -->end</body></html>"),
        )
    }
}
