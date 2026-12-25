package com.georgehalltuition.library.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.georgehalltuition.library.BuildConfig
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.data.OfflineRow
import com.georgehalltuition.library.update.UpdateState

/**
 * Choosing a look. Everything on the screen changes as each one is tapped, and nothing is saved
 * until it is confirmed. [onCancel] is null straight after signing in, when one has to be chosen.
 */
@Composable
fun PickLookScreen(current: Look, onCancel: (() -> Unit)?, onPick: (Look) -> Unit) {
    var trying by rememberSaveable { mutableStateOf(current) }
    if (onCancel != null) BackHandler(onBack = onCancel)
    LibraryTheme(trying) {
        val scheme = MaterialTheme.colorScheme
        StatusIcons(trying.style.lightPage && (trying != Look.ANDROID14 || scheme.background == LightColors.background))
        Box(Modifier.fillMaxSize().background(scheme.background)) {
            if (trying != Look.ANDROID14) Canvas(Modifier.fillMaxSize()) { lookPage(trying, Tab.HOME) }
            LazyVerticalGrid(
                GridCells.Adaptive(152.dp), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 116.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.statusBarsPadding().padding(4.dp, 22.dp, 4.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
                        LookTitle("Pick your look", 38f, color = scheme.onBackground)
                        Text(
                            if (onCancel == null) "Tap one to try it on. You can change it whenever you like in Settings."
                            else "Tap one to try it on.",
                            color = scheme.onBackground, style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                items(Look.entries, key = { it.name }) { LookSwatch(it, it == trying) { trying = it } }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(scheme.surfaceContainerHigh).navigationBarsPadding().padding(16.dp, 14.dp, 16.dp, 18.dp),
                Alignment.Center,
            ) {
                Row(Modifier.widthIn(max = 480.dp), Arrangement.spacedBy(12.dp)) {
                    if (onCancel != null) LookButton("Cancel", onCancel, loud = false)
                    LookButton("Use ${trying.label}", { onPick(trying) }, Modifier.weight(1f))
                }
            }
        }
    }
}

private val samples = listOf(Motif.ROCKET, Motif.CELL, Motif.MATHS)

/** A small picture of [look], drawn in its own colours and lettering. */
@Composable
private fun LookSwatch(look: Look, on: Boolean, onClick: () -> Unit) {
    val outer = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    val s = look.style
    LibraryTheme(look, dark = false) {
        Box(
            Modifier.fillMaxWidth().height(204.dp).border(if (on) 4.dp else 1.dp, if (on) outer.onBackground else outer.outline.copy(alpha = .5f), shape)
                .padding(if (on) 7.dp else 1.dp).clip(RoundedCornerShape(if (on) 16.dp else 21.dp)).background(s.colors.background)
                .selectable(on, role = Role.RadioButton, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = "${look.label}. ${look.blurb}" },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                if (look != Look.ANDROID14) lookPage(look, if (look == Look.PLAYGROUND || look == Look.PAPER) null else Tab.LIBRARY)
                val w = size.width / density
                val h = size.height / density
                when (look) {
                    Look.PLAYGROUND -> {
                        drawCircle(Color(0xFFFFC629), 52 * density, Offset(size.width, 0f))
                        shape("M-50-50H50V50H-50Z", Color(0xFF2B4BFF), 6f, h, degrees = 20f)
                    }
                    Look.PREMIERE -> glow(Color(0xFFE63946).copy(alpha = .8f), Offset(size.width * .5f, size.height * .75f), size.width * .8f)
                    Look.COVER -> drawRect(Color(0xFFF4C430))
                    Look.PAPER -> { paperEdge(Color(0xFF247BA0), 148f, 18f); paperEdge(Color(0xFF30336B), 96f, 18f, flip = true) }
                    Look.STORY -> { cloud(w * .56f, 98f, .6f); shape("M0 40Q90 0 180 34T360 10V200H0Z", Color(0xFF9ADBC0), 0f, h - 66f, w / 360f) }
                    else -> Unit
                }
            }
            Text(
                look.label, Modifier.padding(14.dp, 14.dp, 10.dp, 0.dp).fillMaxWidth(if (look == Look.PLAYGROUND) .8f else 1f),
                when (look) { Look.PAPER -> Color(0xFFFFF1E0); Look.COMIC -> Color(0xFF141414); else -> s.colors.onBackground },
                style = lettering(21f),
            )
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).size(132.dp, 100.dp)) {
                samples.forEachIndexed { i, motif ->
                    val ink = s.covers[listOf(3, 1, 0)[i] % s.covers.size]
                    val corner = RoundedCornerShape(s.coverCorner * .6f)
                    val tilt = if (look in setOf(Look.PREMIERE, Look.COVER, Look.ARCADE, Look.STACKS, Look.ANDROID14)) 0f else (i - 1) * 7f
                    Canvas(
                        Modifier.align(Alignment.BottomCenter).offset(x = ((i - 1) * 42).dp, y = if (i == 1) (-8).dp else 0.dp)
                            .size(58.dp, 81.dp).rotate(tilt).clip(corner).background(ink.bg)
                            .then(
                                when (look) {
                                    Look.COMIC -> Modifier.border(2.dp, Color(0xFF141414), corner)
                                    Look.STORY, Look.SCRAPBOOK -> Modifier.border(2.dp, Color.White, corner)
                                    Look.ARCADE -> Modifier.border(1.5.dp, ink.a, corner)
                                    Look.AURORA -> Modifier.border(1.dp, Color.White.copy(alpha = .5f), corner)
                                    else -> Modifier
                                },
                            ),
                    ) {
                        if (look == Look.ANDROID14) drawRect(ink.a, Offset(14 * density, 40 * density), androidx.compose.ui.geometry.Size(30 * density, 2 * density))
                        else { motif(motif, ink, s.coverStroke); drawRect(ink.bg, Offset(0f, size.width * 1.02f)) }
                    }
                }
                if (look == Look.STACKS) Plank(Modifier.align(Alignment.BottomCenter).offset(y = 12.dp).width(150.dp).height(14.dp))
            }
            if (on) Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).clip(CircleShape).background(outer.onBackground), Alignment.Center,
            ) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp), outer.background) }
        }
    }
}

@Composable
fun SettingsScreen(
    me: Me, saved: List<OfflineRow>, updates: UpdateState, autoUpdate: Boolean,
    onLook: () -> Unit, onAutoUpdate: (Boolean) -> Unit, onUpdate: () -> Unit, onSignOut: () -> Unit,
) {
    val look = LocalLook.current
    var confirming by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 8.dp, 16.dp, 32.dp + LocalTabsHeight.current),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 640.dp), Arrangement.spacedBy(16.dp)) {
            LookCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), Arrangement.spacedBy(4.dp)) {
                    Text(me.displayName, style = lettering(23f).copy(shadow = null))
                    Text(me.email)
                    if (me.role.isNotBlank()) Text(me.role.replace('_', ' ').replaceFirstChar { it.uppercase() }, color = mutedOnCard())
                }
            }
            LookCard(Modifier.fillMaxWidth(), 1) {
                Row(Modifier.padding(20.dp, 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Look", style = MaterialTheme.typography.titleMedium)
                        Text(look.label, color = mutedOnCard())
                    }
                    LookButton("Change", onLook, compact = true)
                }
            }
            LookCard(Modifier.fillMaxWidth(), 2) {
                Column(Modifier.padding(20.dp, 16.dp), Arrangement.spacedBy(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Update automatically", style = MaterialTheme.typography.titleMedium)
                            Text("New versions download over Wi-Fi.", color = mutedOnCard())
                        }
                        Switch(autoUpdate, onAutoUpdate, Modifier.semantics { contentDescription = "Update automatically" })
                    }
                    Text("Version ${BuildConfig.VERSION_NAME}. ${updates.message}", color = mutedOnCard())
                    if (updates is UpdateState.Downloading) LookProgress(updates.progress)
                    else LookButton(
                        if (updates is UpdateState.Ready) "Install update" else "Check for updates", onUpdate, Modifier.fillMaxWidth(),
                        loud = updates is UpdateState.Ready, icon = Icons.Outlined.SystemUpdate, compact = true, enabled = updates !is UpdateState.Checking,
                    )
                }
            }
            LookCard(Modifier.fillMaxWidth(), 3) {
                Column(Modifier.padding(20.dp, 16.dp)) {
                    Text("Books on this device", style = MaterialTheme.typography.titleMedium)
                    Text("${saved.size} kept offline · ${fileSize(saved.sumOf { it.sizeBytes })}", color = mutedOnCard())
                }
            }
            LookButton("Sign out", { confirming = true }, Modifier.fillMaxWidth(), loud = false)
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Sign out?") },
            text = { Text("Books kept offline on this device will be deleted. You can save them again after signing in.") },
            confirmButton = { TextButton({ confirming = false; onSignOut() }) { Text("Sign out") } },
            dismissButton = { TextButton({ confirming = false }) { Text("Cancel") } },
        )
    }
}
