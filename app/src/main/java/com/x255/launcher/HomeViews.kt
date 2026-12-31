package com.x255.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun fontFamily(font: LabelFont): FontFamily = when (font) {
    LabelFont.DEFAULT -> FontFamily.Default
    LabelFont.SANS -> FontFamily.SansSerif
    LabelFont.SERIF -> FontFamily.Serif
    LabelFont.MONO -> FontFamily.Monospace
    LabelFont.CURSIVE -> FontFamily.Cursive
}

/** A home-screen or dock item, shared by the home screen and its previews. */
@Composable
fun EntryView(entry: Entry, byKey: Map<String, App>, size: Int, style: HomeAppearance, label: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        when (entry) {
            is Entry.Shortcut -> byKey[entry.key]?.let { AppIcon(it, size) }
            is Entry.Widget -> Text("▦", fontSize = 32.sp)
            is Entry.Folder -> {
                val look = entry.look
                val base = if (look.color != 0) Color(look.color) else MaterialTheme.colorScheme.surfaceVariant
                Box(Modifier.size(size.dp).background(base.copy(alpha = look.opacity / 100f),
                    RoundedCornerShape((size * look.corner / 100).dp)), Alignment.Center) {
                    FolderBadge(entry.keys.filter { it in byKey })
                    if (look.symbol.isNotEmpty()) Text(look.symbol, fontSize = (size / 2).sp)
                    else Column {
                        entry.keys.mapNotNull { byKey[it] }.take(4).chunked(2).forEach { pair ->
                            Row { pair.forEach { Image(it.icon, null, Modifier.size((size * 0.4f).dp)) } }
                        }
                    }
                }
            }
        }
        val text = when (entry) {
            is Entry.Shortcut -> byKey[entry.key]?.label.orEmpty()
            is Entry.Folder -> entry.name
            is Entry.Widget -> ""
        }
        if (label && text.isNotEmpty()) {
            Spacer(Modifier.height(style.iconGap.dp))
            Text(
                text, fontSize = style.labelSize.sp, fontFamily = fontFamily(style.font),
                color = if (style.labelColor != 0) Color(style.labelColor) else Color.Unspecified,
                style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 4f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun Modifier.dockBackground(dock: DockAppearance): Modifier = background(
    (if (dock.color != 0) Color(dock.color) else Color.Black).copy(alpha = dock.opacity / 100f),
    RoundedCornerShape(dock.corner.dp))

/** A still picture of the first home page and dock over [wallpaper]. Widgets appear as labelled boxes. */
@Composable
fun HomePreview(model: AppModel, layout: Layout, apps: List<App>, wallpaper: (@Composable () -> Unit)?, modifier: Modifier) {
    val home = model.home
    val dock = model.dock
    val byKey = apps.associateBy { it.key }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(modifier.background(Color.DarkGray)) {
            wallpaper?.invoke()
            Surface(Modifier.matchParentSize(), color = Color.Black.copy(alpha = home.dim / 100f),
                contentColor = Color.White) {
                Column(Modifier.padding(top = (home.top / 2 + 8).dp, bottom = (home.bottom / 2 + 8).dp)) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding((home.pagePadding / 2).dp)) {
                        val cw = maxWidth / layout.cols
                        val ch = maxHeight / layout.rows
                        layout.items.forEach { (slot, entry) ->
                            if (slot.page != layout.home) return@forEach
                            val wide = if (entry is Entry.Widget) entry.w else 1
                            val tall = if (entry is Entry.Widget) entry.h else 1
                            Box(Modifier.offset(cw * slot.col, ch * slot.row).size(cw * wide, ch * tall),
                                Alignment.Center) {
                                if (entry is Entry.Widget) Surface(Modifier.fillMaxSize().padding(2.dp),
                                    color = Color.White.copy(alpha = 0.25f), shape = RoundedCornerShape(8.dp)) {
                                    Text("Widget", Modifier.padding(4.dp), fontSize = 10.sp)
                                } else EntryView(entry, byKey, home.iconSize * 3 / 4,
                                    home.copy(labelSize = home.labelSize * 3 / 4), home.labels)
                            }
                        }
                    }
                    if (dock.visible && layout.dock > 0) Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp).height((dock.height * 3 / 4).dp)
                            .dockBackground(dock),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(layout.dock) { c ->
                            Box(Modifier.weight(1f), Alignment.Center) {
                                layout.items[Slot(DOCK, c, 0)]?.let {
                                    EntryView(it, byKey, dock.iconSize * 3 / 4, home, false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
