package com.x255.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun Pages(layout: Layout, byKey: Map<String, App>, change: (Layout) -> Unit, close: () -> Unit, open: (Int) -> Unit) {
    var removing by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(close) { Text("Done") } },
        dismissButton = { TextButton({ change(layout.copy(pages = layout.pages + 1)) }) { Text("Add page") } },
        title = { Text("Pages") },
        text = {
            LazyColumn {
                items((0 until layout.pages).toList()) { p ->
                    Column(Modifier.padding(bottom = 12.dp)) {
                        Text("Page ${p + 1}" + if (p == layout.home) " (home)" else "")
                        // miniature of the real grid; folders show their first app
                        OutlinedCard(Modifier.clickable { open(p) }) {
                            repeat(layout.rows) { r ->
                                Row {
                                    repeat(layout.cols) { c ->
                                        val key = when (val e = layout.items[Slot(p, c, r)]) {
                                            is Entry.Shortcut -> e.key
                                            is Entry.Folder -> e.keys.firstOrNull()
                                            is Entry.Widget -> null
                                            null -> null
                                        }
                                        Box(Modifier.size(14.dp)) {
                                            byKey[key]?.let { Image(it.icon, it.label) }
                                        }
                                    }
                                }
                            }
                        }
                        Row {
                            TextButton({ change(layout.movePage(p, p - 1)) }, enabled = p > 0) { Text("↑") }
                            TextButton({ change(layout.movePage(p, p + 1)) }, enabled = p < layout.pages - 1) { Text("↓") }
                            TextButton({ change(layout.copy(home = p)) }) { Text("Set home") }
                            TextButton({
                                if (layout.items.keys.any { it.page == p }) removing = p
                                else change(layout.removePage(p))
                            }, enabled = layout.pages > 1) { Text("Remove") }
                        }
                    }
                }
            }
        }
    )
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            confirmButton = { TextButton({ change(layout.removePage(p)); removing = null }) { Text("Move and remove") } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
            text = { Text("Items on this page will move to free spaces on other pages.") }
        )
    }
}
