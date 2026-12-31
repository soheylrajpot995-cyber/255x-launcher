@file:OptIn(ExperimentalFoundationApi::class)

package com.x255.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

sealed interface DrawerItem {
    val key: String
    val label: String
    data class AppItem(val app: App) : DrawerItem {
        override val key get() = "app:" + app.key
        override val label get() = app.label
    }
    data class FolderItem(val folder: DrawerFolder, val apps: List<App>) : DrawerItem {
        override val key get() = folder.key
        override val label get() = folder.name
    }
}

typealias AppMenu = @Composable (app: App, expanded: Boolean, dismiss: () -> Unit) -> Unit

@Composable
fun DrawerTheme(settings: DrawerSettings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), content = content)
}

/** Dim layer and panel behind the drawer. */
@Composable
fun DrawerBackground(settings: DrawerSettings, modifier: Modifier, content: @Composable () -> Unit) {
    DrawerTheme(settings) {
        val base = if (settings.color != 0) Color(settings.color) else MaterialTheme.colorScheme.background
        val text = if (settings.color == 0) MaterialTheme.colorScheme.onBackground
            else if (0.299f * base.red + 0.587f * base.green + 0.114f * base.blue > 0.5f) Color.Black else Color.White
        Box(modifier) {
            Surface(Modifier.matchParentSize(), color = Color.Black.copy(alpha = settings.dim / 100f)) {}
            Surface(
                Modifier.fillMaxSize().padding(settings.margin.dp), shape = RoundedCornerShape(settings.corner.dp),
                color = base.copy(alpha = settings.opacity / 100f), contentColor = text
            ) { content() }
        }
    }
}

private fun highlighted(text: String, query: String, color: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    matchRange(text, query)?.let {
        addStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold), it.first, it.last + 1)
    }
}

@Composable
private fun Label(text: String, settings: DrawerSettings, size: Int, query: String) {
    Text(
        highlighted(text, query, MaterialTheme.colorScheme.primary), fontSize = size.sp,
        fontFamily = when (settings.font) {
            LabelFont.DEFAULT -> FontFamily.Default
            LabelFont.SANS -> FontFamily.SansSerif
            LabelFont.SERIF -> FontFamily.Serif
            LabelFont.MONO -> FontFamily.Monospace
            LabelFont.CURSIVE -> FontFamily.Cursive
        },
        color = if (settings.labelColor != 0) Color(settings.labelColor) else LocalContentColor.current,
        maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun FolderTile(folder: DrawerFolder, apps: List<App>, size: Int) {
    val base = if (folder.color != 0) Color(folder.color) else MaterialTheme.colorScheme.surfaceVariant
    Surface(
        Modifier.size(size.dp), shape = composeShape(folder.shape), color = base.copy(alpha = folder.opacity / 100f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (folder.icon.isNotEmpty()) Text(folder.icon, fontSize = (size / 2).sp)
            else Column {
                apps.take(4).chunked(2).forEach { pair ->
                    Row { pair.forEach { Image(it.icon, null, Modifier.size((size * 0.38f).dp)) } }
                }
            }
        }
    }
}

@Composable
fun ItemIcon(item: DrawerItem, size: Int) {
    when (item) {
        is DrawerItem.AppItem -> AppIcon(item.app, size)
        is DrawerItem.FolderItem -> FolderTile(item.folder, item.apps, size)
    }
}

/** One app or folder. [click] carries the tap handlers; [row] selects the list layout. */
@Composable
fun ItemCell(item: DrawerItem, settings: DrawerSettings, row: Boolean, query: String, click: Modifier) {
    val compact = settings.style == DrawerStyle.COMPACT
    if (row) Row(
        click.fillMaxWidth().padding(vertical = if (compact) 2.dp else 6.dp),
        horizontalArrangement = when (settings.align) {
            Align.START -> Arrangement.Start
            Align.CENTER -> Arrangement.Center
            Align.END -> Arrangement.End
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        ItemIcon(item, if (compact) minOf(settings.iconSize, 32) else settings.iconSize)
        Spacer(Modifier.width((settings.hSpacing + 8).dp))
        Label(item.label, settings, settings.labelSize + if (compact) 3 else 6, query)
    } else Column(
        click.fillMaxWidth().padding(vertical = 4.dp),
        horizontalAlignment = when (settings.align) {
            Align.START -> Alignment.Start
            Align.CENTER -> Alignment.CenterHorizontally
            Align.END -> Alignment.End
        }
    ) {
        ItemIcon(item, settings.iconSize)
        if (settings.labels) Label(item.label, settings, settings.labelSize, query)
    }
}

/** An app inside a folder or search result: tap opens it, long-press shows the app menu. */
@Composable
fun AppCell(
    app: App, settings: DrawerSettings, row: Boolean, query: String, launch: (App) -> Unit, menu: AppMenu
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ItemCell(DrawerItem.AppItem(app), settings, row, query,
            Modifier.combinedClickable(onClick = { launch(app) }, onLongClick = { open = true }))
        menu(app, open) { open = false }
    }
}

@Composable
private fun FolderContents(
    model: AppModel, folder: DrawerFolder, apps: List<App>, rows: Int, launch: (App) -> Unit, menu: AppMenu,
    edit: () -> Unit, close: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val closeOnSwipe = model.gestures[GestureSurface.FOLDER, GestureType.CONTENT_SWIPE_DOWN].type == ActionType.CLOSE_FOLDER
    Column(Modifier.padding(12.dp).pointerInput(closeOnSwipe) {
        var total = 0f
        detectVerticalDragGestures(onDragStart = { total = 0f }) { _, dy ->
            total += dy
            if (closeOnSwipe && total > 80.dp.toPx()) close()
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((folder.icon + " " + folder.name).trim(), Modifier.weight(1f), fontSize = 20.sp)
            TextButton(edit) { Text("Edit") }
            TextButton(close) { Text("Close") }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Search this folder") })
        val shown = apps.filter { matches(it.label, it.pkg, query) }
        if (shown.isEmpty()) Text(if (apps.isEmpty()) "This folder is empty. Tap Edit to add apps." else "No matches")
        val others = model.library.folders.filter { it.id != folder.id }
        fun save(next: DrawerFolder) { model.library = model.library.update(next) }
        FolderGrid(
            shown, folder.columns, rows, others.map { it.id to "To ${it.name}" }, launch, menu,
            reorder = { a, b -> save(folder.copy(apps = reorderWithin(folder.apps, shown.map { it.key }, a, b))) },
            takeOut = { save(folder.copy(apps = folder.apps - it)) },
            moveTo = { key, id ->
                model.library.folder(id)?.let { target ->
                    save(folder.copy(apps = folder.apps - key))
                    save(target.copy(apps = (target.apps + key).distinct()))
                }
            }
        )
    }
}

/** POPUP, GRID and FULL are windows; EXPANDED is drawn inline by the drawer. */
@Composable
fun FolderView(
    model: AppModel, folder: DrawerFolder, apps: List<App>, launch: (App) -> Unit, menu: AppMenu,
    edit: () -> Unit, close: () -> Unit
) {
    val rows = when (folder.style) {
        FolderStyle.EXPANDED -> 2
        FolderStyle.POPUP -> 3
        FolderStyle.GRID -> 4
        FolderStyle.FULL -> 5
    }
    val body: @Composable () -> Unit = { FolderContents(model, folder, apps, rows, launch, menu, edit, close) }
    val base = if (folder.color != 0) Color(folder.color) else MaterialTheme.colorScheme.surface
    val color = base.copy(alpha = folder.opacity / 100f)
    val shape = RoundedCornerShape(folder.corner.dp)
    val motion = Modifier.entrance(folder.anim, folder.speed, Motion.FOLDER)
    val scroll = Modifier.verticalScroll(rememberScrollState())
    when (folder.style) {
        FolderStyle.EXPANDED -> Surface(motion.fillMaxWidth().heightIn(max = 320.dp), shape, color) {
            Box(scroll) { body() }
        }
        FolderStyle.POPUP -> Dialog(close) {
            Surface(motion.fillMaxWidth().heightIn(max = 520.dp), shape, color) { Box(scroll) { body() } }
        }
        FolderStyle.GRID, FolderStyle.FULL -> Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
                val full = folder.style == FolderStyle.FULL
                Surface(motion.fillMaxWidth().fillMaxHeight(if (full) 1f else 0.75f), shape, color) {
                    Box(Modifier.fillMaxSize().systemBarsPadding().then(scroll)) { body() }
                }
            }
        }
    }
}
