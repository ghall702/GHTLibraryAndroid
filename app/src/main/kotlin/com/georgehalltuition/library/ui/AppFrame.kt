package com.georgehalltuition.library.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Outlined.Home),
    LIBRARY("library", "Library", Icons.AutoMirrored.Outlined.LibraryBooks),
    INBOX("inbox", "Inbox", Icons.Outlined.Inbox),
    DOWNLOADS("downloads", "Downloads", Icons.Outlined.DownloadForOffline),
}

/** Top bar, plus tabs along the bottom on phones and down the side on wide screens. */
@Composable
fun AppFrame(
    title: String,
    /** Null on screens opened from a tab, which show a back arrow instead. */
    tab: Tab?,
    unread: Int,
    canSend: Boolean,
    onTab: (Tab) -> Unit,
    onBack: () -> Unit,
    onSend: () -> Unit,
    onSettings: () -> Unit,
    /** For screens that bring their own top bar. */
    bare: Boolean = false,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable (PaddingValues) -> Unit,
) {
    if (LocalLook.current != Look.ANDROID14) {
        LookFrame(title, tab, unread, TopActions(canSend, onSend, onSettings), onTab, onBack, bare, snackbar) { content(PaddingValues(0.dp)) }
    } else {
        PlainFrame(title, tab, unread, canSend, onTab, onBack, onSend, onSettings, bare, snackbar, content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlainFrame(
    title: String, tab: Tab?, unread: Int, canSend: Boolean, onTab: (Tab) -> Unit, onBack: () -> Unit, onSend: () -> Unit,
    onSettings: () -> Unit, bare: Boolean, snackbar: SnackbarHostState, content: @Composable (PaddingValues) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    StatusIcons(MaterialTheme.colorScheme.background == LightColors.background)
    val wide = maxWidth >= 600.dp
    Row(Modifier.fillMaxSize()) {
        if (wide) {
            NavigationRail {
                Tab.entries.forEach {
                    NavigationRailItem(tab == it, { onTab(it) }, { TabIcon(it, unread) }, label = { Text(it.label) })
                }
            }
        }
        Scaffold(
            Modifier.weight(1f),
            contentWindowInsets = if (bare) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
            topBar = {
                if (!bare) TopAppBar(
                    { Text(title) },
                    navigationIcon = {
                        if (tab == null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    },
                    actions = {
                        if (tab != null) {
                            if (canSend) IconButton(onSend) { Icon(Icons.AutoMirrored.Outlined.Send, "Send a book") }
                            IconButton(onSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                        }
                    },
                )
            },
            bottomBar = {
                if (!wide && tab != null) {
                    NavigationBar {
                        Tab.entries.forEach {
                            NavigationBarItem(tab == it, { onTab(it) }, { TabIcon(it, unread) }, label = { Text(it.label) })
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
            content = content,
        )
    }
}

@Composable
private fun TabIcon(tab: Tab, unread: Int) = BadgedBox({
    if (tab == Tab.INBOX && unread > 0) Badge { Text(if (unread > 99) "99+" else "$unread") }
}) { Icon(tab.icon, null) }
