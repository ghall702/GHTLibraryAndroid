package com.georgehalltuition.library.reader

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.copilot.CopilotSession
import com.georgehalltuition.library.copilot.asPageImage
import com.georgehalltuition.library.copilot.picture
import com.georgehalltuition.library.core.CopilotQuestion
import com.georgehalltuition.library.core.EpubBook
import com.georgehalltuition.library.core.LibraryException
import com.georgehalltuition.library.core.PageContext
import com.georgehalltuition.library.core.RecommendedLayout
import com.georgehalltuition.library.core.userMessage
import com.georgehalltuition.library.data.ProgressRow
import com.georgehalltuition.library.data.ReadingTracker
import com.georgehalltuition.library.data.SessionState
import com.georgehalltuition.library.data.UserLibrary
import com.georgehalltuition.library.libraryApp
import com.georgehalltuition.library.ui.LibraryTheme
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How long opening a book will wait to hear its best layout. */
private const val LAYOUT_WAIT = 6_000L

sealed interface ReaderState {
    data class Loading(val progress: Float) : ReaderState
    data class Failed(val message: String) : ReaderState
    class Pdf(val pages: PdfBook) : ReaderState
    class Epub(val content: EpubBook, val chapter: Int, val fraction: Float) : ReaderState
}

/** Holds the decrypted book for exactly as long as the reader is open. */
class ReaderViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<ReaderState>(ReaderState.Loading(0f))
    val state: StateFlow<ReaderState> = _state.asStateFlow()
    private val _book = MutableStateFlow<Book?>(null)
    val book: StateFlow<Book?> = _book.asStateFlow()
    /** One-based page and total. */
    private val _page = MutableStateFlow(1 to 0)
    val page: StateFlow<Pair<Int, Int>> = _page.asStateFlow()
    private val _library = MutableStateFlow<UserLibrary?>(null)
    val library: StateFlow<UserLibrary?> = _library.asStateFlow()

    val turns = MutableSharedFlow<Turn>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_LATEST)

    /** Pages chosen directly, which are shown without being turned. */
    val jumps = MutableSharedFlow<Int>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun jump(page: Int) {
        if (page == _page.value.first) return
        jumps.tryEmit(page)
        pdfPage(page)
    }

    val sound = PageSound(app)

    // Copilot

    private val _copilot = MutableStateFlow<CopilotSession?>(null)
    val copilot: StateFlow<CopilotSession?> = _copilot.asStateFlow()

    /** Set by the screen: the PDF pages on show, and a picture of the EPUB page. */
    var pagesShown: List<Int> = emptyList()
    var epubPicture: (() -> Bitmap?)? = null

    /** Always a new chat. */
    fun openCopilot() {
        val library = _library.value ?: return
        val book = _book.value ?: return
        if (_copilot.value != null) return
        val app = getApplication<Application>()
        _copilot.value = CopilotSession(app, library, book, app.libraryApp.online, ::openingText, ::onThePage)
    }

    /** Leaving also stops an answer that is still coming. */
    fun closeCopilot() {
        _copilot.value?.close()
        _copilot.value = null
    }

    private suspend fun openingText(): String = withContext(Dispatchers.Default) {
        val text = StringBuilder()
        when (val s = _state.value) {
            is ReaderState.Pdf -> for (i in 0 until minOf(12, s.pages.pageCount)) {
                if (text.length < 4000) text.append(s.pages.text(i)).append('\n')
            }
            is ReaderState.Epub -> for (i in 0 until minOf(8, s.content.spine.size)) {
                if (text.length < 4000) text.append(s.content.text(i, limit = 4000)).append('\n')
            }
            else -> Unit
        }
        text.toString().trim().take(4000)
    }

    /** The page the reader is on at this moment. Nothing here is ever written down. */
    private suspend fun onThePage(): PageContext {
        val (page, total) = _page.value
        val s = _state.value
        val text = when (s) {
            is ReaderState.Pdf -> pagesShown.map { s.pages.text(it) }.joinToString("\n\n").trim()
            is ReaderState.Epub -> withContext(Dispatchers.Default) { place?.let { (c, f) -> s.content.text(c, f) }.orEmpty() }
            else -> ""
        }
        val image = if (text.count { !it.isWhitespace() } >= CopilotQuestion.LITTLE_TEXT) null else try {
            when (s) {
                is ReaderState.Pdf -> picture(s.pages, pagesShown)
                is ReaderState.Epub -> epubPicture?.invoke()
                else -> null
            }?.let { withContext(Dispatchers.Default) { it.asPageImage() } }
        } catch (_: OutOfMemoryError) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            null // The question matters more than the picture.
        }
        return PageContext(page, total.takeIf { it > 0 }, text, image)
    }

    /** The library's layout for this book, if known by the time it opened. */
    var recommended: RecommendedLayout? = null
        private set

    private var session: ReadingTracker.Session? = null
    private var started = false

    /** Kept up to date by the screen, to decide what the keyboard does. */
    var barsShown = true
    var typing = false

    fun open(idOrSlug: String) {
        if (started) return
        started = true
        load(idOrSlug)
    }

    fun load(idOrSlug: String) {
        _state.value = ReaderState.Loading(0f)
        viewModelScope.launch {
            try {
                val library = getApplication<Application>().libraryApp.session.awaitLibrary() ?: return@launch
                _library.value = library
                val book = library.book(idOrSlug)
                _book.value = book
                if (!library.me.value.canOpenBooksInApp) {
                    _state.value = ReaderState.Failed("This account can’t open books in the app.")
                    return@launch
                }
                val online = getApplication<Application>().libraryApp.online.value
                val layout = async { withTimeoutOrNull(LAYOUT_WAIT) { library.layoutFor(book, online).await() } }
                val loaded = library.vault.load(book) { _state.value = ReaderState.Loading(it) }
                // Settled before the book shows, so pages never rearrange under someone's finger.
                recommended = layout.await()
                val saved = library.progressFor(book.id)
                val ready = withContext(Dispatchers.Default) {
                    if (loaded.format.equals("epub", ignoreCase = true)) {
                        val epub = EpubBook.parse(loaded.bytes)
                        loaded.bytes.fill(0)
                        ReaderState.Epub(epub, saved?.chapter ?: 0, saved?.fraction ?: 0f)
                    } else {
                        ReaderState.Pdf(PdfBook.open(loaded.bytes))
                    }
                }
                session = library.tracker.newSession(book.id)
                if (ready is ReaderState.Pdf) {
                    val total = ready.pages.pageCount
                    turnedTo((saved?.page ?: 1).coerceIn(1, total), total, 0, 0f)
                }
                _state.value = ready
            } catch (e: CancellationException) {
                throw e
            } catch (e: LibraryException) {
                _state.value = ReaderState.Failed(e.userMessage())
            } catch (e: EpubBook.InvalidEpubException) {
                _state.value = ReaderState.Failed(e.message!!)
            } catch (e: IOException) {
                _state.value = ReaderState.Failed(e.userMessage())
            } catch (e: OutOfMemoryError) {
                _state.value = ReaderState.Failed(e.userMessage())
            }
        }
    }

    fun pdfPage(page: Int) = turnedTo(page, _page.value.second, 0, 0f)

    private var place: Pair<Int, Float>? = null

    /** Called after every EPUB turn, and again whenever the text is laid out afresh. */
    fun epubPosition(content: EpubBook, chapter: Int, fraction: Float) {
        if (place == chapter to fraction) return
        place = chapter to fraction
        turnedTo(content.page(chapter, fraction), content.totalPages, chapter, fraction)
    }

    private fun turnedTo(page: Int, total: Int, chapter: Int, fraction: Float) {
        val book = _book.value ?: return
        _page.value = page to total
        session?.showPage(page, total)
        _library.value?.saveProgress(ProgressRow(book.id, page, total, chapter, fraction, System.currentTimeMillis()))
    }

    fun setVisible(visible: Boolean) = session?.setVisible(visible)

    override fun onCleared() {
        session?.close()
        closeCopilot()
        sound.release()
        when (val s = _state.value) {
            is ReaderState.Pdf -> s.pages.close(CoroutineScope(Dispatchers.IO))
            is ReaderState.Epub -> s.content.wipe()
            else -> Unit
        }
    }
}

class ReaderActivity : ComponentActivity() {
    private val model: ReaderViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, screen recording, casting, or preview in the app switcher.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        enableEdgeToEdge()

        val id = intent.getStringExtra(BOOK)
        if (id == null) {
            finish()
            return
        }
        lifecycleScope.launch {
            libraryApp.session.state.collect {
                if (it is SessionState.SignedOut || it is SessionState.Blocked) finish()
            }
        }
        model.open(id)
        setContent {
            val choice by libraryApp.looks.choice.collectAsStateWithLifecycle()
            LibraryTheme(choice.shown) {
                val library by model.library.collectAsStateWithLifecycle()
                ReaderScreen(model, library, retry = { model.load(id) }, close = ::finish)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.setVisible(true)
    }

    override fun onPause() {
        model.setVisible(false)
        super.onPause()
    }

    /** Keyboards, clickers and smartboard pens, before the views see them and move the focus instead. */
    @SuppressLint("RestrictedApi") // Activity's own method is public; only androidx's copy is marked.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            // A focused button would use up the first press just to let go of the focus.
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
            return true
        }
        val pageKey = event.keyCode == KeyEvent.KEYCODE_PAGE_DOWN || event.keyCode == KeyEvent.KEYCODE_PAGE_UP
        val turn = when (event.keyCode) {
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_SPACE -> Turn.NEXT
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_LEFT -> Turn.PREVIOUS
            else -> null
        }
        // While the bars show, arrows and space work their buttons.
        if (turn == null || model.typing || (model.barsShown && !pageKey)) return super.dispatchKeyEvent(event)
        // After a touch, Android keeps the first press for itself and passes on only its release.
        val pressed = event.action == KeyEvent.ACTION_DOWN
        if (pressed || heldKey != event.keyCode) model.turns.tryEmit(turn)
        heldKey = if (pressed) event.keyCode else 0
        return true
    }

    private var heldKey = 0

    companion object {
        private const val BOOK = "book"

        fun open(context: Context, idOrSlug: String) {
            context.startActivity(Intent(context, ReaderActivity::class.java).putExtra(BOOK, idOrSlug))
        }
    }
}
