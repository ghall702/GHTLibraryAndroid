package com.georgehalltuition.library.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/** The page behind a tab. Anything drawn here sits still, so it stays quiet enough to read over. */
fun DrawScope.lookPage(look: Look, tab: Tab?) {
    drawRect(look.style.colors.background)
    when (look) {
        Look.COMIC -> if (tab != Tab.HOME) {
            drawRect(Color(0xFF7DD8FF))
            halftone(Color(0xFF4CC9FF))
        }
        Look.STORY -> if (tab == Tab.LIBRARY) drawRect(Color(0xFF9BDCF2))
        Look.AURORA -> {
            val blobs = when (tab) {
                Tab.LIBRARY -> listOf(0xFF006E68, 0xFF3D2BD0, 0xFF6A1FC0, 0xFF0A5FB0)
                Tab.INBOX -> listOf(0xFF7A1FD6, 0xFFB02A78, 0xFF2F3BD0, 0xFF5A1FB0)
                Tab.DOWNLOADS -> listOf(0xFF0A5FB0, 0xFF5A1FB0, 0xFF006E68, 0xFF3D2BD0)
                else -> listOf(0xFFB82A80, 0xFF3D2BD0, 0xFF007088, 0xFF7A1FD6)
            }
            val places = listOf(Offset(.12f, .08f), Offset(.95f, .3f), Offset(.02f, .6f), Offset(.9f, .92f))
            blobs.forEachIndexed { i, tone ->
                glow(Color(tone), Offset(places[i].x * size.width, places[i].y * size.height), size.minDimension * .95f)
            }
        }
        Look.SCRAPBOOK -> squaredPaper(Color(0xFFBCD6F0).copy(alpha = .5f))
        Look.ARCADE -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF120630), Color(0xFF230A50), Color(0xFF0D0424))))
            neonFloor(Color(0xFFFF3DF0).copy(alpha = .22f))
        }
        Look.STACKS -> wood()
        else -> Unit
    }
}

/** Dark or light clock and battery icons, to suit what is behind them. */
@Composable
fun StatusIcons(darkIcons: Boolean, darkNavigation: Boolean = darkIcons) {
    val window = LocalActivity.current?.window ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = darkIcons
            isAppearanceLightNavigationBars = darkNavigation
        }
    }
}

@Composable
fun LookFrame(
    title: String, tab: Tab?, unread: Int, actions: TopActions, onTab: (Tab) -> Unit, onBack: () -> Unit,
    bare: Boolean, snackbar: SnackbarHostState, content: @Composable () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val look = LocalLook.current
    val wide = maxWidth >= 600.dp
    val tabs = !wide && tab != null
    val system = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    StatusIcons(look.style.lightPage && !(look == Look.PAPER && tab == Tab.HOME), look.style.lightPage)
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        LocalTopActions provides actions.takeIf { tab != null },
        LocalTabsHeight provides system + if (tabs) 84.dp else 0.dp,
    ) {
        Row(Modifier.fillMaxSize()) {
            if (wide && !bare) LookRail(tab, unread, onTab)
            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                Canvas(Modifier.fillMaxSize()) { lookPage(look, tab) }
                if (tab == null && !bare && title.isNotEmpty()) {
                    Column {
                        Row(Modifier.statusBarsPadding().padding(8.dp, 10.dp, 20.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                            LookTitle(title, 30f, Modifier.padding(start = 4.dp))
                        }
                        content()
                    }
                } else {
                    content()
                    if (tab == null && !bare) BackButton(onBack)
                }
                if (tabs) LookTabs(tab!!, unread, onTab, Modifier.align(Alignment.BottomCenter))
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = LocalTabsHeight.current))
            }
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    val s = LocalLook.current.style
    Box(
        Modifier.statusBarsPadding().padding(12.dp, 8.dp).size(48.dp).clip(CircleShape).background(s.bar)
            .border(1.dp, s.onBar.copy(alpha = .35f), CircleShape),
        Alignment.Center,
    ) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = s.onBar) }
    }
}

@Composable
private fun LookTabs(tab: Tab, unread: Int, onTab: (Tab) -> Unit, modifier: Modifier) {
    val look = LocalLook.current
    val s = look.style
    val black = Color(0xFF141414)
    val floating = look in setOf(Look.PLAYGROUND, Look.STORY, Look.AURORA, Look.ARCADE)
    val tabs: @Composable RowScope.() -> Unit = {
        Tab.entries.forEach { LookTab(it, it == tab, unread, { onTab(it) }, Modifier.weight(1f)) }
    }
    if (floating) {
        val shape = RoundedCornerShape(if (look == Look.ARCADE) 18.dp else 32.dp)
        Row(
            modifier.navigationBarsPadding().padding(18.dp, 0.dp, 18.dp, 12.dp).fillMaxWidth().height(64.dp)
                .shadow(8.dp, shape).background(s.bar, shape)
                .then(
                    when (look) {
                        Look.ARCADE -> Modifier.border(2.dp, Color(0xFF22E6FF), shape)
                        Look.AURORA -> Modifier.border(1.dp, Color.White.copy(alpha = .45f), shape)
                        else -> Modifier
                    },
                ).padding(horizontal = 8.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically, content = tabs,
        )
    } else {
        Row(
            modifier.fillMaxWidth().then(if (look == Look.PAPER) Modifier.shadow(16.dp) else Modifier).background(s.bar)
                .drawBehind {
                    val d = density
                    when (look) {
                        Look.COMIC -> drawRect(black, size = Size(size.width, 4 * d))
                        Look.COVER -> drawRect(black, size = Size(size.width, 2 * d))
                        Look.STACKS -> drawRect(Color(0xFFC98A4B), size = Size(size.width, 2 * d))
                        Look.PREMIERE -> drawRect(Color.White.copy(alpha = .1f), size = Size(size.width, d))
                        Look.SCRAPBOOK -> drawLine(
                            Color(0xFFB0B0C0), Offset(0f, d), Offset(size.width, d), 2 * d,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7 * d, 6 * d)),
                        )
                        else -> Unit
                    }
                }
                .navigationBarsPadding().height(70.dp).padding(horizontal = 8.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically, content = tabs,
        )
    }
}

@Composable
private fun LookRail(tab: Tab?, unread: Int, onTab: (Tab) -> Unit) {
    val s = LocalLook.current.style
    Column(
        Modifier.width(88.dp).fillMaxHeight().background(s.bar).statusBarsPadding().navigationBarsPadding()
            .displayCutoutPadding().selectableGroup(),
        Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Tab.entries.forEach { LookTab(it, it == tab, unread, { onTab(it) }, Modifier.width(76.dp)) }
    }
}

@Composable
private fun LookTab(tab: Tab, on: Boolean, unread: Int, onClick: () -> Unit, modifier: Modifier) {
    val look = LocalLook.current
    val s = look.style
    val shape = when (look) {
        Look.COMIC -> RoundedCornerShape(6.dp)
        Look.ARCADE -> RoundedCornerShape(10.dp)
        Look.SCRAPBOOK, Look.PAPER -> RoundedCornerShape(46, 54, 46, 54)
        else -> RoundedCornerShape(22.dp)
    }
    Column(
        modifier.clip(shape).selectable(on, role = Role.Tab, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(54.dp, 32.dp).then(if (on) Modifier.background(s.barPick, shape) else Modifier)
                .then(if (on && look == Look.COMIC) Modifier.border(2.dp, Color(0xFF141414), shape) else Modifier),
            Alignment.Center,
        ) {
            BadgedBox({ if (tab == Tab.INBOX && unread > 0) Badge { Text(if (unread > 99) "99+" else "$unread") } }) {
                Icon(tab.icon, null, Modifier.size(22.dp), if (on) s.onBarPick else s.onBar)
            }
        }
        Text(
            tab.label, Modifier.padding(top = 2.dp), if (on && s.barPick == Color.Transparent) s.onBarPick else s.onBar,
            style = MaterialTheme.typography.labelSmall, maxLines = 1,
        )
    }
}

/** Keeps long lines readable on tablets. */
@Composable
fun Centred(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.fillMaxWidth(), Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 720.dp).fillMaxWidth(), content = content)
    }
