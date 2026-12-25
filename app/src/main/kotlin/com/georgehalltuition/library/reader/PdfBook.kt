package com.georgehalltuition.library.reader

import android.graphics.Bitmap
import android.graphics.Color
import io.legere.pdfiumandroid.PdfDocument
import io.legere.pdfiumandroid.PdfiumCore
import io.legere.pdfiumandroid.PdfiumSource
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Pages that can be drawn at any size. */
interface PageSource {
    val pageCount: Int
    /** Width divided by height. */
    suspend fun aspect(page: Int): Float
    suspend fun render(page: Int, width: Int, height: Int): Bitmap?
    /** The words on the page, if it has any that aren't part of a picture. */
    suspend fun text(page: Int): String = ""
}

/**
 * A PDF read straight from a byte array through PDFium's custom-document callback.
 * (Android's own PdfRenderer needs a file descriptor, so it can't be used.)
 */
class PdfBook private constructor(
    private val bytes: ByteArray,
    private val document: PdfDocument,
    override val pageCount: Int,
) : PageSource {
    private val lock = Mutex() // PDFium is not thread-safe.
    private var closed = false

    override suspend fun aspect(page: Int): Float = use {
        document.openPage(page)?.use { p ->
            val w = p.getPageWidthPoint()
            val h = p.getPageHeightPoint()
            if (w > 0 && h > 0) w.toFloat() / h else null
        }
    } ?: DEFAULT_ASPECT

    override suspend fun render(page: Int, width: Int, height: Int): Bitmap? = use {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        document.openPage(page)?.use { it.renderPageBitmap(bitmap, 0, 0, width, height, true, false, 0, 0) }
        bitmap
    }

    override suspend fun text(page: Int): String = use {
        document.openPage(page)?.use { p ->
            p.openTextPage().use { t ->
                val count = t.textPageCountChars()
                if (count > 0) t.textPageGetText(0, count) else null
            }
        }
    }.orEmpty().replace("\u0000", "")

    private suspend fun <T> use(block: () -> T?): T? = withContext(Dispatchers.IO) {
        lock.withLock { if (closed) null else block() }
    }

    /** Waits for any page being drawn, then releases the document and wipes the bytes. */
    fun close(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO + NonCancellable) {
            lock.withLock {
                if (!closed) {
                    closed = true
                    document.close()
                    bytes.fill(0)
                }
            }
        }
    }

    private class MemorySource(private val bytes: ByteArray) : PdfiumSource {
        override val length: Long get() = bytes.size.toLong()

        override fun read(position: Long, buffer: ByteArray, size: Int): Int {
            if (position < 0 || position >= bytes.size) return 0
            val n = minOf(size.toLong(), buffer.size.toLong(), bytes.size - position).toInt()
            bytes.copyInto(buffer, 0, position.toInt(), position.toInt() + n)
            return n
        }

        override fun close() = Unit
    }

    companion object {
        private const val DEFAULT_ASPECT = 0.707f

        suspend fun open(bytes: ByteArray): PdfBook = withContext(Dispatchers.IO) {
            val document = PdfiumCore().newDocument(MemorySource(bytes))
            val count = document.getPageCount()
            if (count <= 0) {
                document.close()
                throw IOException("Empty document")
            }
            PdfBook(bytes, document, count)
        }
    }
}
