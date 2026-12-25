package com.georgehalltuition.library.copilot

import android.provider.Settings
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.georgehalltuition.library.ui.Figtree
import kotlin.math.cos
import kotlin.math.sin

/** Copilot's own colours, the same whatever look or dark mode the rest of the app is using. */
object Aurora {
    val Canvas = Color(0xFFFBFAFF)
    val Ink = Color(0xFF1B1B2E)
    val Muted = Color(0xFF6B6788)
    val Placeholder = Color(0xFF8A86A3)
    val Hairline = Color(0xFFE7E3F5)
    val Pressed = Color(0xFFC9BDF0)
    val AskChip = Color(0xFFEEF3FF)
    val AskIcon = Color(0xFF2563EB)
    val Cyan = Color(0xFF0CBAF5)
    val Violet = Color(0xFF933AFF)
    val Pink = Color(0xFFFF329A)
    val Orange = Color(0xFFFF983E)
    val Yellow = Color(0xFFFFE500)
    val Glow = Color(0xFF238FF3)

    val rainbow = Brush.horizontalGradient(listOf(Cyan, Violet, Pink, Yellow))
    val textShadow = Shadow(Color(0x66000000), Offset(0f, 2f), 4f)
}

@Composable
fun AuroraTheme(content: @Composable () -> Unit) {
    val plain = Typography()
    fun TextStyle.ours() = copy(fontFamily = Figtree)
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Aurora.Violet, onPrimary = Color.White, background = Aurora.Canvas, onBackground = Aurora.Ink,
            surface = Color.White, onSurface = Aurora.Ink, onSurfaceVariant = Aurora.Muted, outline = Aurora.Hairline,
        ),
        typography = Typography(
            titleLarge = plain.titleLarge.ours(), titleMedium = plain.titleMedium.ours(), titleSmall = plain.titleSmall.ours(),
            bodyLarge = plain.bodyLarge.ours(), bodyMedium = plain.bodyMedium.ours(), bodySmall = plain.bodySmall.ours(),
            labelLarge = plain.labelLarge.ours(), labelMedium = plain.labelMedium.ours(), labelSmall = plain.labelSmall.ours(),
        ),
        content = content,
    )
}

/** Swings between 0 and 1 for ever, or stays at 0 if this person has turned animations off. */
@Composable
private fun swing(seconds: Int): State<Float> {
    val context = LocalContext.current
    val still = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    if (still) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "aurora").animateFloat(
        0f, 1f, infiniteRepeatable(tween(seconds * 1000, easing = EaseInOut), RepeatMode.Reverse), label = "aurora",
    )
}

/** A soft oval of colour. Positions and radii are fractions of the area. */
private fun DrawScope.wash(x: Float, y: Float, rx: Float, ry: Float, vararg stops: Pair<Float, Color>) {
    val centre = Offset(size.width * x, size.height * y)
    val radius = size.width * rx
    if (radius <= 0f || size.height <= 0f) return
    withTransform({ scale(1f, size.height * ry / radius, centre) }) {
        drawCircle(Brush.radialGradient(*stops, center = centre, radius = radius), radius, centre)
    }
}

private fun fading(c: Color, alpha: Float = 1f) = arrayOf(0f to c.copy(alpha = alpha), 1f to c.copy(alpha = 0f))

/** The slowly breathing colours behind the conversation. */
fun Modifier.aurora(): Modifier = composed {
    val breath = swing(14)
    clipToBounds().drawBehind {
        drawRect(Aurora.Canvas)
        val b = breath.value
        val strength = .85f + .15f * b
        withTransform({ scale(1f + .06f * b, 1f + .06f * b) }) {
            wash(.15f, 0f, .45f, .45f, *fading(Aurora.Cyan, .23f * strength))
            wash(.95f, .05f, .45f, .50f, *fading(Aurora.Violet, .25f * strength))
            wash(.95f, .90f, .40f, .50f, *fading(Aurora.Pink, .23f * strength))
            wash(.35f, 1.05f, .35f, .40f, *fading(Aurora.Orange, .23f * strength))
            wash(.08f, .95f, .40f, .45f, *fading(Aurora.Yellow, .31f * strength))
        }
    }
}

/** The vivid, drifting fill of Copilot's main buttons. */
fun Modifier.glow(shape: Shape, pressed: Boolean = false, enabled: Boolean = true, elevation: Dp = 8.dp): Modifier = composed {
    val drift = swing(11)
    val fade = if (enabled) 1f else .45f
    this
        .shadow(if (enabled) elevation else 0.dp, shape, ambientColor = Color(0xFF8A36FF), spotColor = Color(0xFF8A36FF))
        .clip(shape)
        .drawBehind {
            if (!enabled) drawRect(Color.White)
            drawRect(Aurora.Glow, alpha = fade)
            val d = drift.value * 2 - 1
            // Half as big again as the button, so no edge ever drifts into view.
            val big = Size(size.width * 1.5f, size.height * 1.5f)
            withTransform({
                rotate(3f * d)
                scale(1.055f + .015f * d, 1.055f + .015f * d)
                translate(size.width * (.02f * d - .25f), size.height * (.02f * d - .25f))
            }) {
                inArea(big) { rainbowFill(fade) }
            }
            // A little depth behind the writing keeps white readable, and leaves the edges vivid.
            wash(.58f, .5f, .62f, .95f, *fading(Color(0xFF20124D), (if (pressed) .22f else .34f) * fade))
        }
}

private fun DrawScope.inArea(area: Size, draw: DrawScope.() -> Unit) {
    val was = drawContext.size
    drawContext.size = area
    draw()
    drawContext.size = was
}

private fun DrawScope.rainbowFill(alpha: Float) {
    val angle = Math.toRadians(110.0)
    val way = Offset(sin(angle).toFloat(), -cos(angle).toFloat())
    val reach = (kotlin.math.abs(size.width * way.x) + kotlin.math.abs(size.height * way.y)) / 2
    val middle = Offset(size.width / 2, size.height / 2)
    drawRect(
        Brush.linearGradient(
            0f to Color(0xFF48CBA3), .48f to Color(0xFF248AF8), 1f to Color(0xFFBD30DC),
            start = middle - way * reach, end = middle + way * reach,
        ),
        alpha = alpha,
    )
    wash(.18f, .14f, .50f, .60f, *fading(Aurora.Cyan, alpha))
    wash(.90f, .16f, .48f, .62f, *fading(Aurora.Violet, alpha))
    wash(.82f, .77f, .45f, .60f, *fading(Aurora.Pink, alpha))
    wash(.43f, .90f, .40f, .48f, *fading(Aurora.Orange, alpha))
    val lime = Color(0xFFDCE82A)
    wash(.19f, .82f, .42f, .48f, 0f to Aurora.Yellow.copy(alpha = alpha), .34f to lime.copy(alpha = alpha), 1f to lime.copy(alpha = 0f))
}
