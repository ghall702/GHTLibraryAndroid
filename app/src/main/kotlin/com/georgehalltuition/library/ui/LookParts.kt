package com.georgehalltuition.library.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.georgehalltuition.library.core.Book

/** What the buttons at the top of a tab do. Set by [AppFrame]. */
class TopActions(val canSend: Boolean, val onSend: () -> Unit, val onSettings: () -> Unit)

val LocalTopActions = compositionLocalOf<TopActions?> { null }

/** Space scrolling screens leave at the end, so nothing hides behind the tabs. */
val LocalTabsHeight = compositionLocalOf { 0.dp }

/** Heading lettering in the current look; [size] is what it would be in a typical font. */
@Composable
fun lettering(size: Float, color: Color = Color.Unspecified): TextStyle {
    val look = LocalLook.current
    val s = look.style
    return TextStyle(
        color = color, fontFamily = s.display, fontWeight = s.weight, letterSpacing = s.tracking.em,
        fontSize = (size * s.scale).sp, lineHeight = (size * s.scale * 1.06f).sp,
        shadow = when (look) {
            Look.ARCADE -> if (size >= 24) Shadow(MaterialTheme.colorScheme.secondary, blurRadius = 26f) else null
            else -> null
        },
    )
}

/** Lettering that shouts: outlined and shadowed in the comic, plain elsewhere. */
@Composable
fun LookTitle(text: String, size: Float, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, shout: Boolean = false) {
    if (LocalLook.current == Look.COMIC && shout) {
        val line = Color(0xFF141414)
        Box(modifier) {
            Text(
                text, Modifier.offset(3.dp, 3.dp).clearAndSetSemantics { }, line,
                style = lettering(size).copy(drawStyle = Stroke(10f, join = StrokeJoin.Round)),
            )
            Text(text, Modifier.clearAndSetSemantics { }, line, style = lettering(size).copy(drawStyle = Stroke(10f, join = StrokeJoin.Round)))
            Text(text, Modifier.semantics { heading() }, color, style = lettering(size))
        }
    } else {
        Text(text, modifier.semantics { heading() }, color, style = lettering(size))
    }
}

/** The big title at the top of a tab, with Send and Settings beside it. It scrolls with the page. */
@Composable
fun LookHeader(title: String, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, size: Float = 36f) {
    val look = LocalLook.current
    val actions = LocalTopActions.current
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(20.dp, 12.dp, 8.dp, 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(top = 6.dp)) {
            LookTitle(
                title, size, if (look == Look.SCRAPBOOK) Modifier.rotate(-2f) else Modifier,
                if (look == Look.COMIC) Color(0xFFFFE03A) else color, shout = true,
            )
            if (look == Look.SCRAPBOOK) {
                Canvas(Modifier.padding(top = 4.dp).size(150.dp, 12.dp)) {
                    squiggle(Color(0xFFE85555))
                }
            }
        }
        if (actions != null) CompositionLocalProvider(LocalContentColor provides color) {
            if (actions.canSend) IconButton(actions.onSend) { Icon(Icons.AutoMirrored.Outlined.Send, "Send a book") }
            IconButton(actions.onSettings) { Icon(Icons.Outlined.Settings, "Settings") }
        }
    }
}

@Composable
fun LookHeading(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(20.dp, 24.dp, 8.dp, 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookTitle(title, 23f, Modifier.weight(1f))
        if (action != null) {
            Text(
                action,
                Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onAction).padding(12.dp, 14.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

// ---- Buttons and cards ----

/** The main button of a look, or a quieter one with [loud] false. */
@Composable
fun LookButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, loud: Boolean = true,
    icon: ImageVector? = null, compact: Boolean = false, enabled: Boolean = true,
) {
    val look = LocalLook.current
    val scheme = MaterialTheme.colorScheme
    val black = Color(0xFF141414)
    class Skin(
        val fill: Color, val ink: Color, val shape: Shape, val radius: Dp, val depth: Color? = null, val line: BorderStroke? = null,
    )
    fun skin(fill: Color, ink: Color, radius: Dp, depth: Color? = null, line: BorderStroke? = null) =
        Skin(fill, ink, RoundedCornerShape(radius), radius, depth, line)
    val skin = when (look) {
        Look.PLAYGROUND -> if (loud) skin(scheme.primary, scheme.onPrimary, 30.dp) else skin(Color(0xFFDAD2FB), look.style.onCard, 30.dp)
        Look.PREMIERE -> if (loud) skin(scheme.primary, scheme.onPrimary, 10.dp) else skin(Color(0xFF2A2D38), Color.White, 10.dp)
        Look.COMIC -> skin(if (loud) scheme.primary else Color(0xFFFFE03A), if (loud) Color.White else black, 2.dp, black, BorderStroke(3.dp, black))
        Look.STORY -> if (loud) skin(Color(0xFF5543CC), Color.White, 22.dp, Color(0xFF35278F)) else skin(Color(0xFFEEF0FB), Color(0xFF23305A), 22.dp, Color(0xFFC3C9E6))
        Look.AURORA -> if (loud) skin(Color.White, scheme.onPrimary, 30.dp) else skin(Color.White.copy(alpha = .16f), Color.White, 30.dp, line = BorderStroke(1.dp, Color.White.copy(alpha = .5f)))
        Look.COVER -> if (loud) skin(scheme.primary, Color.White, 0.dp) else skin(Color.White, black, 0.dp, line = BorderStroke(2.dp, black))
        Look.SCRAPBOOK -> if (loud) skin(scheme.primary, Color.White, 26.dp, Color(0xFF1F438F)) else skin(Color.White, scheme.onSurface, 22.dp)
        Look.ARCADE -> if (loud) skin(scheme.primary, scheme.onPrimary, 14.dp) else skin(Color(0xFF120630), Color.White, 14.dp, line = BorderStroke(2.dp, scheme.secondary))
        Look.STACKS -> if (loud) skin(Color(0xFF1F6F5C), Color(0xFFFFF4E0), 10.dp, Color(0xFF103D32)) else skin(Color(0xFFFFF4E0), Color(0xFF3A1D10), 10.dp, line = BorderStroke(2.dp, Color(0xFF3A1D10)))
        Look.PAPER -> if (loud) skin(scheme.primary, Color.White, 28.dp) else skin(Color(0xFFFFDDB8), scheme.onSurface, 28.dp)
        Look.ANDROID14 -> if (loud) skin(scheme.primary, scheme.onPrimary, 30.dp) else skin(scheme.secondaryContainer, scheme.onSecondaryContainer, 30.dp)
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val drop = if (look == Look.COMIC) 4.dp else 5.dp
    val dashed = look == Look.SCRAPBOOK && !loud
    Row(
        modifier
            .offset(if (pressed && look == Look.COMIC) 3.dp else 0.dp, if (pressed && skin.depth != null) 3.dp else 0.dp)
            .drawBehind {
                val r = CornerRadius(skin.radius.toPx())
                if (skin.depth != null && !pressed) {
                    drawRoundRect(skin.depth, Offset(if (look == Look.COMIC) drop.toPx() else 0f, drop.toPx()), size, r)
                }
                if (look == Look.ARCADE && loud) glow(skin.fill.copy(alpha = .35f), center, size.width * .6f)
                if (look == Look.PAPER) {
                    for (i in 1..4) drawRoundRect(Color(0xFF1D2342).copy(alpha = .06f), Offset(0f, i * 2 * density), size, r)
                }
            }
            .clip(skin.shape).background(if (enabled) skin.fill else skin.fill.copy(alpha = .4f))
            .then(skin.line?.let { Modifier.border(it, skin.shape) } ?: Modifier)
            .drawBehind {
                if (dashed) drawRoundRect(
                    Color(0xFF2B2B3A), Offset(2 * density, 2 * density), Size(size.width - 4 * density, size.height - 4 * density),
                    CornerRadius(skin.radius.toPx()),
                    style = Stroke(2 * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7 * density, 5 * density))),
                )
            }
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = if (compact) 48.dp else 56.dp)
            .padding(horizontal = if (compact) 16.dp else 20.dp, vertical = 8.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides skin.ink) {
            if (icon != null) Icon(icon, null, Modifier.size(20.dp))
            Text(
                text, textAlign = TextAlign.Center,
                style = lettering(if (compact) 16f else if (loud) 19f else 17f).copy(shadow = null, letterSpacing = 0.em),
            )
        }
    }
}

/** A card in the current look. [index] varies the colour or tilt where the look calls for it. */
@Composable
fun LookCard(
    modifier: Modifier = Modifier, index: Int = 0, onClick: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit,
) {
    val look = LocalLook.current
    val s = look.style
    val shape = RoundedCornerShape(s.corner)
    val black = Color(0xFF141414)
    val neon = listOf(Color(0xFF38FFB0), Color(0xFF22E6FF), Color(0xFFFF9F1C), Color(0xFFFF3DF0))
    val notes = listOf(Color(0xFFFFF3A3), Color(0xFFE2F4EA), Color(0xFFFFE1E8), Color(0xFFE5E9FF))
    val clicks = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    val skin = when (look) {
        Look.COMIC -> Modifier.drawBehind { drawRect(black, Offset(4 * density, 4 * density), size) }
            .background(s.card).border(3.dp, black)
        Look.STORY -> Modifier.drawBehind {
            drawRoundRect(Color(0xFF23305A).copy(alpha = .16f), Offset(0f, 6 * density), size, CornerRadius(s.corner.toPx()))
        }.clip(shape).background(s.card)
        Look.AURORA -> Modifier.clip(shape).background(s.card).border(1.dp, Color.White.copy(alpha = .4f), shape)
        Look.COVER -> Modifier.background(s.card).drawBehind { drawRect(black, size = Size(size.width, 2 * density)) }
        Look.SCRAPBOOK -> Modifier.rotate(if (index % 2 == 0) -.7f else .7f).shadow(4.dp).background(notes[index % notes.size])
        Look.ARCADE -> Modifier.clip(shape).background(s.card).border(2.dp, neon[index % neon.size], shape)
        Look.PAPER -> Modifier.shadow(8.dp, shape, ambientColor = Color(0xFF1D2342), spotColor = Color(0xFF1D2342)).background(s.card, shape).clip(shape)
        Look.ANDROID14 -> Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        else -> Modifier.clip(shape).background(s.card)
    }
    Box(modifier.then(skin).then(clicks)) {
        CompositionLocalProvider(
            LocalContentColor provides if (look == Look.ANDROID14) MaterialTheme.colorScheme.onSurface else s.onCard,
        ) { content() }
    }
}

/** Quiet text on a [LookCard]. */
@Composable
fun mutedOnCard() =
    if (LocalLook.current == Look.ANDROID14) MaterialTheme.colorScheme.onSurfaceVariant else LocalLook.current.style.onCardMuted

@Composable
fun Tape(color: Color, degrees: Float, modifier: Modifier = Modifier) = Canvas(modifier.size(78.dp, 24.dp).rotate(degrees)) {
    drawRect(color.copy(alpha = .85f))
    var x = -size.height
    while (x < size.width) {
        clipped { drawLine(Color.White.copy(alpha = .35f), Offset(x, size.height), Offset(x + size.height, 0f), 6 * density) }
        x += 17 * density
    }
}

private fun DrawScope.clipped(draw: DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.canvas.clipRect(0f, 0f, size.width, size.height)
    draw()
    drawContext.canvas.restore()
}

@Composable
fun Sticker(color: Color, size: Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(size)) {
    val star = burstPath(this.size, 5)
    drawPath(star, Color.White, style = Stroke(5 * density, join = StrokeJoin.Round))
    drawPath(star, color)
}

@Composable
fun Plank(modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().height(28.dp)) {
    val h = 16 * density
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .45f), Color.Transparent), h, size.height), Offset(0f, h))
    drawRect(Brush.verticalGradient(listOf(Color(0xFFC98A4B), Color(0xFF8A5227)), 0f, h), size = Size(size.width, h))
    drawRect(Color(0xFFE9B77C), size = Size(size.width, 2 * density))
}

// ---- Covers ----

fun Look.inkFor(key: String): CoverInk = style.covers[Math.floorMod(key.hashCode() * 31 + key.length, style.covers.size)]

/** The book's own cover in the look's frame, or artwork for its subject with the title underneath. */
@Composable
fun LookCover(book: Book, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val s = look.style
    val ink = look.inkFor(book.id)
    val shape = RoundedCornerShape(s.coverCorner)
    val motif = remember(book.id, book.title) { Motif.of(book) }
    var loaded by remember(book.coverThumbUrl) { mutableStateOf(false) }
    BoxWithConstraints(
        modifier.aspectRatio(1 / 1.4f)
            .then(
                when (look) {
                    Look.COMIC -> Modifier.drawBehind { drawRect(Color(0xFF141414), Offset(4 * density, 4 * density), size) }
                    Look.PLAYGROUND, Look.COVER -> Modifier
                    Look.ARCADE -> Modifier
                    else -> Modifier.shadow(if (look == Look.STACKS || look == Look.PAPER) 8.dp else 4.dp, shape)
                },
            )
            .clip(shape).background(ink.bg)
            .semantics { contentDescription = if (book.authors.isEmpty()) book.title else "${book.title}, by ${book.authorLine}" },
    ) {
        if (!loaded) {
            Canvas(Modifier.fillMaxSize()) {
                motif(motif, ink, s.coverStroke)
                drawRect(ink.bg, Offset(0f, size.width * 1.02f))
            }
            if (maxWidth >= 72.dp) {
                val length = book.title.length
                val part = (if (length > 44) .078f else if (length > 26) .094f else .118f) * s.scale.coerceIn(.85f, 1.2f)
                val size = (maxWidth.value * part / androidx.compose.ui.platform.LocalDensity.current.fontScale).sp
                Text(
                    book.title,
                    Modifier.offset(y = maxWidth * 1.045f).padding(start = maxWidth * .08f, end = maxWidth * .05f)
                        .clearAndSetSemantics { },
                    ink.ink, size, fontFamily = s.display, fontWeight = s.weight, lineHeight = size * 1.03f,
                    letterSpacing = s.tracking.em, maxLines = if (length > 44) 4 else 3, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (book.coverThumbUrl?.startsWith("https://") == true) {
            AsyncImage(book.coverThumbUrl, null, Modifier.fillMaxSize(), onSuccess = { loaded = true }, contentScale = ContentScale.Crop)
        }
        val edge = when (look) {
            Look.COMIC -> BorderStroke(3.dp, Color(0xFF141414))
            Look.STORY, Look.SCRAPBOOK -> BorderStroke(if (maxWidth < 72.dp) 2.dp else 4.dp, Color.White)
            Look.ARCADE -> BorderStroke(2.dp, ink.a.copy(alpha = .8f))
            else -> null
        }
        if (edge != null) Box(Modifier.fillMaxSize().border(edge, shape))
        if (look == Look.STACKS) Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to Color.Black.copy(alpha = .35f), .07f to Color.Transparent, 1f to Color.Transparent),
            ),
        )
    }
}

/** A cover on its own; the title goes underneath when the picture is the book's real cover. */
@Composable
fun LookTile(book: Book, saved: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, index: Int = 0) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val tilt = when (look) {
        Look.SCRAPBOOK -> listOf(-2f, 2.4f, 1.6f, -2.4f)[index % 4]
        Look.PAPER -> listOf(-1.4f, 1.2f, .8f, -1f)[index % 4]
        else -> 0f
    }
    Column(modifier.scale(if (pressed) .96f else 1f).clickable(source, null, role = Role.Button, onClick = onClick)) {
        Box(Modifier.rotate(tilt)) {
            LookCover(book, Modifier.fillMaxWidth())
            if (saved) LookSaved(Modifier.align(Alignment.TopEnd).padding(8.dp))
            if (look == Look.SCRAPBOOK) {
                val tapes = listOf(Color(0xFF7FD1AE), Color(0xFFFFD166), Color(0xFF4F86F7), Color(0xFFFF8FA3))
                Tape(tapes[index % 4], if (index % 2 == 0) 4f else -6f, Modifier.align(Alignment.TopCenter).offset(y = (-10).dp))
            }
        }
        if (book.coverThumbUrl != null) {
            Text(
                book.title, Modifier.padding(top = 8.dp).clearAndSetSemantics { }, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun LookSaved(modifier: Modifier = Modifier) {
    val s = LocalLook.current.style
    val pick = if (s.barPick == Color.Transparent) MaterialTheme.colorScheme.secondaryContainer else s.barPick
    val ink = if (s.barPick == Color.Transparent) MaterialTheme.colorScheme.onSecondaryContainer else s.onBarPick
    Box(modifier.size(26.dp).clip(CircleShape).background(pick).border(1.dp, ink, CircleShape), Alignment.Center) {
        Icon(Icons.Filled.DownloadDone, "Kept offline", Modifier.size(16.dp), ink)
    }
}

/** A book seen from the side. */
@Composable
fun Spine(book: Book, width: Dp, height: Dp, onClick: () -> Unit, tilt: Float = 0f) {
    val ink = Look.STACKS.inkFor(book.id)
    Box(
        Modifier.size(width, height).rotate(tilt).clip(RoundedCornerShape(4.dp, 4.dp, 1.dp, 1.dp)).background(ink.bg)
            .drawBehind {
                drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = .3f), .25f to Color.Transparent, .7f to Color.Transparent, 1f to Color.Black.copy(alpha = .35f)))
                val gold = if (ink.bg == ink.a) ink.b else ink.a
                drawRect(gold, Offset(0f, 12 * density), Size(size.width, 3 * density))
                drawRect(gold, Offset(0f, size.height - 16 * density), Size(size.width, 3 * density))
            }
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = book.title },
        Alignment.Center,
    ) {
        Box(Modifier.requiredSize(height - 44.dp, width).rotate(90f), Alignment.CenterStart) {
            Text(
                book.title, Modifier.clearAndSetSemantics { }, ink.ink, 15.sp, fontFamily = Look.STACKS.style.display,
                lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Reading progress, drawn to suit the look. */
@Composable
fun LookProgress(part: Float, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val scheme = MaterialTheme.colorScheme
    val fill = when (look) {
        Look.ARCADE -> Color(0xFFFF3DF0)
        Look.STORY -> Color(0xFFFF8A5B)
        Look.STACKS -> Color(0xFFF3C969)
        else -> scheme.secondary
    }
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        val r = CornerRadius(if (look == Look.COMIC || look == Look.COVER) 0f else size.height / 2)
        drawRoundRect(track(look), cornerRadius = r)
        val width = (size.width * part.coerceIn(0f, 1f)).coerceAtLeast(size.height)
        if (look == Look.ARCADE) drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF22E6FF), fill), 0f, width), size = Size(width, size.height), cornerRadius = r)
        else drawRoundRect(fill, size = Size(width, size.height), cornerRadius = r)
    }
}

private fun track(look: Look) = if (look.style.lightPage) Color(0xFF1D2342).copy(alpha = .13f) else Color.White.copy(alpha = .2f)
