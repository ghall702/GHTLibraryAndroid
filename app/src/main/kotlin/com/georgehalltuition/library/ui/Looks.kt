@file:OptIn(ExperimentalTextApi::class)

package com.georgehalltuition.library.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.georgehalltuition.library.R

/** The looks a reader can choose between. Names are saved on the device, so don't rename them. */
enum class Look(val label: String, val blurb: String) {
    PLAYGROUND("Playground", "Big shapes and loud colour"),
    PREMIERE("Premiere", "Dark, like a film night"),
    COMIC("Comic Strip", "Panels, bubbles and drama"),
    STORY("Story World", "Islands, and an owl to guide you"),
    AURORA("Aurora", "Glowing colour behind glass"),
    COVER("Cover Story", "A glossy magazine"),
    SCRAPBOOK("Scrapbook", "Tape, stickers and sticky notes"),
    ARCADE("Arcade", "Neon, levels and quests"),
    STACKS("The Stacks", "A cosy, lamplit library"),
    PAPER("Paper Cut", "Layers of cut paper"),
    ANDROID14("Android 14", "Plain and simple"),
    ;

    val style: LookStyle by lazy(LazyThreadSafetyMode.PUBLICATION) { styleOf(this) }
}

/** Background, three artwork colours, and the colour titles are written in. */
class CoverInk(val bg: Color, val a: Color, val b: Color, val c: Color, val ink: Color)

class LookStyle(
    val colors: ColorScheme,
    val display: FontFamily,
    val body: FontFamily,
    val weight: FontWeight,
    /** Letter spacing of headings, in ems. */
    val tracking: Float,
    /** Size of headings against a typical font. */
    val scale: Float,
    val card: Color,
    val onCard: Color,
    val onCardMuted: Color,
    val corner: Dp,
    val covers: List<CoverInk>,
    val coverCorner: Dp,
    /** Outline around the artwork, in 200ths of the cover's width. */
    val coverStroke: Float = 0f,
    val bar: Color,
    val onBar: Color,
    val barPick: Color,
    val onBarPick: Color,
    /** What the words are when there is a book under way, and when there isn't. */
    val carryOn: String,
    val start: String,
    val libraryTitle: String,
    val sent: String,
    val newest: String,
) {
    val lightPage = colors.background.luminance() > .3f
}

val LocalLook = staticCompositionLocalOf { Look.ANDROID14 }

fun Look.greeting(name: String, hour: Int): String {
    val part = if (hour < 12) "Good morning" else if (hour < 18) "Good afternoon" else "Good evening"
    fun with(prefix: String, end: String = "", none: String = prefix) =
        if (name.isEmpty()) "$none$end" else "$prefix $name$end"
    return when (this) {
        Look.PLAYGROUND -> if (name.isEmpty()) "Back to it?" else "Hey $name,\nback to it?"
        Look.PREMIERE -> "George Hall Library"
        Look.COMIC -> with("Welcome back,", "!", "Welcome back")
        Look.STORY -> with("Hello,", "!", "Hello")
        Look.AURORA -> if (name.isEmpty()) part else "$part,\n$name"
        Look.COVER -> "Library"
        Look.SCRAPBOOK -> with("Hi", "!")
        Look.ARCADE -> with("Player", none = "Player one")
        Look.PAPER -> part.removePrefix("Good ").replaceFirstChar { it.uppercase() }.let { if (name.isEmpty()) it else "$it,\n$name" }
        Look.STACKS, Look.ANDROID14 -> if (name.isEmpty()) part else "$part, $name"
    }
}

// ---- Fonts ----

private fun variable(id: Int, vararg weights: Int) = FontFamily(
    weights.map {
        Font(id, FontWeight(it), variationSettings = FontVariation.Settings(FontWeight(it), FontStyle.Normal))
    },
)

internal val Figtree = variable(R.font.figtree, 400, 500, 600, 700)
private val Bricolage = variable(R.font.bricolage, 500, 700, 800)
private val Outfit = variable(R.font.outfit, 400, 500, 600, 700, 800)
private val Baloo = variable(R.font.baloo, 500, 600, 700, 800)
private val Sora = variable(R.font.sora, 400, 500, 600, 700)
private val Playfair = variable(R.font.playfair, 500, 700, 900)
private val Caveat = variable(R.font.caveat, 500, 700)
private val Unbounded = variable(R.font.unbounded, 600, 700, 800)
private val Bangers = FontFamily(Font(R.font.bangers))
private val DmSerif = FontFamily(Font(R.font.dmserif))
val PlayfairItalic = FontFamily(
    Font(R.font.playfair_italic, FontWeight(800), variationSettings = FontVariation.Settings(FontWeight(800), FontStyle.Normal)),
)

// ---- Colours ----

private fun c(hex: String): Color {
    val h = hex.removePrefix("#").let { if (it.length == 3) it.map { d -> "$d$d" }.joinToString("") else it }
    return Color(0xFF000000 or h.toLong(16))
}

/** Each line is one cover: background, three artwork colours, title. */
private fun covers(text: String) = text.trim().lines().map { line ->
    line.trim().split(' ').map(::c).let { CoverInk(it[0], it[1], it[2], it[3], it[4]) }
}

/**
 * [page] is the screen and [raised] anything solid sitting on it, such as menus and dialogs.
 * [soft] is the fill of selected chips and badges.
 */
private fun colors(
    page: String, onPage: String, muted: String, raised: String, primary: String, onPrimary: String,
    accent: String, onAccent: String, soft: String, onSoft: String, line: String, error: String = "#B3261E",
): ColorScheme {
    val p = c(page); val on = c(onPage); val r = c(raised); val m = c(muted)
    val base = if (p.luminance() > .3f) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = c(primary), onPrimary = c(onPrimary), primaryContainer = c(soft), onPrimaryContainer = c(onSoft),
        secondary = c(accent), onSecondary = c(onAccent), secondaryContainer = c(soft), onSecondaryContainer = c(onSoft),
        tertiary = c(accent), onTertiary = c(onAccent),
        inverseSurface = on, inverseOnSurface = p, inversePrimary = p,
        background = p, onBackground = on, surface = p, onSurface = on, surfaceVariant = r, onSurfaceVariant = m,
        surfaceContainerLowest = r, surfaceContainerLow = r, surfaceContainer = r, surfaceContainerHigh = r,
        surfaceContainerHighest = r, surfaceTint = r, outline = m, outlineVariant = c(line),
        error = c(error), onError = p,
    )
}

private fun styleOf(look: Look): LookStyle = when (look) {
    Look.PLAYGROUND -> LookStyle(
        colors("#fff", "#16163A", "#55527A", "#EFEBFF", "#2B4BFF", "#fff", "#2B4BFF", "#fff", "#C9F25C", "#16163A", "#DAD4F5"),
        Bricolage, Figtree, FontWeight(800), -.035f, 1f,
        c("#EFEBFF"), c("#16163A"), c("#55527A"), 24.dp,
        covers(
            """
            #2B4BFF #FFC629 #FF5A3C #fff #fff
            #007F5F #C9F25C #FF7AB8 #fff #fff
            #5B2BE0 #FFC629 #FF7AB8 #2B4BFF #fff
            #FF5A3C #FFC629 #fff #2B4BFF #16163A
            #FFC629 #fff #FF5A3C #2B4BFF #16163A
            #FF7AB8 #5B2BE0 #FFC629 #fff #16163A
            #16163A #fff #2B4BFF #FFC629 #fff
            #C9F25C #5B2BE0 #FF5A3C #2B4BFF #16163A
            """,
        ),
        18.dp, 0f, c("#16163A"), Color.White, c("#C9F25C"), c("#16163A"),
        "Keep reading", "Read it now", "The library", "Sent to you", "Fresh in",
    )
    Look.PREMIERE -> LookStyle(
        colors("#08090D", "#fff", "#AAB0C0", "#1C1E27", "#fff", "#08090D", "#FFB938", "#08090D", "#FFB938", "#08090D", "#2A2D38", "#FFB4AB"),
        Outfit, Outfit, FontWeight(800), -.01f, 1f,
        c("#15171F"), Color.White, c("#AAB0C0"), 10.dp,
        covers(
            """
            #16224f #3E6BFF #8CB4FF #F2C14E #fff
            #0b3b3c #17A398 #7DE2D1 #F2C14E #fff
            #2c1248 #C86BFA #5D2E8C #8E44AD #fff
            #4a0f16 #E63946 #FFB4A2 #F2C14E #fff
            #3a2208 #E09F3E #9E2A2B #FFF3B0 #fff
            #0e2a47 #38BDF8 #0EA5E9 #F8FAFC #fff
            #321b2f #F4ACB7 #9D4EDD #FFD6A5 #fff
            #10241b #4ADE80 #FACC15 #A7F3D0 #fff
            """,
        ),
        8.dp, 0f, c("#0C0D12"), c("#B9BECC"), Color.Transparent, c("#FFB938"),
        "Continue", "Start reading", "Explore", "Sent to you", "Latest arrivals",
    )
    Look.COMIC -> LookStyle(
        colors("#fff", "#141414", "#4A4A4A", "#FFF7C7", "#C81E1E", "#fff", "#C81E1E", "#fff", "#FFE03A", "#141414", "#141414"),
        Bangers, Figtree, FontWeight.Normal, .02f, 1.12f,
        Color.White, c("#141414"), c("#4A4A4A"), 4.dp,
        covers(
            """
            #FFE03A #FF3B3B #29B6F6 #fff #141414
            #5CE1A0 #fff #FF7AC6 #FFE03A #141414
            #9C8BFF #FFE03A #FF7AC6 #29B6F6 #141414
            #FF6B60 #FFE03A #fff #29B6F6 #141414
            #4CC9FF #fff #FF3B3B #FFE03A #141414
            #FF9BD2 #FFE03A #29B6F6 #fff #141414
            #FFB13D #fff #8F7BFF #FF3B3B #141414
            #C6F24E #FF3B3B #FFE03A #29B6F6 #141414
            """,
        ),
        4.dp, 5f, Color.White, c("#4A4A4A"), c("#FFE03A"), c("#141414"),
        "Keep going!", "Start reading!", "Pick your adventure!", "Meanwhile…", "Hot off the press!",
    )
    Look.STORY -> LookStyle(
        colors("#9ADBC0", "#23305A", "#34436F", "#fff", "#4A38BD", "#fff", "#A33608", "#fff", "#FFD36E", "#23305A", "#7CC7A8", "#8C1D18"),
        Baloo, Baloo, FontWeight(800), 0f, 1.05f,
        Color.White, c("#23305A"), c("#56628C"), 24.dp,
        covers(
            """
            #FFD36E #FF8A5B #3AA6A0 #fff #23305A
            #9BE3C9 #fff #FF9EB5 #FFD36E #23305A
            #3B3F8F #FFE9A8 #6C72D9 #8E95F5 #fff
            #FF9A76 #FFE9A8 #fff #3AA6A0 #23305A
            #A9DEF9 #FFF4D6 #E4705A #FFD36E #23305A
            #D9C2FF #fff #7C6CE0 #FFD36E #23305A
            #FFB8CF #fff #5C7CFA #FFD36E #23305A
            #7EDCC5 #23305A #FF8A5B #FFD36E #23305A
            """,
        ),
        16.dp, 0f, Color.White, c("#56628C"), c("#FFD36E"), c("#23305A"),
        "Carry on", "Start the story", "Where to today?", "Special delivery", "Just washed ashore",
    )
    Look.AURORA -> LookStyle(
        colors("#3A1BB0", "#fff", "#E6DEFF", "#4A2BC4", "#fff", "#3A1BB0", "#FFD9F0", "#3A1BB0", "#fff", "#3A1BB0", "#7A5FE0", "#FFD9D4"),
        Sora, Sora, FontWeight(700), -.03f, .92f,
        Color.White.copy(alpha = .17f), Color.White, c("#EFEAFF"), 28.dp,
        covers(
            """
            #3730ff #8be9ff #a9a4ff #ff8bd8 #fff
            #007a6e #b6ffe0 #cfeeea #4f7bff #fff
            #a020f0 #ffb3f0 #c46bf5 #ffd28b #fff
            #d92b5c #ffd28b #fff #a020f0 #fff
            #c2500a #fff0b3 #ff4d7d #ffd2ad #fff
            #1f6fd6 #c9b6ff #cfe0ff #b6ffe0 #fff
            #6a4dff #fff #ff8bd8 #8be9ff #fff
            #0d6cc6 #b6ffe0 #fff #ffb3f0 #fff
            """,
        ),
        20.dp, 0f, c("#4527BE"), Color.White, Color.White, c("#3A1BB0"),
        "Carry on", "Read now", "Discover", "Sent to you", "Just added",
    )
    Look.COVER -> LookStyle(
        colors("#fff", "#111111", "#55514A", "#F4EFE6", "#111111", "#fff", "#D01C14", "#fff", "#F4C430", "#111111", "#111111"),
        Playfair, Figtree, FontWeight(900), -.04f, 1.12f,
        Color.White, c("#111111"), c("#55514A"), 0.dp,
        covers(
            """
            #D01C14 #111 #F4EFE6 #fff #fff
            #F2B8C6 #E5231B #111 #F4EFE6 #111
            #1B2A8C #F4EFE6 #E5231B #F2B8C6 #fff
            #F4C430 #E5231B #111 #fff #111
            #0F5B46 #F4EFE6 #F4C430 #E5231B #fff
            #F4EFE6 #1B2A8C #F4C430 #E5231B #111
            #BFD7EA #fff #111 #E5231B #111
            #111 #F4C430 #E5231B #F4EFE6 #fff
            """,
        ),
        0.dp, 0f, Color.White, c("#55514A"), Color.Transparent, c("#D01C14"),
        "Continue reading", "Read the book", "In this issue", "Letters to you", "New this issue",
    )
    Look.SCRAPBOOK -> LookStyle(
        colors("#FDFCF7", "#2B2B3A", "#5B5B6C", "#fff", "#2F5FC4", "#fff", "#C73A3A", "#fff", "#FFD166", "#2B2B3A", "#CFCFDA"),
        Caveat, Figtree, FontWeight(700), 0f, 1.3f,
        c("#E2F4EA"), c("#2B2B3A"), c("#50505F"), 6.dp,
        covers(
            """
            #ff8f6b #fff3c4 #4f86f7 #fff #2b2b3a
            #7fd1ae #fff #ff8fa3 #ffd166 #2b2b3a
            #5563e0 #ffe08a #b8c0ff #fff #fff
            #ffd166 #ff6b6b #fff #4f86f7 #2b2b3a
            #8ecae6 #fff #e76f51 #ffd166 #2b2b3a
            #cdb4ff #fff #ff8fa3 #ffd166 #2b2b3a
            #ffb3c6 #fff #4f86f7 #ffd166 #2b2b3a
            #b5e48c #4f86f7 #ff6b6b #ffd166 #2b2b3a
            """,
        ),
        3.dp, 0f, Color.White, c("#5B5B6C"), c("#FFD166"), c("#2B2B3A"),
        "Carry on →", "Start reading", "My library", "Notes for you", "New stickers",
    )
    Look.ARCADE -> LookStyle(
        colors("#150736", "#fff", "#D9CCFF", "#22105A", "#38FFB0", "#06251C", "#22E6FF", "#120630", "#22E6FF", "#120630", "#4B2C91", "#FFB4AB"),
        Unbounded, Figtree, FontWeight(800), -.01f, .78f,
        c("#180A3E"), Color.White, c("#D9CCFF"), 16.dp,
        covers(
            """
            #1a0f4a #22e6ff #ff3df0 #fff34d #fff
            #06322f #38ffb0 #0a6b5b #fff34d #fff
            #2d0a4f #fff34d #8a2be2 #ff3df0 #fff
            #3d0838 #ff3df0 #22e6ff #fff34d #fff
            #3a1606 #ff9f1c #ff3d5a #22e6ff #fff
            #081f4d #22e6ff #3d7bff #ff3df0 #fff
            #33062a #ff7ae6 #22e6ff #fff34d #fff
            #0c2b0c #8dff3d #ff3df0 #fff34d #fff
            """,
        ),
        12.dp, 0f, c("#120630"), Color.White, c("#22E6FF"), c("#120630"),
        "Resume", "Press start", "Choose your world", "Side quests", "New unlocks",
    )
    Look.STACKS -> LookStyle(
        colors("#4A2412", "#FFF4E0", "#FFE0B3", "#5E3019", "#F3C969", "#3A1D10", "#F3C969", "#3A1D10", "#F3C969", "#3A1D10", "#8A5227", "#FFB4AB"),
        DmSerif, Figtree, FontWeight.Normal, 0f, 1.03f,
        c("#FFF4E0"), c("#3A1D10"), c("#7A4F36"), 12.dp,
        covers(
            """
            #24478f #f3c969 #e4572e #fff4e0 #fff4e0
            #1f6f5c #f3c969 #fff4e0 #e4572e #fff4e0
            #6b2d5c #f3c969 #b5658f #e4a0b7 #fff4e0
            #b83722 #f3c969 #fff4e0 #24478f #fff4e0
            #e0a030 #fff4e0 #7b2d26 #24478f #3a1d10
            #2f3e46 #84a98c #f3c969 #fff4e0 #fff4e0
            #a63d57 #fff4e0 #24478f #f3c969 #fff4e0
            #386641 #f3c969 #fff4e0 #c8402a #fff4e0
            """,
        ),
        4.dp, 0f, c("#331709"), c("#FFE9C9"), Color.Transparent, c("#F3C969"),
        "Open book", "Take it off the shelf", "The library", "Left on your desk", "New on the shelves",
    )
    Look.PAPER -> LookStyle(
        colors("#FFF1E0", "#1D2342", "#4E5475", "#fff", "#30336B", "#fff", "#B8372F", "#fff", "#F25C54", "#1D2342", "#EBD3B8"),
        Bricolage, Figtree, FontWeight(800), -.035f, 1f,
        Color.White, c("#1D2342"), c("#565C7C"), 24.dp,
        covers(
            """
            #f25c54 #f7b267 #fff1e0 #247ba0 #1d2342
            #1b7a6e #e9f5db #f4a261 #f25c54 #fff
            #30336b #f7b267 #6d72c3 #f25c54 #fff
            #f7b267 #f25c54 #30336b #fff1e0 #1d2342
            #1f6b8c #fff1e0 #f25c54 #f7b267 #fff
            #f4a6b7 #30336b #f7b267 #fff1e0 #1d2342
            #8ab17d #fff1e0 #f25c54 #30336b #1d2342
            #ffe3c2 #2a9d8f #f25c54 #f7b267 #1d2342
            """,
        ),
        6.dp, 0f, Color.White, c("#565C7C"), c("#F25C54"), c("#1D2342"),
        "On to the next page", "Start reading", "Find something good", "From your teachers", "Freshly cut",
    )
    // The original look. Its colours follow the phone's light or dark setting, in Theme.kt.
    Look.ANDROID14 -> LookStyle(
        LightColors, FontFamily.Serif, FontFamily.Default, FontWeight.SemiBold, 0f, 1f,
        LightColors.surfaceContainerHighest, LightColors.onSurface, LightColors.onSurfaceVariant, 12.dp,
        covers("#122952 #CCA345 #F8F2E4 #fff #F8F2E4"), 6.dp, 0f,
        LightColors.surfaceContainer, LightColors.onSurfaceVariant, LightColors.secondaryContainer, LightColors.onSecondaryContainer,
        "Continue reading", "Read now", "Library", "Sent to you", "New in the library",
    )
}
