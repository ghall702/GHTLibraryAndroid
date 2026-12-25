package com.georgehalltuition.library.copilot

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.georgehalltuition.library.R
import com.georgehalltuition.library.core.ChatItem
import com.georgehalltuition.library.core.ChatState
import com.georgehalltuition.library.core.CopilotCard
import com.georgehalltuition.library.core.CopilotFile
import com.georgehalltuition.library.core.CopilotQuestion
import com.georgehalltuition.library.core.Markdown
import com.georgehalltuition.library.core.MarkdownBlock
import com.georgehalltuition.library.core.Run
import com.georgehalltuition.library.ui.Figtree
import kotlinx.coroutines.delay

/** Everything the screen can ask for. */
class CopilotActions(
    val send: (String) -> Unit = {},
    val retry: () -> Unit = {},
    val review: () -> Unit = {},
    val newChat: () -> Unit = {},
    val openSheet: (CopilotFile) -> Unit = {},
    val problemSeen: () -> Unit = {},
    val close: () -> Unit = {},
)

@Composable
fun CopilotRoute(session: CopilotSession, close: () -> Unit, bookGone: () -> Unit) {
    val state by session.chat.state.collectAsStateWithLifecycle()
    val sheets by session.sheets.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val actions = remember(session) {
        CopilotActions(
            session.chat::send, session.chat::retry, session.chat::review, session.chat::newChat,
            { sheet -> session.openSheet(sheet) { SheetActivity.open(context, it) } }, session::problemSeen, close,
        )
    }
    BackHandler(onBack = close)
    LaunchedEffect(state.gone) { if (state.gone) bookGone() }
    // Read out once, when the answer is whole.
    var announced by remember(session) { mutableStateOf(state.finished) }
    LaunchedEffect(state.finished) {
        if (state.finished > announced) {
            announced = state.finished
            state.items.lastOrNull()?.takeIf { !it.fromPupil }?.let { answer ->
                @Suppress("DEPRECATION") // Its replacement would speak while the words are still arriving.
                view.announceForAccessibility("Copilot: " + Markdown.plain(answer.text))
            }
        }
    }
    CopilotScreen(session.book.title, state, sheets, actions)
}

private val Column = 768.dp

@Composable
fun CopilotScreen(title: String, state: ChatState, sheets: SheetsState, actions: CopilotActions) = AuroraTheme {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    CompositionLocalProvider(LocalContentColor provides Aurora.Ink, LocalTextStyle provides TextStyle(fontFamily = Figtree)) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Aurora.Canvas)
                // Touches stop here and never reach the book underneath.
                .clickable(remember { MutableInteractionSource() }, null, enabled = true) {}
                .semantics { paneTitle = "Copilot" }.focusRequester(focus).focusTarget(),
        ) {
            val wide = maxWidth >= 768.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) Sidebar(state, actions)
                Box(Modifier.weight(1f).fillMaxHeight().aurora()) {
                    Column(
                        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
                    ) {
                        Header(title, wide, actions)
                        Thread(title, state, sheets, wide, actions, Modifier.weight(1f))
                        Composer(state, actions)
                    }
                    sheets.problem?.let { problem ->
                        LaunchedEffect(problem) {
                            delay(5000)
                            actions.problemSeen()
                        }
                        Snackbar(
                            Modifier.align(Alignment.BottomCenter).padding(16.dp).padding(bottom = 170.dp),
                            containerColor = Aurora.Ink, contentColor = Color.White,
                        ) { Text(problem) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Logo(size: Dp, modifier: Modifier = Modifier, label: String? = "Copilot") =
    Image(painterResource(R.drawable.copilot_logo), label, modifier.size(size))

@Composable
private fun Sidebar(state: ChatState, actions: CopilotActions) {
    Row(Modifier.width(256.dp).fillMaxHeight().background(Aurora.Canvas)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().background(Color.White.copy(alpha = .72f))
                .windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Logo(28.dp)
                Text("Ask Copilot", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            WhiteButton(Icons.Outlined.Add, "New chat", Aurora.Ink, Modifier.fillMaxWidth(), actions.newChat)
            Text(
                "THIS BOOK", Modifier.padding(top = 4.dp).semantics { heading(); contentDescription = "This book" },
                Aurora.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .08.em,
            )
            when {
                state.reviewing -> Muted("Showing your earlier chat.")
                state.hasEarlier -> ReviewButton(!state.asking, actions)
                else -> Muted("No earlier chats yet.")
            }
        }
        Spacer(Modifier.width(1.dp).fillMaxHeight().background(Aurora.Hairline))
    }
}

@Composable
private fun ReviewButton(enabled: Boolean, actions: CopilotActions) = WhiteButton(
    Icons.Outlined.History, "Review previous Copilot conversation", Aurora.Violet, Modifier.fillMaxWidth(), actions.review, enabled,
)

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, Aurora.Muted, fontSize = 13.sp)

@Composable
private fun WhiteButton(
    icon: ImageVector, label: String, tint: Color, modifier: Modifier = Modifier, press: () -> Unit, enabled: Boolean = true,
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.heightIn(min = 48.dp).clip(shape).background(Color.White)
            .border(1.dp, if (pressed) Aurora.Pressed else Aurora.Hairline, shape)
            .clickable(touch, null, enabled, role = Role.Button, onClick = press).padding(14.dp, 10.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint)
        Text(label, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Header(title: String, wide: Boolean, actions: CopilotActions) {
    Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .6f))) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp, 10.dp, 8.dp, 10.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            if (!wide) Logo(26.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    "Ask Copilot about this book", Modifier.semantics { heading() }, fontSize = 16.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(title, color = Aurora.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!wide) {
                Box(
                    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = actions.newChat),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "New chat",
                        Modifier.clip(CircleShape).background(Color.White).border(1.dp, Aurora.Hairline, CircleShape).padding(12.dp, 6.dp),
                        fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    )
                }
            }
            IconButton(actions.close) { Icon(Icons.Outlined.Close, "Close Copilot", tint = Aurora.Ink) }
        }
        Spacer(Modifier.fillMaxWidth().height(2.dp).background(Aurora.rainbow))
    }
}

@Composable
private fun Thread(
    title: String, state: ChatState, sheets: SheetsState, wide: Boolean, actions: CopilotActions, modifier: Modifier,
) {
    val list = rememberLazyListState()
    val last by rememberUpdatedState(state.items.lastOrNull())
    // Follows the newest words, unless someone has scrolled up to read something else.
    LaunchedEffect(Unit) {
        var item = last?.id
        var following = true
        snapshotFlow { last to (list.isScrollInProgress to list.canScrollForward) }.collect { (now, scroll) ->
            val (moving, more) = scroll
            if (now?.id != item) {
                item = now?.id
                following = true
            } else if (moving) {
                following = !more
            }
            if (following && more && !moving && now != null) list.scrollToItem(list.layoutInfo.totalItemsCount - 1, 100_000)
        }
    }
    LazyColumn(
        modifier.fillMaxWidth(), list,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!wide && state.hasEarlier && !state.reviewing) item("review") {
            Box(Modifier.widthIn(max = Column)) { ReviewButton(!state.asking, actions) }
        }
        if (!wide && state.reviewing) item("reviewing") {
            Muted("Showing your earlier chat.", Modifier.widthIn(max = Column).fillMaxWidth())
        }
        if (!state.online) item("offline") {
            Column(Modifier.widthIn(max = Column).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Words("Copilot needs an internet connection. Your downloaded sheets are still here.")
                sheets.saved.forEach { SheetCard(it, sheets, actions) }
            }
        }
        if (state.items.isEmpty() && state.online) {
            item("greeting") { Greeting(title, Modifier.widthIn(max = Column).fillMaxWidth()) }
            item("cards") {
                val cards = state.cards
                if (cards == null) Waiting("Copilot is reading the book to suggest questions…", Modifier.widthIn(max = Column).fillMaxWidth())
                else Cards(cards, if (wide) 3 else 1, actions, Modifier.widthIn(max = Column).fillMaxWidth())
            }
        }
        items(state.items, { it.id }) { Message(it, sheets, actions, Modifier.widthIn(max = Column).fillMaxWidth()) }
    }
}

@Composable
private fun Words(text: AnnotatedString, modifier: Modifier = Modifier) =
    Text(text, modifier, Aurora.Ink, fontSize = 14.sp, lineHeight = 22.sp)

@Composable
private fun Words(text: String, modifier: Modifier = Modifier) = Words(AnnotatedString(text), modifier)

@Composable
private fun Greeting(title: String, modifier: Modifier) {
    Row(modifier, Arrangement.spacedBy(12.dp)) {
        Logo(24.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Words(
                buildAnnotatedString {
                    append("Hi! I'm Copilot. I can help you with ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(title) }
                    append(". I can make:")
                },
            )
            for (line in listOf(
                "Flashcards (PDF)", "A summary or recap sheet", "Phonics sound sheets and key quotes",
                "Answers to your questions about the book",
            )) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Words("•", Modifier.padding(start = 6.dp).clearAndSetSemantics {})
                    Words(line)
                }
            }
            Words("Pick a button below or type your own question.")
        }
    }
}

@Composable
private fun Waiting(text: String, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), Aurora.Violet, 2.dp)
        Text(text, color = Aurora.Muted, fontSize = 14.sp)
    }
}

@Composable
private fun Cards(cards: List<CopilotCard>, across: Int, actions: CopilotActions, modifier: Modifier) {
    val icons = listOf(Icons.Outlined.Checklist, Icons.AutoMirrored.Outlined.MenuBook, Icons.Outlined.Layers)
    var made = 0
    val withIcons = cards.map { it to if (it.makes) icons[made++ % icons.size] else Icons.AutoMirrored.Outlined.HelpOutline }
    Column(modifier, Arrangement.spacedBy(12.dp)) {
        for (row in withIcons.chunked(across)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
                for ((card, icon) in row) QuestionCard(card, icon, Modifier.weight(1f).fillMaxHeight()) { actions.send(card.prompt) }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun QuestionCard(card: CopilotCard, icon: ImageVector, modifier: Modifier, press: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val shape = RoundedCornerShape(16.dp)
    val surface = if (card.makes) Modifier.glow(shape, pressed)
    else Modifier.clip(shape).background(Color.White).border(1.dp, if (pressed) Aurora.Pressed else Aurora.Hairline, shape)
    Row(
        modifier.heightIn(min = 80.dp).then(surface).clickable(touch, null, role = Role.Button, onClick = press).padding(16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                .background(if (card.makes) Color.White.copy(alpha = .25f) else Aurora.AskChip),
            Alignment.Center,
        ) { Icon(icon, null, Modifier.size(20.dp), if (card.makes) Color.White else Aurora.AskIcon) }
        Text(
            card.label, Modifier.weight(1f), if (card.makes) Color.White else Aurora.Ink,
            fontSize = 14.sp, lineHeight = 19.sp, fontWeight = if (card.makes) FontWeight.SemiBold else FontWeight.Medium, style = LocalTextStyle.current.copy(shadow = if (card.makes) Aurora.textShadow else null),
        )
    }
}

@Composable
private fun Message(item: ChatItem, sheets: SheetsState, actions: CopilotActions, modifier: Modifier) {
    if (item.fromPupil) {
        BoxWithConstraints(modifier) {
            val shape = RoundedCornerShape(16.dp)
            SelectionContainer(Modifier.align(Alignment.CenterEnd)) {
                Words(
                    item.text,
                    Modifier.widthIn(max = maxWidth * .85f).clip(shape).background(Color.White)
                        .border(1.dp, Aurora.Hairline, shape).padding(16.dp, 8.dp),
                )
            }
        }
        return
    }
    Row(modifier, Arrangement.spacedBy(12.dp)) {
        Logo(22.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
            if (item.busy && item.text.isEmpty()) Waiting("Copilot is thinking…")
            if (item.text.isNotEmpty()) SelectionContainer { Answer(item.text, item.busy) }
            item.files.forEach { SheetCard(it, sheets, actions) }
            item.problem?.let { problem ->
                Words(problem)
                if (item.canRetry) GlowPill("Try again", actions.retry)
            }
        }
    }
}

@Composable
private fun SheetCard(sheet: CopilotFile, sheets: SheetsState, actions: CopilotActions) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Color.White).border(1.dp, Aurora.Hairline, shape).padding(12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.FileDownload, null, Modifier.size(20.dp), Aurora.Violet)
        Column(Modifier.weight(1f)) {
            Text(
                sheet.title, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(sheet.label, color = Aurora.Muted, fontSize = 12.sp)
        }
        val open = sheet.id in sheets.ready
        GlowPill(if (open) "Open" else "Download PDF", { actions.openSheet(sheet) }, busy = sheet.id in sheets.downloading)
    }
}

@Composable
private fun GlowPill(label: String, press: () -> Unit, busy: Boolean = false) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    Box(
        Modifier.heightIn(min = 48.dp).clickable(touch, null, !busy, role = Role.Button, onClick = press)
            .semantics(mergeDescendants = true) { if (busy) contentDescription = "Downloading" },
        Alignment.Center,
    ) {
        Box(Modifier.glow(CircleShape, pressed, elevation = 4.dp).padding(16.dp, 8.dp), Alignment.Center) {
            Text(
                label, color = if (busy) Color.Transparent else Color.White, fontSize = 12.sp, lineHeight = 16.sp,
                fontWeight = FontWeight.Bold, maxLines = 1,
                style = LocalTextStyle.current.copy(shadow = if (busy) null else Aurora.textShadow),
            )
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), Color.White, 2.dp)
        }
    }
}

@Composable
private fun Composer(state: ChatState, actions: CopilotActions) {
    var text by rememberSaveable { mutableStateOf("") }
    val ready = text.isNotBlank() && !state.asking && state.online
    fun send() {
        if (!ready) return
        actions.send(text)
        text = ""
    }
    Column(Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(16.dp)
        Box(
            Modifier.widthIn(max = Column).fillMaxWidth()
                .shadow(12.dp, shape, ambientColor = Aurora.Violet, spotColor = Aurora.Violet)
                .background(Color.White, shape).border(2.dp, Aurora.rainbow, shape),
        ) {
            BasicTextField(
                text, { text = it.take(CopilotQuestion.MAX_QUESTION) },
                Modifier.fillMaxWidth().padding(16.dp, 14.dp, 60.dp, 14.dp)
                    .onPreviewKeyEvent {
                        // Enter sends; with Shift it starts a new line.
                        val enter = (it.key == Key.Enter || it.key == Key.NumPadEnter) && !it.isShiftPressed
                        if (enter && it.type == KeyEventType.KeyDown) send()
                        enter
                    }
                    .semantics { contentDescription = "Ask Copilot about this book" },
                enabled = state.online, minLines = 3, maxLines = 6,
                textStyle = TextStyle(Aurora.Ink, 15.sp, lineHeight = 21.sp, fontFamily = Figtree),
                cursorBrush = SolidColor(Aurora.Violet),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                decorationBox = { field ->
                    if (text.isEmpty()) {
                        Text(
                            "Ask about this page or book…", Modifier.clearAndSetSemantics {}, Aurora.Placeholder,
                            fontSize = 15.sp, lineHeight = 21.sp,
                        )
                    }
                    field()
                },
            )
            Box(
                Modifier.align(Alignment.BottomEnd).padding(4.dp).size(48.dp)
                    .clickable(remember { MutableInteractionSource() }, null, ready, role = Role.Button) { send() }
                    .clearAndSetSemantics {
                        contentDescription = "Send question"
                        role = Role.Button
                        if (!ready) disabled()
                        onClick { send(); true }
                    },
                Alignment.Center,
            ) {
                Box(Modifier.size(36.dp).glow(CircleShape, enabled = ready || state.asking, elevation = 4.dp), Alignment.Center) {
                    if (state.asking) CircularProgressIndicator(Modifier.size(18.dp), Color.White, 2.dp)
                    else Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(18.dp), Color.White)
                }
            }
        }
        Text(
            "Copilot can get things wrong. Check important answers against the book.", Modifier.padding(top = 8.dp),
            Aurora.Muted, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center,
        )
    }
}

/** An answer in Markdown. While words are arriving it is redrawn ten times a second at most. */
@Composable
private fun Answer(source: String, arriving: Boolean) {
    val latest by rememberUpdatedState(source)
    var shown by remember { mutableStateOf(source) }
    LaunchedEffect(arriving) {
        while (arriving) {
            shown = latest
            delay(100)
        }
    }
    val blocks = (if (arriving) shown else source).let { remember(it) { Markdown.parse(it) } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (block in blocks) when (block) {
            is MarkdownBlock.Paragraph -> Words(styled(block.text))
            is MarkdownBlock.Heading -> Text(
                styled(block.text), Modifier.padding(top = 4.dp).semantics { heading() },
                fontSize = when (block.level) { 1 -> 19.sp; 2 -> 17.sp; else -> 15.sp }, lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            is MarkdownBlock.Item -> Row(Modifier.padding(start = (block.depth * 16).dp), Arrangement.spacedBy(8.dp)) {
                Words(block.marker, Modifier.widthIn(min = 14.dp))
                Words(styled(block.text), Modifier.weight(1f))
            }
            is MarkdownBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                Spacer(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(Aurora.Pressed))
                Words(styled(block.text), Modifier.weight(1f))
            }
            is MarkdownBlock.Code -> Text(
                block.text, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = .8f)).padding(12.dp),
                fontSize = 13.sp, lineHeight = 19.sp, fontFamily = FontFamily.Monospace,
            )
            is MarkdownBlock.Table -> Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, Aurora.Hairline, RoundedCornerShape(8.dp)),
            ) {
                block.rows.forEachIndexed { i, row ->
                    if (i > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(Aurora.Hairline))
                    Row(Modifier.padding(10.dp, 6.dp), Arrangement.spacedBy(10.dp)) {
                        for (cell in row) Words(styled(if (i == 0) cell.map { it.copy(bold = true) } else cell), Modifier.weight(1f))
                    }
                }
            }
            MarkdownBlock.Rule -> Spacer(Modifier.fillMaxWidth().height(1.dp).background(Aurora.Hairline))
        }
    }
}

private fun styled(runs: List<Run>) = buildAnnotatedString {
    for (run in runs) withStyle(
        SpanStyle(
            fontWeight = if (run.bold) FontWeight.Bold else null,
            fontStyle = if (run.italic) FontStyle.Italic else null,
            fontFamily = if (run.code) FontFamily.Monospace else null,
            textDecoration = if (run.struck) TextDecoration.LineThrough else null,
        ),
    ) { append(run.text) }
}
