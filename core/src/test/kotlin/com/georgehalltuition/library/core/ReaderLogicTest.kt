package com.georgehalltuition.library.core

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ReaderLogicTest {
    private fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()) } }
    }.toByteArray()

    private val container = "META-INF/container.xml" to
        """<container xmlns="urn:x"><rootfiles><rootfile full-path="OEBPS/book.opf"/></rootfiles></container>"""
    private val opf = "OEBPS/book.opf" to """<?xml version="1.0"?>
        <!DOCTYPE package SYSTEM "http://example.com/evil.dtd">
        <opf:package xmlns:opf="http://www.idpf.org/2007/opf"><opf:manifest>
        <opf:item id="a" href="text/one%20a.xhtml" media-type="application/xhtml+xml"/>
        <opf:item id="b" href="text/two.xhtml" media-type="application/xhtml+xml"/>
        <opf:item id="n" href="notes.xhtml" media-type="application/xhtml+xml"/></opf:manifest>
        <opf:spine><opf:itemref idref="a"/><opf:itemref idref="n" linear="no"/><opf:itemref idref="b"/></opf:spine></opf:package>"""

    private fun sample() = EpubBook.parse(zip(container, opf,
        "OEBPS/text/one a.xhtml" to "<html><head><title>x</title></head><body>${"a".repeat(6000)}</body></html>",
        "OEBPS/text/two.xhtml" to "<html><body>b</body></html>", "OEBPS/notes.xhtml" to "<html/>"))

    @Test fun `reads the spine in order`() {
        val b = sample()
        assertEquals(listOf("OEBPS/text/one a.xhtml", "OEBPS/text/two.xhtml"), b.spine)
        assertEquals(1, b.spineIndex("OEBPS/text/two.xhtml"))
        assertEquals("application/xhtml+xml", b.mimeType(b.spine[0]))
    }

    @Test fun `page numbers rise through the book`() {
        val b = sample()
        assertEquals(4, b.totalPages)
        assertEquals(listOf(1, 2, 3, 4), listOf(b.page(0, 0f), b.page(0, .5f), b.page(0, 1f), b.page(1, 0f)))
    }

    @Test fun `styles go into the head, creating one if needed`() {
        val b = sample()
        assertTrue(String(b.chapterHtml(b.spine[0], "p{}")!!).contains("p{}</style></head>"))
        assertTrue(String(b.chapterHtml(b.spine[1], "p{}")!!).startsWith("<html><head><meta"))
        assertNull(b.chapterHtml("missing", ""))
    }

    @Test fun `bad and oversized books fail cleanly`() {
        assertThrows(EpubBook.InvalidEpubException::class.java) { EpubBook.parse(ByteArray(50)) }
        assertThrows(EpubBook.InvalidEpubException::class.java) { EpubBook.parse(zip(container)) }
        assertThrows(EpubBook.InvalidEpubException::class.java) {
            EpubBook.parse(zip(container, opf, "big" to "x".repeat(100_000)), maxUnpacked = 50_000)
        }
    }

    @Test fun `links cannot climb out of the archive`() {
        assertEquals("a/c.css", EpubBook.resolve("../c.css#x", "a/b/d.html"))
        assertEquals("etc/passwd", EpubBook.resolve("../../../etc/passwd", "a/b"))
    }

    @Test fun `spreads`() {
        fun all(pages: Int, double: Boolean, cover: Boolean) =
            BookSpreads(pages, double, cover).let { b -> List(b.size, b::pages) }
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), all(3, double = false, cover = true))
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3)), all(4, double = true, cover = true))
        assertEquals(listOf(listOf(0, 1), listOf(2)), all(3, double = true, cover = false))
        val covered = BookSpreads(5, double = true, coverAlone = true)
        assertNull(covered.left(0))
        assertEquals(Leaf(front = 0, back = 1, leftUnder = null, rightUnder = 2), covered.leaf(0, next = true))
        assertEquals(covered.leaf(0, next = true), covered.leaf(1, next = false))
        assertEquals(Leaf(front = 2, back = null, leftUnder = null, rightUnder = 3), BookSpreads(5, false, false).leaf(3, next = false))
        for (page in 0 until 5) assertTrue(page in covered.pages(covered.of(page)))
        assertFalse(Spreads.useDouble(PageLayout.AUTO, true, SpreadPreference.parse("single")))
        assertTrue(Spreads.useDouble(PageLayout.AUTO, true, SpreadPreference.parse(null)))
        assertFalse(Spreads.useDouble(PageLayout.AUTO, false, SpreadPreference.parse("double")))
    }

    @Test fun `search ignores accents, case and word order`() {
        val books = listOf(Book("1", title = "Les Misérables", authors = listOf("Victor Hugo")),
            Book("2", title = "Algebra", shelves = listOf(Shelf("m", "Maths"))))
        assertEquals(listOf("1"), CatalogueSearch.filter(books, "hugo miserables").map { it.id })
        assertEquals(listOf("2"), CatalogueSearch.filter(books, "", "m").map { it.id })
        assertEquals(0, CatalogueSearch.filter(books, "algebra hugo").size)
    }
}
