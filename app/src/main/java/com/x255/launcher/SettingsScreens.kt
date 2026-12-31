package com.x255.launcher

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The real panel and cells with the current settings, so changes can be seen while editing. */
@Composable
fun DrawerPreview(model: AppModel, apps: List<App>) {
    val d = model.drawer
    var replay by remember { mutableIntStateOf(0) }
    Text("Preview", style = MaterialTheme.typography.titleSmall)
    DrawerBackground(d, Modifier.fillMaxWidth().height(200.dp)) {
        key(replay, d.anim, d.speed) {
            Column(Modifier.entrance(d.anim, d.speed).padding(d.padding.dp),
                Arrangement.spacedBy(d.vSpacing.dp)) {
                val row = d.style == DrawerStyle.LIST || d.style == DrawerStyle.COMPACT
                val cols = if (row) 1 else d.cols
                apps.take(if (row) 3 else cols * 2).chunked(cols).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(d.hSpacing.dp)) {
                        repeat(cols) { c ->
                            Box(Modifier.weight(1f)) {
                                line.getOrNull(c)?.let { ItemCell(DrawerItem.AppItem(it), d, row, "", Modifier) }
                            }
                        }
                    }
                }
            }
        }
    }
    TextButton({ replay++ }) { Text("Replay animation") }
}

@Composable
fun DrawerHub(back: () -> Unit, go: (String) -> Unit) {
    Screen("App drawer", back) {
        NavRow("Grid and layout") { go("grid") }
        NavRow("Appearance") { go("look") }
        NavRow("Animations") { go("anim") }
        NavRow("Sorting") { go("sort") }
        NavRow("Categories") { go("categories") }
        NavRow("Tabs") { go("tabs") }
        NavRow("Folders") { go("folders") }
        NavRow("Search") { go("search") }
    }
}

@Composable
fun GridSettings(model: AppModel, apps: List<App>, back: () -> Unit) {
    val d = model.drawer
    fun set(next: DrawerSettings) { model.drawer = next }
    Screen("Grid and layout", back) {
        DrawerPreview(model, apps)
        Choices("Layout", DrawerStyle.entries, d.style, { it.title }) { set(d.copy(style = it)) }
        Choices("Scrolling (grid and pages)", Direction.entries, d.direction, { it.title }) { set(d.copy(direction = it)) }
        Stepper("Columns", d.cols, 3..12) { set(d.copy(cols = it)) }
        Stepper("Rows (pages and horizontal grid)", d.rows, 3..12) { set(d.copy(rows = it)) }
        SliderRow("Icon size", d.iconSize, 24..72) { set(d.copy(iconSize = it)) }
        SliderRow("Horizontal spacing", d.hSpacing, 0..32) { set(d.copy(hSpacing = it)) }
        SliderRow("Vertical spacing", d.vSpacing, 0..32) { set(d.copy(vSpacing = it)) }
        SliderRow("Outer margin", d.margin, 0..48) { set(d.copy(margin = it)) }
        SliderRow("Grid padding", d.padding, 0..48) { set(d.copy(padding = it)) }
        Choices("Icon alignment", Align.entries, d.align, { it.title }) { set(d.copy(align = it)) }
    }
}

@Composable
fun LookSettings(model: AppModel, apps: List<App>, back: () -> Unit) {
    val d = model.drawer
    fun set(next: DrawerSettings) { model.drawer = next }
    Screen("Drawer appearance", back) {
        DrawerPreview(model, apps)
        Toggle("Show labels in grid and pages", d.labels) { set(d.copy(labels = it)) }
        SliderRow("Label size", d.labelSize, 8..22) { set(d.copy(labelSize = it)) }
        Choices("Label font", LabelFont.entries, d.font, { it.title }) { set(d.copy(font = it)) }
        ColorChoice("Label color", d.labelColor) { set(d.copy(labelColor = it)) }
        HorizontalDivider()
        Choices("Theme", ThemeMode.entries, d.theme, { it.title }) { set(d.copy(theme = it)) }
        ColorChoice("Background color", d.color) { set(d.copy(color = it)) }
        SliderRow("Background opacity % (lower is more transparent)", d.opacity, 0..100) { set(d.copy(opacity = it)) }
        SliderRow("Corner radius", d.corner, 0..48) { set(d.copy(corner = it)) }
        SliderRow("Dimming %", d.dim, 0..90) { set(d.copy(dim = it)) }
        if (Build.VERSION.SDK_INT >= 31) {
            SliderRow("Blur behind", d.blur, 0..50) { set(d.copy(blur = it)) }
            Text("Blur depends on the device and needs opacity below 100.", fontSize = 12.sp)
        } else Text("Background blur needs Android 12 or later.", fontSize = 12.sp)
    }
}

@Composable
fun AnimationSettings(model: AppModel, apps: List<App>, back: () -> Unit) {
    val d = model.drawer
    Screen("Drawer animations", back) {
        DrawerPreview(model, apps)
        Choices("Opening animation", Anim.entries, d.anim, { it.title }) { model.drawer = d.copy(anim = it) }
        SliderRow("Speed %", d.speed, 50..200) { model.drawer = d.copy(speed = it) }
        Text("Each folder has its own animation under Folders.", fontSize = 12.sp)
    }
}

@Composable
fun SortSettings(model: AppModel, resumes: Int, back: () -> Unit) {
    val context = LocalContext.current
    val d = model.drawer
    val granted = remember(resumes) { hasUsageAccess(context) }
    var explain by remember { mutableStateOf(false) }
    Screen("Application sorting", back) {
        Choices("Order", DrawerSort.entries, d.sort, { it.title }) {
            model.drawer = d.copy(sort = it)
            if (it.needsUsage && !granted) explain = true
        }
        if (d.sort == DrawerSort.MANUAL) Text("In the drawer, long-press an app and drag it to a new place.")
        if (d.sort.needsUsage && !granted) Text("Usage access is off, so apps stay in A–Z order for now.")
        HorizontalDivider()
        Text("Usage access: " + if (granted) "allowed" else "not allowed")
        TextButton({ explain = true }) { Text(if (granted) "Manage usage access" else "Allow usage access") }
    }
    if (explain) AlertDialog(
        onDismissRequest = { explain = false },
        title = { Text("Usage access") },
        text = {
            Text("“Most used” and “Recently used” need Android’s usage access to see which apps you open and when. " +
                "The launcher reads this on your phone only to order the drawer. It has no internet permission. " +
                "You can turn access off at any time. The other sort orders work without it.")
        },
        confirmButton = {
            TextButton({
                explain = false
                runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    .onFailure { Toast.makeText(context, "Not available on this device", Toast.LENGTH_SHORT).show() }
            }) { Text("Open settings") }
        },
        dismissButton = { TextButton({ explain = false }) { Text("Not now") } }
    )
}

@Composable
fun SearchSettings(model: AppModel, searchHidden: Boolean, setSearchHidden: (Boolean) -> Unit, back: () -> Unit) {
    val d = model.drawer
    Screen("Search", back) {
        Toggle("Search hidden apps", searchHidden, change = setSearchHidden)
        Toggle("Search within the selected tab", d.searchTab) { model.drawer = d.copy(searchTab = it) }
        Toggle("Keep search history", d.history) {
            model.drawer = d.copy(history = it)
            if (!it) model.history = emptyList()
        }
        Text("History stays on this phone. Turning it off also erases it.", fontSize = 12.sp)
        TextButton({ model.history = emptyList() }, enabled = model.history.isNotEmpty()) {
            Text("Clear history (${model.history.size})")
        }
        Text("Search covers app names, package names, categories, folders and tabs.", fontSize = 12.sp)
    }
}

@Composable
fun IconLookSettings(model: AppModel, apps: List<App>, back: () -> Unit) {
    val context = LocalContext.current
    val look = model.appearance
    fun set(next: IconAppearance) { model.appearance = next }
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            persist(context, uri)
            set(model.appearance.copy(mask = uri.toString(), shape = IconShape.CUSTOM))
        }
    }
    var sample by rememberSaveable { mutableIntStateOf(0) }
    val app = apps.getOrNull(sample.coerceIn(0, maxOf(0, apps.lastIndex)))
    Screen("Icon appearance", back) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            apps.take(5).forEach { AppIcon(it, 52) }
        }
        if (app != null) {
            Text("Original and styled: ${app.label}", style = MaterialTheme.typography.titleSmall)
            val original = loadInBackground<ImageBitmap?>(null, app.key) {
                model.repo.preview(app.key, IconChoice.Original, null, IconAppearance())
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (original != null) Image(original, "Original", Modifier.size(64.dp))
                Text("  →  ")
                AppIcon(app, 64)
                TextButton({ sample = (sample + 1) % apps.size }) { Text("Another app") }
            }
            Text("Shapes (tap to choose)", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                (IconShape.entries - IconShape.CUSTOM).forEach { shape ->
                    val image = loadInBackground<ImageBitmap?>(null, app.key, look, shape) {
                        model.repo.preview(app.key, model.store.iconChoice(app.key), model.iconPack, look.copy(shape = shape))
                    }
                    Column(Modifier.clickable { set(look.copy(shape = shape)) },
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                        if (image != null) Image(image, shape.title, Modifier.size(48.dp))
                        Text(shape.title + if (shape == look.shape) " ✓" else "", fontSize = 10.sp)
                    }
                }
            }
        }
        Choices("Shape", IconShape.entries, look.shape, { it.title }) {
            if (it == IconShape.CUSTOM && look.mask.isEmpty()) picker.launch(arrayOf("image/*"))
            else set(look.copy(shape = it))
        }
        if (look.shape == IconShape.CUSTOM) {
            Text("The opaque parts of the mask image are kept.", fontSize = 12.sp)
            TextButton({ picker.launch(arrayOf("image/*")) }) { Text("Choose another mask image") }
        }
        SliderRow("Icon scale %", look.scale, 50..150) { set(look.copy(scale = it)) }
        SliderRow("Padding %", look.padding, 0..30) { set(look.copy(padding = it)) }
        if (look.shape != IconShape.SYSTEM) {
            ColorChoice("Icon background (A = white)", look.background) { set(look.copy(background = it)) }
            SliderRow("Background opacity %", look.backgroundOpacity, 0..100) { set(look.copy(backgroundOpacity = it)) }
        } else Text("Background color and opacity need a shape other than System.", fontSize = 12.sp)
        if (Build.VERSION.SDK_INT >= 33) {
            Toggle("Monochrome themed icons", look.themed) { set(look.copy(themed = it)) }
            Text("Applies to apps that supply a monochrome icon and are not themed by an icon pack.", fontSize = 12.sp)
        } else Text("Themed icons need Android 13 or later.", fontSize = 12.sp)
        TextButton({ model.iconsChanged() }) { Text("Refresh all icons") }
        TextButton({ set(IconAppearance()) }) { Text("Reset appearance") }
    }
}
