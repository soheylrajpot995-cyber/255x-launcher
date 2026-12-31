package com.x255.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The apps of an open folder, in swipeable pages. Long-press and drag to reorder, or drop on a
 * button underneath to move an app into another folder or out of this one.
 */
@Composable
fun FolderGrid(
    apps: List<App>, columns: Int, rows: Int, others: List<Pair<String, String>>,
    launch: (App) -> Unit, menu: AppMenu?,
    reorder: (String, String) -> Unit, takeOut: (String) -> Unit, moveTo: (String, String) -> Unit
) {
    val state = remember { ReorderState() }
    val perPage = columns * rows
    val pages = maxOf(1, (apps.size + perPage - 1) / perPage)
    val pager = rememberPagerState { pages }
    var menuFor by remember { mutableStateOf<String?>(null) }

    ReorderBox(
        enabled = true, state = state, move = reorder, hold = { menuFor = it },
        edge = { x, _ ->
            delay(700)
            val next = pager.currentPage + x
            if (x != 0 && next in 0 until pager.pageCount) pager.animateScrollToPage(next)
        },
        ghost = { key -> apps.find { it.key == key }?.let { AppIcon(it, 48) } },
        modifier = Modifier.fillMaxWidth(),
        drop = { key, target ->
            when {
                target == "drop:out" -> takeOut(key)
                target?.startsWith("drop:") == true -> moveTo(key, target.removePrefix("drop:"))
            }
        }
    ) {
        Column {
            HorizontalPager(pager, Modifier.fillMaxWidth().height((rows * 84).dp),
                userScrollEnabled = state.dragging == null) { page ->
                Column(Modifier.fillMaxSize()) {
                    val lines = apps.drop(page * perPage).take(perPage).chunked(columns)
                    repeat(rows) { r ->
                        Row(Modifier.weight(1f)) {
                            repeat(columns) { c ->
                                Box(Modifier.weight(1f)) {
                                    lines.getOrNull(r)?.getOrNull(c)?.let { app ->
                                        key(app.key) {
                                            Column(
                                                Modifier.fillMaxWidth().reorderItem(state, app.key)
                                                    .alpha(if (state.dragging == app.key) 0.3f else 1f)
                                                    .clickable { launch(app) },
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                AppIcon(app, 48)
                                                Text(app.label, fontSize = 11.sp, maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis)
                                                menu?.invoke(app, menuFor == app.key) { menuFor = null }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (pages > 1) Text("${pager.currentPage + 1} / $pages", Modifier.align(Alignment.CenterHorizontally))
            val dragging = state.dragging != null
            Row(Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (dragging) {
                    (listOf("out" to "Take out") + others).forEach { (id, name) ->
                        Text(name, Modifier.reorderItem(state, "drop:$id")
                            .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small)
                            .padding(12.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                } else Text("Hold and drag to reorder or move", fontSize = 11.sp)
            }
        }
    }
}
