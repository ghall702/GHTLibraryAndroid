package com.georgehalltuition.library.reader

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.ActionMode
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.georgehalltuition.library.core.EpubBook
import com.georgehalltuition.library.core.SwipeRules
import java.io.ByteArrayInputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

data class EpubStyle(val dark: Boolean, val double: Boolean, val textZoom: Int)

/**
 * Shows an EPUB a page at a time. Chapters are laid out in CSS columns and turned by scrolling
 * natively, so JavaScript stays off. Every request is answered from memory; nothing reaches
 * the network or the disk.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class EpubPageView(
    context: Context,
    private val book: EpubBook,
    startChapter: Int,
    startFraction: Float,
    private var style: EpubStyle,
) : WebView(context) {
    /** (chapter, fraction through the chapter), after every page turn. */
    var onPosition: (Int, Float) -> Unit = { _, _ -> }
    var onTapMiddle: () -> Unit = {}
    /** As a turn begins. Not for a turn past either end of the book. */
    var onTurn: () -> Unit = {}
    /** Android has stopped the process that draws this view, which can no longer be used. */
    var onGone: () -> Unit = {}

    private var chapter = startChapter.coerceIn(book.spine.indices)
    private var fraction = startFraction
    private var page = 0
    private var pages = 1
    private var ready = false
    /** Bumped on every load, so a slow layout can't act on a newer chapter. */
    private var generation = 0L

    private val density = resources.displayMetrics.density
    private var animator: ValueAnimator? = null
    private var tilting: ObjectAnimator? = null
    /** Dims the page slightly while it is tilted. */
    private val dim = ColorDrawable(0xFF000000.toInt()).apply { alpha = 0 }
    private var downX = 0f
    private var downY = 0f
    private var startScroll = 0
    private var dragging = false
    private var moved = false

    init {
        cameraDistance = 1800 * density
        foreground = dim
        // Otherwise it counts as WRAP_CONTENT, which makes 100vh zero, and a chapter never splits into pages.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            setGeolocationEnabled(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
            useWideViewPort = true
            setSupportZoom(false)
            builtInZoomControls = false
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = true
            textZoom = style.textZoom
        }
        isHorizontalScrollBarEnabled = false
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isLongClickable = false
        isHapticFeedbackEnabled = false
        setOnLongClickListener { true }
        setDownloadListener { _, _, _, _, _ -> }
        setBackgroundColor(if (style.dark) DARK_PAPER else LIGHT_PAPER)
        webViewClient = Client()
    }

    // No selection menu, so no copy, share or "process text".
    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? = null
    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? = null

    // Arrow and page keys belong to the reader, not to the web page.
    override fun dispatchKeyEvent(event: KeyEvent) = false

    fun setStyle(value: EpubStyle) {
        if (value == style) return
        style = value
        settings.textZoom = value.textZoom
        setBackgroundColor(if (value.dark) DARK_PAPER else LIGHT_PAPER)
        if (width > 0) load(chapter, fraction)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w > 0 && h > 0 && (w != ow || h != oh)) load(chapter, fraction)
    }

    private fun load(index: Int, at: Float) {
        animator?.cancel()
        chapter = index
        fraction = at
        ready = false
        generation++
        alpha = HIDDEN
        translationX = 0f
        loadUrl(url(book.spine[index]))
    }

    private fun url(path: String) =
        Uri.Builder().scheme("https").authority(HOST).path(path).build().toString()

    private fun measure() {
        val extent = computeHorizontalScrollRange()
        pages = ceil((extent - width * .1f) / width).toInt().coerceAtLeast(1)
    }

    /** Pages are a fraction of a pixel off the view's width; spreading the error stops drift. */
    private fun scrollFor(index: Int): Int {
        if (style.double) return index * width
        return (computeHorizontalScrollRange().toFloat() / pages * index).roundToInt()
    }

    private fun laidOut() {
        measure()
        page = (fraction * pages + .001f).toInt().coerceIn(0, pages - 1)
        scrollTo(scrollFor(page), 0)
        ready = true
        animate().alpha(1f).setDuration(120).start()
        report()
    }

    private fun report() {
        fraction = page.toFloat() / pages
        onPosition(chapter, fraction)
    }

    fun turn(by: Int) {
        if (!ready) return
        animator?.end() // A quick second turn counts too.
        measure()
        val target = page + by
        if (target < 0 && chapter == 0 || target >= pages && chapter == book.spine.lastIndex) return animateTo(page)
        onTurn()
        tilt(by)
        when {
            target in 0 until pages -> animateTo(target)
            target < 0 && chapter > 0 -> load(chapter - 1, 1f)
            else -> load(chapter + 1, 0f)
        }
    }

    /** The page lifts a little towards the reader from its far edge, and settles. */
    private fun tilt(by: Int) {
        tilting?.cancel()
        pivotX = if (by > 0) 0f else width.toFloat()
        pivotY = height / 2f
        val turned = Keyframe.ofFloat(.4f, if (by > 0) -9f else 9f).apply { interpolator = EASE_OUT }
        val flat = Keyframe.ofFloat(1f, 0f).apply { interpolator = EASE_OUT }
        val angle = PropertyValuesHolder.ofKeyframe(View.ROTATION_Y, Keyframe.ofFloat(0f, 0f), turned, flat)
        tilting = ObjectAnimator.ofPropertyValuesHolder(this, angle).apply {
            duration = TURN_MS
            interpolator = null
            addUpdateListener { dim.alpha = (abs(rotationY) / 9f * .06f * 255).roundToInt() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    rotationY = 0f
                    dim.alpha = 0
                }
            })
            start()
        }
    }

    /** What is on the page now, for a book whose pages are pictures. */
    fun picture(): Bitmap? {
        if (!ready || width <= 0 || height <= 0) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(-scrollX.toFloat(), -scrollY.toFloat())
        draw(canvas)
        return bitmap
    }

    private fun animateTo(target: Int) {
        val changed = target != page
        page = target
        translationX = 0f
        animator = ValueAnimator.ofInt(scrollX, scrollFor(target)).apply {
            duration = TURN_MS
            interpolator = EASE_OUT
            addUpdateListener { scrollTo(it.animatedValue as Int, 0) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    if (cancelled && ready) scrollTo(scrollFor(page), 0)
                }
            })
            start()
        }
        if (changed) report()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!ready) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.end()
                downX = event.x
                downY = event.y
                startScroll = scrollX
                dragging = false
                moved = false
                super.onTouchEvent(event)
            }
            MotionEvent.ACTION_MOVE -> {
                noticeMove(event)
                if (dragging) drag(event.x - downX)
            }
            MotionEvent.ACTION_UP -> {
                // A struggling device may report where a swipe ended and nothing in between.
                noticeMove(event)
                if (dragging) {
                    settle(event.x - downX, event.y - downY, event.eventTime - event.downTime)
                } else if (!moved) {
                    val onLink = hitTestResult.type == HitTestResult.SRC_ANCHOR_TYPE ||
                        hitTestResult.type == HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                    super.onTouchEvent(event)
                    if (!onLink) tapped(event.x)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelPageTouch(event)
                if (dragging) animateTo(page)
            }
        }
        return true
    }

    private fun noticeMove(event: MotionEvent) {
        val dx = event.x - downX
        val dy = event.y - downY
        if (moved || SwipeRules.isTap(dx / density, dy / density)) return
        moved = true
        dragging = abs(dx) > abs(dy)
        cancelPageTouch(event)
    }

    private fun cancelPageTouch(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        super.onTouchEvent(cancel)
        cancel.recycle()
    }

    /** The page follows the finger. At a chapter's end the whole page gives a little instead. */
    private fun drag(dx: Float) {
        val wanted = startScroll - dx
        val last = scrollFor(pages - 1)
        val scroll = wanted.coerceIn(0f, last.toFloat())
        scrollTo(scroll.roundToInt(), 0)
        translationX = (scroll - wanted) * .3f
    }

    private fun settle(dx: Float, dy: Float, elapsed: Long) {
        val go = SwipeRules.swipe(dx / density, dy / density, width / density, elapsed)
        if (go == 0) animateTo(page) else turn(go)
    }

    private fun tapped(x: Float) = when (val go = SwipeRules.tap(x, width.toFloat())) {
        0 -> onTapMiddle()
        else -> turn(go)
    }

    fun release() {
        generation++ // Nothing still waiting may touch this view now.
        ready = true
        onPosition = { _, _ -> }
        onTurn = {}
        animator?.cancel()
        tilting?.cancel()
        stopLoading()
        clearCache(true)
        destroy()
    }

    private fun css(): String {
        val ink = if (style.dark) "#e4dfd3" else "#1f1c17"
        val link = if (style.dark) "#9ec1ff" else "#1f549e"
        val columns = if (style.double) "column-width:calc(50vw - 28px)!important;column-gap:56px!important;"
        else "column-width:100vw!important;column-gap:0!important;"
        return """
            html{height:100vh!important;margin:0!important;padding:0!important}
            body{height:100vh!important;width:auto!important;max-width:none!important;margin:0!important;
              padding:0!important;box-sizing:border-box!important;position:static!important;
              $columns column-fill:auto!important;line-height:1.55;overflow-wrap:break-word}
            html,body{color:$ink!important;background:transparent!important}
            *{-webkit-user-select:none!important;user-select:none!important;-webkit-touch-callout:none!important}
            ${if (style.dark) "body *{color:$ink!important;background-color:transparent!important}" else ""}
            a,a *{color:$link!important}
            img,svg,video{max-width:100%!important;max-height:96vh!important;object-fit:contain;break-inside:avoid}
            pre{white-space:pre-wrap}table{max-width:100%}
        """.trimIndent()
    }

    private inner class Client : WebViewClient() {
        // Runs on a background thread.
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val path = request.url.takeIf { it.host == HOST }?.path?.trimStart('/')
            val type = path?.let { book.mimeType(it) }.orEmpty()
            val isPage = type == "application/xhtml+xml" || type == "text/html"
            val body = path?.let { if (isPage) book.chapterHtml(it, css()) else book.bytes(it) }
                ?: return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", HEADERS, ByteArrayInputStream(ByteArray(0)))
            val charset = if (isPage) "utf-8" else null
            return WebResourceResponse(type, charset, 200, "OK", HEADERS, ByteArrayInputStream(body))
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            // Links inside the book change chapter. Anything else goes nowhere.
            val path = request.url.takeIf { it.host == HOST }?.path?.trimStart('/')
            path?.let(book::spineIndex)?.let { load(it, 0f) }
            return true
        }

        // Without this, Android closes the whole app.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onGone()
            return true
        }

        override fun onPageFinished(view: WebView, url: String) {
            val current = generation
            // In case the callback below never comes.
            postDelayed({ if (current == generation && !ready) laidOut() }, 1_500)
            postVisualStateCallback(current, object : VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    // One more frame lets the scroll range catch up with the new layout.
                    postOnAnimation { if (requestId == generation && !ready) laidOut() }
                }
            })
        }
    }

    companion object {
        /** Not quite zero: a view that is fully transparent isn't drawn, so never reports being ready. */
        private const val HIDDEN = .01f
        private const val TURN_MS = 450L
        private val EASE_OUT = PathInterpolator(0f, 0f, .58f, 1f)
        private const val HOST = "book.invalid"
        private val HEADERS = mapOf(
            "Cache-Control" to "no-store",
            "Content-Security-Policy" to "default-src 'self' data:; style-src 'self' data: 'unsafe-inline'; " +
                "script-src 'none'; object-src 'none'; frame-src 'none'; form-action 'none'",
        )
        const val LIGHT_PAPER = 0xFFFCFAF5.toInt()
        const val DARK_PAPER = 0xFF14171D.toInt()
    }
}
