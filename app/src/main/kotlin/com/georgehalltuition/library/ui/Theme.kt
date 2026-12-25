package com.georgehalltuition.library.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em

val Navy = Color(0xFF122952)
val Gold = Color(0xFFCCA345)
val Cream = Color(0xFFF8F2E4)

internal val LightColors = lightColorScheme(
    primary = Navy, onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE5F7), onPrimaryContainer = Navy,
    secondary = Color(0xFF735A17), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF6E6BF), onSecondaryContainer = Color(0xFF3F2F05),
    tertiary = Color(0xFF1F549E), onTertiary = Color.White,
    background = Color(0xFFFAF8F3), onBackground = Color(0xFF1A1C21),
    surface = Color(0xFFFAF8F3), onSurface = Color(0xFF1A1C21),
    surfaceVariant = Color(0xFFECE8DE), onSurfaceVariant = Color(0xFF4A4D55),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F3EC),
    surfaceContainer = Color(0xFFF1EEE6), surfaceContainerHigh = Color(0xFFEBE8E0),
    surfaceContainerHighest = Color(0xFFE5E2DA),
    outline = Color(0xFF72757E), outlineVariant = Color(0xFFD3CFC4),
    error = Color(0xFFB3261E), onError = Color.White,
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFB3C8F2), onPrimary = Color(0xFF0B1E40),
    primaryContainer = Color(0xFF263F6E), onPrimaryContainer = Color(0xFFDCE5F7),
    secondary = Color(0xFFE0BC68), onSecondary = Color(0xFF3B2C04),
    secondaryContainer = Color(0xFF55430F), onSecondaryContainer = Color(0xFFF9E3AE),
    tertiary = Color(0xFF9EC1FF), onTertiary = Color(0xFF062C61),
    background = Color(0xFF0F141D), onBackground = Color(0xFFE5E3DD),
    surface = Color(0xFF0F141D), onSurface = Color(0xFFE5E3DD),
    surfaceVariant = Color(0xFF2C323E), onSurfaceVariant = Color(0xFFC3C6CF),
    surfaceContainerLowest = Color(0xFF0A0E15), surfaceContainerLow = Color(0xFF161B25),
    surfaceContainer = Color(0xFF1A202B), surfaceContainerHigh = Color(0xFF242A36),
    surfaceContainerHighest = Color(0xFF2F3541),
    outline = Color(0xFF8D919B), outlineVariant = Color(0xFF3B414D),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410),
)

private val Type = Typography().let {
    fun androidx.compose.ui.text.TextStyle.serif() =
        copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)
    it.copy(
        displaySmall = it.displaySmall.serif(),
        headlineLarge = it.headlineLarge.serif(),
        headlineMedium = it.headlineMedium.serif(),
        headlineSmall = it.headlineSmall.serif(),
        titleLarge = it.titleLarge.serif(),
    )
}

private val types = HashMap<Look, Typography>()

private fun typeFor(look: Look): Typography = types.getOrPut(look) {
    if (look == Look.ANDROID14) return@getOrPut Type
    val s = look.style
    fun TextStyle.big() = copy(
        fontFamily = s.display, fontWeight = s.weight, letterSpacing = s.tracking.em,
        fontSize = fontSize * s.scale, lineHeight = fontSize * s.scale * 1.12f,
    )
    fun TextStyle.small() = copy(fontFamily = s.body)
    fun TextStyle.bold() = copy(fontFamily = s.body, fontWeight = FontWeight.Bold)
    Typography().run {
        Typography(
            displayLarge.big(), displayMedium.big(), displaySmall.big(),
            headlineLarge.big(), headlineMedium.big(), headlineSmall.big(),
            titleLarge.big(), titleMedium.bold(), titleSmall.bold(),
            bodyLarge.small(), bodyMedium.small(), bodySmall.small(),
            labelLarge.bold(), labelMedium.bold(), labelSmall.bold(),
        )
    }
}

/** Only Android 14 follows the phone's dark setting; the others are what they are. */
@Composable
fun LibraryTheme(look: Look, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (look != Look.ANDROID14) look.style.colors else if (dark) DarkColors else LightColors
    CompositionLocalProvider(LocalLook provides look) {
        MaterialTheme(colors, typography = typeFor(look), content = content)
    }
}
