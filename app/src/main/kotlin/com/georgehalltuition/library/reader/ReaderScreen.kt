package com.georgehalltuition.library.reader

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.georgehalltuition.library.core.Book
import com.georgehalltuition.library.core.PageLayout
import com.georgehalltuition.library.core.SpreadPreference
import com.georgehalltuition.library.core.Spreads
import com.georgehalltuition.library.data.UserLibrary
import com.georgehalltuition.library.ui.BookFacts
import com.georgehalltuition.library.ui.SendBookRoute
import kotlinx.coroutines.delay

/** Display choices for this device. Nothing personal, so plain preferences are fine. */
data class ReaderLook(val dark: Boolean, val layout: PageLayout, val textZoom: Int) {
    fun save(context: Context) = prefs(context).edit {
        putBoolean("dark", dark)
        putString("layout", layout.name)
        putInt("zoom", textZoom)
    }

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("reader", Context.MODE_PRIVATE)

        fun load(context: Context, systemDark: Boolean) = prefs(context).let { p ->
            ReaderLook(
                p.getBoolean("dark", systemDark),
                runCatching { PageLayout.valueOf(p.getString("layout", null)!!) }.getOrDefault(PageLayout.AUTO),
                p.getInt("zoom", 100),
            )
        }
    }
}

@Composable
fun ReaderScreen(model: ReaderViewModel, library: UserLibrary?, retry: () -> Unit, close: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val book by model.book.collectAsStateWithLifecycle()
    val page by model.page.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    var look by remember { mutableStateOf(ReaderLook.load(context, systemDark)) }
    var bars by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    val canSend = library?.me?.collectAsStateWithLifecycle()?.value?.canSendBooks == true

    SystemBars(visible = bars, darkContent = !look.dark)
    // The bar leaves by itself once reading is under way.
    SideEffect {
        model.barsShown = bars
        model.typing = sending
    }
    val showing = (state is ReaderState.Pdf || state is ReaderState.Epub) && page.second > 0
    LaunchedEffect(showing) {
        if (showing) {
            delay(3500)
            bars = false
        }
    }

    ReaderFrame(
        book = book,
        page = page,
        look = look,
        barsVisible = bars || state is ReaderState.Loading || state is ReaderState.Failed,
        canSend = canSend,
        isEpub = state is ReaderState.Epub,
        onLook = { look = it; it.save(context) },
        onSend = { sending = true },
        onBack = close,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val preference = SpreadPreference.parse(book?.defaultSpreadMode)
            val double = Spreads.useDouble(look.layout, maxWidth > maxHeight && maxWidth >= 600.dp, preference)
            when (val s = state) {
                is ReaderState.Loading -> Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (s.progress > 0f) CircularProgressIndicator(progress = { s.progress }) else CircularProgressIndicator()
                    Text("Opening book…", Modifier.padding(top = 16.dp), color = ink(look.dark))
                }
                is ReaderState.Failed -> Column(
                    Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(s.message, textAlign = TextAlign.Center, color = ink(look.dark))
                    Button(retry, Modifier.padding(top = 20.dp)) { Text("Try again") }
                }
                is ReaderState.Pdf -> PdfReader(
                    s.pages, page.first, double, preference.coverAlone, look.dark, model.turns,
                    onPage = model::pdfPage, onTapMiddle = { bars = !bars },
                )
                is ReaderState.Epub -> EpubReader(s, model, EpubStyle(look.dark, double, look.textZoom)) { bars = !bars }
            }
        }
    }

    val current = book
    if (sending && library != null && current != null) {
        BackHandler { sending = false }
        SendBookRoute(library, current.id, done = { sending = false })
    }
}

@Composable
private fun EpubReader(state: ReaderState.Epub, model: ReaderViewModel, style: EpubStyle, onTapMiddle: () -> Unit) {
    var view by remember { mutableStateOf<EpubPageView?>(null) }
    LaunchedEffect(view) {
        val v = view ?: return@LaunchedEffect
        model.turns.collect { v.turn(if (it == Turn.NEXT) 1 else -1) }
    }
    var place by remember { mutableStateOf(state.chapter to state.fraction) }
    var attempt by remember { mutableIntStateOf(0) }
    key(attempt) {
        AndroidView(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 22.dp, vertical = 20.dp),
            factory = { context ->
                EpubPageView(context, state.content, place.first, place.second, style).also {
                    it.onPosition = { chapter, fraction ->
                        place = chapter to fraction
                        model.epubPosition(state.content, chapter, fraction)
                    }
                    it.onGone = { attempt++ }
                    view = it
                }
            },
            update = {
                it.onTapMiddle = onTapMiddle
                it.setStyle(style)
            },
            onRelease = { it.release() },
        )
    }
}

private fun contrast(a: Color, b: Color): Float =
    (maxOf(a.luminance(), b.luminance()) + .05f) / (minOf(a.luminance(), b.luminance()) + .05f)

private fun ink(dark: Boolean) = if (dark) Color(0xFFE4DFD3) else Color(0xFF1F1C17)

/** The reader's bars and menus around [content]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderFrame(
    book: Book?,
    page: Pair<Int, Int>,
    look: ReaderLook,
    barsVisible: Boolean,
    canSend: Boolean,
    isEpub: Boolean,
    onLook: (ReaderLook) -> Unit,
    onSend: () -> Unit,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    var info by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val paper = Color(if (look.dark) EpubPageView.DARK_PAPER else EpubPageView.LIGHT_PAPER)
    val bar = if (look.dark) Color(0xF21B2029) else Color(0xF2FFFFFF)

    Box(Modifier.fillMaxSize().background(paper)) {
        content()
        AnimatedVisibility(barsVisible || menu, Modifier.align(Alignment.TopCenter), fadeIn(), fadeOut()) {
            TopAppBar(
                title = {
                    Text(
                        book?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton({ info = true }, enabled = book != null) { Icon(Icons.Outlined.Info, "About this book") }
                    if (canSend) IconButton(onSend) { Icon(Icons.AutoMirrored.Outlined.Send, "Send book") }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Outlined.Tune, "Display") }
                        LookMenu(menu, look, isEpub, onLook) { menu = false }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = bar, titleContentColor = ink(look.dark),
                    navigationIconContentColor = ink(look.dark), actionIconContentColor = ink(look.dark),
                ),
            )
        }
        AnimatedVisibility(
            barsVisible && page.second > 0, Modifier.align(Alignment.BottomCenter), fadeIn(), fadeOut(),
        ) {
            Surface(color = bar, contentColor = ink(look.dark)) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp, 12.dp)) {
                    LinearProgressIndicator(
                        progress = { page.first.toFloat() / page.second.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary.let { if (contrast(it, paper) >= 3f) it else ink(look.dark) },
                        trackColor = ink(look.dark).copy(alpha = .15f),
                        drawStopIndicator = {},
                    )
                    Text(
                        "Page ${page.first} of ${page.second}",
                        Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
    if (info && book != null) {
        ModalBottomSheet(onDismissRequest = { info = false }) {
            Column(Modifier.padding(24.dp, 0.dp, 24.dp, 36.dp)) {
                Text(book.title, style = MaterialTheme.typography.headlineSmall)
                if (book.authors.isNotEmpty()) Text(book.authorLine, Modifier.padding(top = 4.dp, bottom = 12.dp))
                BookFacts(book)
            }
        }
    }
}

@Composable
private fun LookMenu(open: Boolean, look: ReaderLook, isEpub: Boolean, onLook: (ReaderLook) -> Unit, close: () -> Unit) {
    DropdownMenu(open, close) {
        for ((label, dark) in listOf("Light" to false, "Dark" to true)) {
            Choice(label, look.dark == dark) { onLook(look.copy(dark = dark)) }
        }
        HorizontalDivider()
        for ((label, layout) in listOf(
            "Automatic layout" to PageLayout.AUTO, "Single page" to PageLayout.SINGLE, "Two pages" to PageLayout.DOUBLE,
        )) {
            Choice(label, look.layout == layout) { onLook(look.copy(layout = layout)) }
        }
        if (isEpub) {
            HorizontalDivider()
            DropdownMenuItem({ Text("Larger text") }, { onLook(look.copy(textZoom = (look.textZoom + 15).coerceAtMost(220))) })
            DropdownMenuItem({ Text("Smaller text") }, { onLook(look.copy(textZoom = (look.textZoom - 15).coerceAtLeast(70))) })
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, pick: () -> Unit) =
    DropdownMenuItem({ Text(label) }, pick, leadingIcon = { RadioButton(selected, onClick = null) })

@Composable
private fun SystemBars(visible: Boolean, darkContent: Boolean) {
    val window = LocalActivity.current?.window ?: return
    LaunchedEffect(visible, darkContent) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.isAppearanceLightStatusBars = darkContent
        controller.isAppearanceLightNavigationBars = darkContent
        if (visible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
