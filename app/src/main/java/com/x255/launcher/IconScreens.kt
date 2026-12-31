package com.x255.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keeps access to a picked image across restarts, where the provider allows it. */
fun persist(context: Context, uri: Uri) {
    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
}

/** Runs [work] off the main thread, showing [initial] until it finishes. */
@Composable
internal fun <T> loadInBackground(initial: T, vararg keys: Any?, work: () -> T): T {
    var value by remember(*keys) { mutableStateOf(initial) }
    LaunchedEffect(*keys) { value = withContext(Dispatchers.IO) { work() } }
    return value
}

@Composable
private fun Picture(image: ImageBitmap?, size: Int) {
    if (image != null) Image(image, null, Modifier.size(size.dp)) else Box(Modifier.size(size.dp))
}

@Composable
private fun packIcon(pkg: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(pkg) {
        runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
    }
}

@Composable
fun PackList(model: AppModel, back: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val packs = remember(model.iconVersion) { iconPacks(context) }
    Screen("Icon packs", back) {
        Text("Tap a pack to preview it. Nothing changes until you apply it.")
        TextButton({ model.iconPack = null }) { Text("System icons" + if (model.iconPack == null) " ✓" else "") }
        if (packs.isEmpty()) Text("No supported icon packs installed")
        packs.forEach { (pkg, name) ->
            Row(Modifier.fillMaxWidth().clickable { go("preview:$pkg") }.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Picture(packIcon(pkg), 40)
                Text("  $name" + if (pkg == model.iconPack) " ✓" else "")
            }
        }
    }
}

private data class PackInfo(
    val names: List<String>, val mapped: List<App>, val missing: List<App>, val filter: AppFilter
)

@Composable
fun PackPreview(model: AppModel, apps: List<App>, pkg: String, back: () -> Unit) {
    val context = LocalContext.current
    val pack = remember(pkg) { model.repo.renderer.pack(pkg) }
    if (pack == null) return Screen("Icon pack", back) { Text("This icon pack is no longer installed.") }
    val name = remember(pkg) {
        runCatching {
            context.packageManager.getApplicationInfo(pkg, 0).loadLabel(context.packageManager).toString()
        }.getOrDefault(pkg)
    }
    val info = loadInBackground<PackInfo?>(null, pkg, apps.size) {
        val names = pack.names
        val available = names.toHashSet()
        val (mapped, missing) = apps.partition { pack.map[it.key] in available }
        PackInfo(names, mapped, missing, pack.filter)
    }
    var query by rememberSaveable { mutableStateOf("") }
    var showMissing by rememberSaveable { mutableStateOf(false) }

    Screen("Preview: $name", back, scroll = false) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Picture(packIcon(pkg), 56)
            Button({ model.iconPack = pkg; back() }) { Text("Apply") }
            OutlinedButton(back) { Text("Cancel") }
            TextButton({ model.iconPack = null; back() }) { Text("System icons") }
        }
        if (info == null) Text("Reading the pack…")
        else LazyVerticalGrid(GridCells.Adaptive(72.dp), Modifier.weight(1f)) {
            fun whole(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }
            whole {
                Column {
                    Text("$name: ${info.names.size} icons")
                    Text("${info.mapped.size} apps mapped, ${info.missing.size} without a mapping")
                    Text(if (info.filter.masks) "Unmapped apps get the pack’s background, mask or overlay."
                        else "Unmapped apps keep their own icons.", fontSize = 12.sp)
                    Text("Dynamic calendar: " + (if (info.filter.calendars.isEmpty()) "not supported by this pack" else "supported") +
                        "\nDynamic clock: " + (if (info.filter.clocks.isEmpty()) "not supported by this pack" else "supported"),
                        fontSize = 12.sp)
                    if (info.filter.skipped > 0) Text("${info.filter.skipped} invalid entries were ignored.", fontSize = 12.sp)
                    TextButton({ showMissing = !showMissing }) {
                        Text(if (showMissing) "Hide unmapped apps" else "List unmapped apps")
                    }
                    if (showMissing) Text(info.missing.joinToString { it.label }, fontSize = 12.sp)
                    Text("Original → themed", style = MaterialTheme.typography.titleSmall)
                }
            }
            items(apps.take(8), key = { "compare:" + it.key }, span = { GridItemSpan(maxLineSpan) }) { app ->
                val before = loadInBackground<ImageBitmap?>(null, app.key, model.appearance) {
                    model.repo.preview(app.key, IconChoice.Original, null)
                }
                val after = loadInBackground<ImageBitmap?>(null, app.key, model.appearance) {
                    model.repo.preview(app.key, IconChoice.Inherit, pkg)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Picture(before, 44)
                    Text("  →  ")
                    Picture(after, 44)
                    Text("  " + app.label)
                }
            }
            whole {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search icons") })
            }
            items(info.names.filter { it.contains(query.trim(), true) }, key = { "icon:$it" }) { resource ->
                val image = loadInBackground<ImageBitmap?>(null, resource) {
                    pack.drawable(resource)?.toBitmap(96, 96)?.asImageBitmap()
                }
                Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Picture(image, 52)
                    Text(resource, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Choose, preview, then save one app's icon. */
@Composable
fun IconEditorScreen(model: AppModel, app: App, back: () -> Unit) {
    val context = LocalContext.current
    val saved = remember(app.key, model.iconVersion) { model.store.iconChoice(app.key) }
    var pending by rememberSaveable(app.key) { mutableStateOf(saved.encode()) }
    val choice = IconChoice.decode(pending)
    var packName by rememberSaveable { mutableStateOf(model.iconPack) }
    var query by rememberSaveable { mutableStateOf("") }
    val packs = remember { iconPacks(context) }
    val pack = remember(packName) { packName?.let { model.repo.renderer.pack(it) } }
    val names = loadInBackground(emptyList<String>(), packName) { pack?.names.orEmpty() }
    val preview = loadInBackground<ImageBitmap?>(null, pending, model.appearance, model.iconVersion) {
        model.repo.preview(app.key, choice, model.iconPack)
    }
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            persist(context, uri)
            pending = IconChoice.Picture(uri.toString()).encode()
        }
    }

    Screen("Icon for ${app.label}", back, scroll = false) {
        LazyVerticalGrid(GridCells.Adaptive(72.dp), Modifier.weight(1f)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Saved ")
                        AppIcon(app, 56)
                        Text("   Preview ")
                        Picture(preview, 56)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ model.setChoice(app.key, choice); back() }) { Text("Save") }
                        OutlinedButton(back) { Text("Cancel") }
                        TextButton({ pending = null; model.setChoice(app.key, IconChoice.Inherit) }) { Text("Reset") }
                    }
                    Choices("Source", listOf(IconChoice.Inherit, IconChoice.Original), choice, {
                        if (it == IconChoice.Inherit) "Follow icon pack" else "Original app icon"
                    }) { pending = it.encode() }
                    TextButton({ picker.launch(arrayOf("image/*")) }) { Text("Choose from gallery") }
                    if (choice is IconChoice.Picture) {
                        val readable = loadInBackground(true, choice.uri) { model.repo.renderer.picture(choice.uri) != null }
                        if (readable) Text("If this image is deleted, the original app icon is used.", fontSize = 12.sp)
                        else {
                            Text("This image can’t be read any more, so the original icon is shown.",
                                color = MaterialTheme.colorScheme.error)
                            TextButton({ pending = null; model.setChoice(app.key, IconChoice.Inherit) }) {
                                Text("Remove the broken image")
                            }
                        }
                    }
                    if (packs.isEmpty()) Text("No icon packs installed.")
                    else Choices("Pick a single icon from", packs, packs.find { it.first == packName }, { it?.second.orEmpty() }) {
                        packName = it?.first
                    }
                    if (pack != null) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("Search icon names") })
                }
            }
            items(names.filter { it.contains(query.trim(), true) }, key = { it }) { resource ->
                val image = loadInBackground<ImageBitmap?>(null, packName, resource) {
                    pack?.drawable(resource)?.toBitmap(96, 96)?.asImageBitmap()
                }
                Column(
                    Modifier.clickable { pending = IconChoice.FromPack(packName!!, resource).encode() }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Picture(image, 52)
                    Text(resource, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
