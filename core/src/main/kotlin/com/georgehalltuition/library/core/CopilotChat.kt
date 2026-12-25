package com.georgehalltuition.library.core

import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The library's Copilot calls for one book. */
interface CopilotService {
    suspend fun cards(): List<CopilotCard>
    suspend fun messages(): List<CopilotMessage>
    suspend fun files(): List<CopilotFile>
    fun ask(question: CopilotQuestion): Flow<CopilotEvent>
    /** Whether this person can still see the book at all. */
    suspend fun bookExists(): Boolean
}

object CopilotWords {
    const val BUSY = "Copilot is busy right now. Please try again in a moment."
    const val BROKE_OFF = "Copilot lost connection. Please try again."
    const val FAILED = "Copilot couldn't answer just now. Please try again."
    const val UNAVAILABLE = "Copilot isn't set up yet - ask the site owner to finish setup."
    const val SHEET_GONE = "That sheet isn't available any more."
}

data class ChatItem(
    val id: Long,
    val fromPupil: Boolean,
    val text: String = "",
    val files: List<CopilotFile> = emptyList(),
    /** Still being written. */
    val busy: Boolean = false,
    val problem: String? = null,
    val canRetry: Boolean = false,
)

data class ChatState(
    val startedAt: Instant,
    val reviewing: Boolean = false,
    val items: List<ChatItem> = emptyList(),
    /** Null while Copilot is still thinking of some. */
    val cards: List<CopilotCard>? = null,
    val hasEarlier: Boolean = false,
    val asking: Boolean = false,
    val online: Boolean = true,
    /** The book has gone, so there is nothing left to talk about. */
    val gone: Boolean = false,
    /** How many answers have finished, so each is announced exactly once. */
    val finished: Int = 0,
)

/**
 * One visit to Copilot about one book. The thread lives here and nowhere else:
 * the library keeps the conversation, and nothing is written to this device.
 */
class CopilotChat(
    private val service: CopilotService,
    private val title: String,
    private val scope: CoroutineScope,
    /** Read when a question is sent, not when Copilot was opened. */
    private val context: suspend () -> PageContext,
    private val now: () -> Instant = Instant::now,
) {
    private val _state = MutableStateFlow(ChatState(now()))
    val state: StateFlow<ChatState> = _state.asStateFlow()

    private var earlier: List<CopilotMessage> = emptyList()
    private var files: List<CopilotFile> = emptyList()
    private var asking: Job? = null
    private var ids = 0L

    init {
        loadCards()
        loadEarlier()
    }

    private fun loadCards() = scope.launch {
        val cards = try {
            service.cards()
        } catch (e: IOException) {
            emptyList()
        } catch (e: LibraryException) {
            checkGone(e)
            emptyList()
        }
        _state.update { it.copy(cards = cards.ifEmpty { CopilotCard.standard(title) }) }
    }

    private fun loadEarlier() = scope.launch {
        try {
            val messages = service.messages()
            // Without the list of sheets the words still show.
            files = try { service.files() } catch (_: IOException) { files } catch (_: LibraryException) { files }
            earlier = messages
            _state.update { s -> if (s.reviewing) s else s.copy(hasEarlier = before(s.startedAt).isNotEmpty()) }
        } catch (_: IOException) {
        } catch (e: LibraryException) {
            checkGone(e)
        }
    }

    private fun before(start: Instant) =
        earlier.filter { m -> CopilotHistory.time(m.createdAt)?.isBefore(start) ?: false }

    /** A missing route and a missing book look alike, so ask about the book before giving up on it. */
    private suspend fun checkGone(e: LibraryException) {
        if (e !is ApiException || !e.meansBookGone) return
        val exists = try { service.bookExists() } catch (_: IOException) { true } catch (_: LibraryException) { true }
        if (!exists) _state.update { it.copy(gone = true) }
    }

    fun setOnline(online: Boolean) {
        val was = _state.value.online
        _state.update { it.copy(online = online) }
        if (online && !was) {
            if (_state.value.items.isEmpty()) {
                _state.update { it.copy(cards = null) }
                loadCards()
            }
            loadEarlier()
        }
    }

    /** Brings back the earlier conversation; from now on questions carry it on. */
    fun review() {
        if (_state.value.reviewing || _state.value.asking) return
        val shown = before(_state.value.startedAt)
        val left = files.toMutableList()
        val items = shown.mapNotNull { m ->
            if (m.role == "user") return@mapNotNull ChatItem(++ids, true, m.content)
            val (text, titles) = CopilotHistory.split(m.content)
            val made = titles.mapNotNull { t -> nearest(left.filter { it.title == t }, m.createdAt)?.also(left::remove) }
            if (text.isBlank() && made.isEmpty()) null else ChatItem(++ids, false, text, made)
        }
        // Sheets from further back than the messages reach.
        val older = left.filter { f -> CopilotHistory.time(f.createdAt)?.isBefore(_state.value.startedAt) ?: true }
        val lost = if (older.isEmpty()) emptyList() else listOf(ChatItem(++ids, false, "Sheets you made earlier:", older))
        _state.update { it.copy(reviewing = true, items = lost + items + it.items) }
    }

    private fun nearest(files: List<CopilotFile>, at: String?): CopilotFile? {
        val time = CopilotHistory.time(at) ?: return files.firstOrNull()
        return files.minByOrNull { f ->
            CopilotHistory.time(f.createdAt)?.let { abs(ChronoUnit.MILLIS.between(it, time)) } ?: Long.MAX_VALUE
        }
    }

    fun newChat() {
        asking?.cancel()
        asking = null
        _state.update { it.copy(startedAt = now(), reviewing = false, items = emptyList(), asking = false) }
        loadEarlier()
    }

    fun send(typed: String) {
        val question = typed.trim().take(CopilotQuestion.MAX_QUESTION)
        val s = _state.value
        if (question.isEmpty() || s.asking || !s.online) return
        answer(question, s.items + ChatItem(++ids, true, question))
    }

    /** Asks the last question again in place of the answer that failed. */
    fun retry() {
        val s = _state.value
        if (s.asking || !s.online || s.items.lastOrNull()?.canRetry != true) return
        val items = s.items.dropLast(1)
        answer(items.lastOrNull { it.fromPupil }?.text ?: return, items)
    }

    private fun answer(question: String, before: List<ChatItem>) {
        var item = ChatItem(++ids, false, busy = true)
        _state.update { it.copy(items = before + item, asking = true) }

        fun show(change: ChatItem.() -> ChatItem) {
            item = item.change()
            _state.update { s -> s.copy(items = s.items.map { if (it.id == item.id) item else it }) }
        }

        asking = scope.launch {
            var problem: String? = CopilotWords.BROKE_OFF
            var retry = true
            var begun = false
            try {
                val page = context()
                val request = CopilotQuestion(
                    question, page.page, page.total,
                    page.text?.take(CopilotQuestion.MAX_PAGE_TEXT)?.takeIf { it.isNotBlank() },
                    page.image?.takeIf { it.length <= CopilotQuestion.MAX_IMAGE },
                    since = _state.value.run { if (reviewing) null else startedAt.toString() },
                )
                service.ask(request).collect { event ->
                    begun = true
                    when (event) {
                        is CopilotEvent.Delta -> show { copy(text = text + event.text) }
                        is CopilotEvent.Sheet -> event.file?.let { f -> show { copy(files = files + f) } }
                        is CopilotEvent.Error -> if (problem != null) problem = event.message ?: CopilotWords.BROKE_OFF
                        CopilotEvent.Done -> problem = null
                        CopilotEvent.Unknown -> Unit
                    }
                }
            } catch (_: IOException) {
                if (problem != null && !begun) problem = CopilotWords.FAILED
            } catch (e: LibraryException) {
                val status = (e as? ApiException)?.status
                retry = status == null || status == 429 || status >= 500 && status != 503
                problem = when (status) {
                    429, 502 -> e.message?.takeIf { it.isNotBlank() } ?: CopilotWords.BUSY
                    503 -> e.message?.takeIf { it.isNotBlank() } ?: CopilotWords.UNAVAILABLE
                    else -> CopilotWords.FAILED
                }
                checkGone(e)
            }
            show { copy(busy = false, problem = problem, canRetry = problem != null && retry) }
            _state.update { it.copy(asking = false, finished = it.finished + if (problem == null) 1 else 0) }
        }
    }

    /** Takes a sheet's card away, because the library no longer has it. */
    fun removeSheet(id: String) {
        files = files.filter { it.id != id }
        _state.update { s -> s.copy(items = s.items.map { i -> i.copy(files = i.files.filter { it.id != id }) }) }
    }
}
