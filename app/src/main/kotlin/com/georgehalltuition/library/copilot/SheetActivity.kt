package com.georgehalltuition.library.copilot

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.georgehalltuition.library.core.CopilotFile
import com.georgehalltuition.library.data.CopilotSheets
import com.georgehalltuition.library.data.SessionState
import com.georgehalltuition.library.libraryApp
import com.georgehalltuition.library.ui.Figtree
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One study sheet. It belongs to the pupil, so unlike a book it can be saved, shared and printed. */
class SheetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        val id = intent.getStringExtra(ID)
        val name = intent.getStringExtra(NAME) ?: "Copilot sheet.pdf"
        val title = intent.getStringExtra(TITLE).orEmpty()
        if (id == null) return finish()
        lifecycleScope.launch {
            libraryApp.session.state.collect {
                when (it) {
                    is SessionState.SignedIn -> {
                        val sheet = CopilotSheets(applicationContext, it.library.me.value.id).file(id)
                        if (withContext(Dispatchers.IO) { sheet.length() > 0 }) setContent { Sheet(sheet, title, name) } else finish()
                    }
                    is SessionState.SignedOut, is SessionState.Blocked -> finish()
                    else -> Unit
                }
            }
        }
    }

    @Composable
    private fun Sheet(file: File, title: String, name: String) {
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { to ->
            if (to != null) save(file, to)
        }
        SheetScreen(
            title, file, close = ::finish, share = { share(file, name) }, print = { print(file, name) },
            save = { runCatching { save.launch(name) }.onFailure { say("There’s no app on this device to save it with.") } },
        )
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun save(file: File, to: Uri) {
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(to, "w")?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
                } catch (_: IOException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
            say(if (saved) "Saved" else "The sheet couldn’t be saved. Please try again.")
        }
    }

    private fun share(file: File, name: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.sheets", file, name)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(name, uri)
        startActivity(Intent.createChooser(send, null))
    }

    private fun print(file: File, name: String) {
        val printing = getSystemService(PrintManager::class.java) ?: return say("Printing isn’t available on this device.")
        printing.print(name, SheetPrinter(file, name), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
    }

    companion object {
        private const val ID = "id"
        private const val NAME = "name"
        private const val TITLE = "title"

        fun open(context: Context, sheet: CopilotFile) = context.startActivity(
            Intent(context, SheetActivity::class.java).putExtra(ID, sheet.id)
                .putExtra(NAME, sheet.safeFilename).putExtra(TITLE, sheet.title),
        )
    }
}

/** Hands the library's own PDF to the printer untouched. */
private class SheetPrinter(private val file: File, private val name: String) : PrintDocumentAdapter() {
    override fun onLayout(
        old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal, done: LayoutResultCallback, extras: Bundle?,
    ) = done.onLayoutFinished(
        PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new,
    )

    override fun onWrite(pages: Array<out PageRange>?, to: ParcelFileDescriptor, cancel: CancellationSignal, done: WriteResultCallback) =
        try {
            FileOutputStream(to.fileDescriptor).use { out -> file.inputStream().use { it.copyTo(out) } }
            done.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (_: IOException) {
            done.onWriteFailed("The sheet couldn’t be printed.")
        }
}

/** Android's own PDF drawing, one page at a time as it allows. */
private class SheetPages(file: File) {
    private val renderer = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
    private val lock = Mutex()
    private var closed = false
    val count = renderer.pageCount

    suspend fun draw(index: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (closed) return@withLock null
            renderer.openPage(index).use { page ->
                val bitmap = Bitmap.createBitmap(width, (width.toLong() * page.height / page.width).toInt(), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    /** Waits for a page that is still being drawn. */
    fun close() {
        CoroutineScope(Dispatchers.IO).launch {
            lock.withLock {
                closed = true
                renderer.close()
            }
        }
    }
}

@Composable
fun SheetScreen(title: String, file: File, save: () -> Unit, share: () -> Unit, print: () -> Unit, close: () -> Unit) = AuroraTheme {
    val pages = remember(file) { runCatching { SheetPages(file) }.getOrNull() }
    DisposableEffect(pages) { onDispose { pages?.close() } }
    var zoom by remember { mutableFloatStateOf(1f) }
    Column(Modifier.fillMaxSize().aurora().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(
            Modifier.fillMaxWidth().background(Color.White.copy(alpha = .6f)).padding(4.dp, 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(close) { Icon(Icons.Outlined.Close, "Close", tint = Aurora.Ink) }
            Text(
                title, Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() }, Aurora.Ink, fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold, fontFamily = Figtree, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            IconButton(save) { Icon(Icons.Outlined.SaveAlt, "Save", tint = Aurora.Ink) }
            IconButton(share) { Icon(Icons.Outlined.Share, "Share", tint = Aurora.Ink) }
            IconButton(print) { Icon(Icons.Outlined.Print, "Print", tint = Aurora.Ink) }
        }
        Spacer(Modifier.fillMaxWidth().height(2.dp).background(Aurora.rainbow))
        if (pages == null) {
            Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) { Text("This sheet couldn’t be opened.", color = Aurora.Ink, fontFamily = Figtree) }
            return@Column
        }
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                // Two fingers zoom. One finger is left to scrolling.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 3f)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
            Alignment.TopCenter,
        ) {
            val shown = minOf(maxWidth, 720.dp)
            val sharp = with(LocalDensity.current) { ((shown - 32.dp) * (if (zoom > 1.2f) 2 else 1)).roundToPx() }.coerceIn(1, 2400)
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                LazyColumn(
                    Modifier.width(shown * zoom), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(pages.count) { index ->
                        val page by produceState<Bitmap?>(null, sharp) { pages.draw(index, sharp)?.let { value = it } }
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(page?.let { it.width.toFloat() / it.height } ?: .707f)
                                .shadow(8.dp).background(Color.White),
                            Alignment.Center,
                        ) {
                            page?.let { Image(it.asImageBitmap(), "Page ${index + 1} of ${pages.count}", Modifier.fillMaxSize()) }
                                ?: CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}
