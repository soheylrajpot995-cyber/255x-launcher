package com.x255.launcher

import android.icu.text.AlphabeticIndex
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.delay

/** Favorites that can be dragged into a new order; the arrow does the same without dragging. */
@Composable
fun FavoritesOrder(favorites: List<String>, apps: List<App>, change: (List<String>) -> Unit) {
    val byKey = apps.associateBy { it.key }
    val shown = favorites.mapNotNull { byKey[it] }
    val keys = shown.map { it.key }
    val state = remember { ReorderState() }
    if (shown.isEmpty()) Text("No favorites yet")
    else Text("Hold a favorite and drag it to move it.")
    ReorderBox(
        enabled = true, state = state,
        move = { dragged, target -> change(reorderWithin(favorites, keys, dragged, target)) },
        hold = {}, edge = { _, _ -> delay(100) },
        ghost = { key -> byKey[key]?.let { AppIcon(it, 40, description = null) } },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            shown.forEachIndexed { i, app ->
                key(app.key) {
                    Row(
                        Modifier.fillMaxWidth().reorderItem(state, app.key)
                            .alpha(if (state.dragging == app.key) 0.3f else 1f).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(app, 32, description = null)
                        Spacer(Modifier.width(12.dp))
                        Text(app.label, Modifier.weight(1f))
                        TextButton({ change(movedUp(favorites, app.key, keys)) }, enabled = i > 0) { Text("Up") }
                        TextButton({ change(favorites - app.key) }) { Text("Remove") }
                    }
                }
            }
        }
    }
}

/** The fast-scroll headings in the device's language, including Chinese sorted by sound where Android knows it. */
fun deviceLetterGroup(): (String) -> String {
    val index = runCatching {
        AlphabeticIndex<Any>(Locale.getDefault()).addLabels(Locale.ENGLISH).buildImmutableIndex()
    }.getOrNull()
    return { label ->
        val simple = letterGroup(label)
        if (simple == "#" || index == null) simple
        else runCatching {
            val bucket = index.getBucket(index.getBucketIndex(label))
            if (bucket.labelType == AlphabeticIndex.Bucket.LabelType.NORMAL) bucket.label else simple
        }.getOrDefault(simple)
    }
}
