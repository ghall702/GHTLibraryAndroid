package com.georgehalltuition.library.copilot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.georgehalltuition.library.core.ApiException
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.CopilotChat
import com.georgehalltuition.library.core.CopilotFile
import com.georgehalltuition.library.core.CopilotService
import com.georgehalltuition.library.core.CopilotWords
import com.georgehalltuition.library.core.LibraryException
import com.georgehalltuition.library.core.PageContext
import com.georgehalltuition.library.core.PageImage
import com.georgehalltuition.library.data.CopilotSheets
import com.georgehalltuition.library.data.UserLibrary
import com.georgehalltuition.library.reader.PageSource
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SheetsState(
    /** Ids of sheets already on this device. */
    val ready: Set<String> = emptySet(),
    val downloading: Set<String> = emptySet(),
    /** This book's downloaded sheets, for when there is no connection. */
    val saved: List<CopilotFile> = emptyList(),
    val problem: String? = null,
)

/** Copilot, open over one book. Closing it stops everything it was doing. */
class CopilotSession(
    context: Context,
    private val library: UserLibrary,
    val book: Book,
    online: StateFlow<Boolean>,
    openingText: suspend () -> String?,
    onThePage: suspend () -> PageContext,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = CopilotSheets(context, library.me.value.id)
    private val service = library.api.copilot(book.id, openingText)

    private val _sheets = MutableStateFlow(SheetsState())
    val sheets: StateFlow<SheetsState> = _sheets.asStateFlow()

    val chat = CopilotChat(
        object : CopilotService by service {
            override suspend fun cards() = library.copilotCards[book.id]
                ?: service.cards().also { if (it.isNotEmpty()) library.copilotCards[book.id] = it }
        },
        book.title, scope, onThePage, library.api::libraryTime,
    )

    init {
        scope.launch { online.collect { chat.setOnline(it) } }
        scope.launch { listSaved() }
    }

    private suspend fun listSaved() {
        val saved = store.forBook(book.id)
        _sheets.update { it.copy(saved = saved, ready = saved.map { s -> s.id }.toSet()) }
    }

    /** Fetches the sheet unless it is already here, then calls [open] with it. */
    fun openSheet(sheet: CopilotFile, open: (CopilotFile) -> Unit) {
        if (sheet.id in _sheets.value.downloading) return
        scope.launch {
            if (store.has(sheet.id)) return@launch open(sheet)
            _sheets.update { it.copy(downloading = it.downloading + sheet.id, problem = null) }
            val problem = try {
                store.save(sheet.copy(bookId = book.id), library.api.copilotSheet(sheet.id))
                null
            } catch (e: ApiException) {
                if (e.status == 404) {
                    chat.removeSheet(sheet.id)
                    store.remove(sheet.id)
                    CopilotWords.SHEET_GONE
                } else {
                    FAILED
                }
            } catch (_: LibraryException) {
                FAILED
            } catch (_: IOException) {
                FAILED
            } finally {
                _sheets.update { it.copy(downloading = it.downloading - sheet.id) }
            }
            listSaved()
            _sheets.update { it.copy(problem = problem) }
            if (problem == null) open(sheet)
        }
    }

    fun problemSeen() = _sheets.update { it.copy(problem = null) }

    fun close() = scope.cancel()

    private companion object {
        const val FAILED = "That sheet couldn't be downloaded. Please try again."
    }
}

/** The open page or pages, side by side, drawn small. */
suspend fun picture(source: PageSource, pages: List<Int>): Bitmap? {
    if (pages.isEmpty()) return null
    val shapes = pages.map { source.aspect(it) }
    val height = minOf(1024f, 1024f / shapes.sum()).roundToInt().coerceAtLeast(1)
    val drawn = pages.zip(shapes).mapNotNull { (page, shape) ->
        source.render(page, (height * shape).roundToInt().coerceAtLeast(1), height)
    }
    if (drawn.size < 2) return drawn.firstOrNull()
    val both = Bitmap.createBitmap(drawn.sumOf { it.width }, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(both).apply { drawColor(Color.WHITE) }
    var x = 0f
    for (d in drawn) {
        canvas.drawBitmap(d, x, 0f, null)
        x += d.width
    }
    return both
}

fun Bitmap.asPageImage(): String? = PageImage.dataUrl { edge, quality ->
    val scale = minOf(1f, edge.toFloat() / maxOf(width, height))
    val sized = if (scale == 1f) this else Bitmap.createScaledBitmap(
        this, (width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1), true,
    )
    ByteArrayOutputStream().also { sized.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
}
