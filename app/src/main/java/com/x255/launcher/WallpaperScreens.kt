package com.x255.launcher

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.wallpaper.WallpaperService
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun Context.start(intent: Intent) {
    runCatching { startActivity(intent) }
        .onFailure { Toast.makeText(this, "Not available on this device", Toast.LENGTH_SHORT).show() }
}

/** Picks an image and copies it into the library. */
@Composable
private fun importer(repo: WallpaperRepository, done: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val name = withContext(Dispatchers.IO) { repo.import(uri) }
            if (name != null) done(name)
            else Toast.makeText(context, "Couldn’t read that image", Toast.LENGTH_SHORT).show()
        }
    }
    return { picker.launch(arrayOf("image/*")) }
}

@Composable
fun WallpaperHub(model: AppModel, repo: WallpaperRepository, back: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val manager = remember { LauncherWallpaperManager(context) }
    var solid by rememberSaveable { mutableIntStateOf(0xFF1E3A5F.toInt()) }
    var top by rememberSaveable { mutableIntStateOf(0xFF1A237E.toInt()) }
    var bottom by rememberSaveable { mutableIntStateOf(0xFFFF7043.toInt()) }
    val pickImage = importer(repo) { go("wpreview:file:$it") }
    Screen("Wallpaper", back) {
        if (!manager.allowed) Text("This device or profile doesn’t allow changing the wallpaper.",
            color = MaterialTheme.colorScheme.error)
        NavRow("Wallpaper library") { go("wlibrary") }
        NavRow("Choose an image from the gallery") { pickImage() }
        NavRow("Android wallpaper picker") { context.start(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null)) }
        NavRow("Live wallpapers") { go("wlive") }
        HorizontalDivider()
        Choices("Scrolling", ScrollMode.entries, model.scrollMode, { it.title }) { model.scrollMode = it }
        Text("Apply the wallpaper again after changing this, so it is made at the right width. " +
            "Some devices ignore wallpaper scrolling.", fontSize = 12.sp)
        HorizontalDivider()
        ColorChoice("Solid color", solid) { if (it != 0) solid = it }
        Button({ go("wpreview:" + WallpaperSource.Colors("Solid color", listOf(solid), "Minimal").id) }) {
            Text("Preview solid color")
        }
        ColorChoice("Gradient top", top) { if (it != 0) top = it }
        ColorChoice("Gradient bottom", bottom) { if (it != 0) bottom = it }
        Button({ go("wpreview:" + WallpaperSource.Colors("Gradient", listOf(top, bottom), "Gradients").id) }) {
            Text("Preview gradient")
        }
    }
}

@Composable
private fun thumbnail(repo: WallpaperRepository, source: WallpaperSource): ImageBitmap? =
    loadInBackground<ImageBitmap?>(null, source.id) {
        repo.render(source, WallpaperConfiguration(), 1080, 1920, shrink = 8)?.asImageBitmap()
    }

@Composable
fun WallpaperLibrary(model: AppModel, repo: WallpaperRepository, back: () -> Unit, go: (String) -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }
    var imported by remember { mutableStateOf(repo.imported()) }
    val pickImage = importer(repo) { imported = repo.imported(); filter = "Imported" }
    val all = WallpaperCatalog.builtIn + imported.map { WallpaperSource.Imported(it) }
    val favorites = model.favoriteWallpapers
    // favorite custom colors are not in either list, so resolve them from their ids
    val shown = when (filter) {
        "All" -> all
        "Favorites" -> favorites.sorted().mapNotNull { WallpaperCatalog.find(it, imported) }
        else -> all.filter { it.category == filter }
    }
    Screen("Wallpaper library", back, scroll = false) {
        Choices("", listOf("All", "Favorites", "Imported") + wallpaperCategories, filter, { it }) { filter = it }
        TextButton({ pickImage() }) { Text("Import images") }
        if (shown.isEmpty()) Text("Nothing here yet")
        LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { source ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val image = thumbnail(repo, source)
                    Box(Modifier.fillMaxWidth().height(180.dp).clickable { go("wpreview:${source.id}") }) {
                        if (image != null) Image(image, source.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Text(source.title, fontSize = 12.sp, maxLines = 1)
                    TextButton({
                        model.favoriteWallpapers = if (source.id in favorites) favorites - source.id else favorites + source.id
                    }) { Text(if (source.id in favorites) "★ Favorite" else "☆ Favorite") }
                }
            }
        }
    }
}

@Composable
fun WallpaperPreview(
    model: AppModel, repo: WallpaperRepository, layout: Layout, apps: List<App>, id: String,
    back: () -> Unit, go: (String) -> Unit
) {
    val context = LocalContext.current
    val manager = remember { LauncherWallpaperManager(context) }
    val scope = rememberCoroutineScope()
    val source = remember(id) { WallpaperCatalog.find(id, repo.imported()) }
    if (source == null) return Screen("Wallpaper", back) { Text("This wallpaper is no longer available.") }
    LaunchedEffect(id) { model.cropFor(id) }
    val mode = model.scrollMode
    val config = model.wallpaper
    val image = loadInBackground<ImageBitmap?>(null, id, config, mode) {
        val (w, h) = manager.targetSize(mode)
        repo.render(source, config, w, h, shrink = 4)?.asImageBitmap()
    }
    var working by remember { mutableStateOf(false) }

    fun apply(home: Boolean, lock: Boolean) {
        working = true
        scope.launch {
            val done = withContext(Dispatchers.IO) {
                val (w, h) = manager.targetSize(mode)
                repo.render(source, config, w, h)?.let { manager.apply(it, home, lock) } == true
            }
            working = false
            Toast.makeText(context, if (done) "Wallpaper applied" else "The wallpaper couldn’t be applied",
                Toast.LENGTH_SHORT).show()
            if (done) back()
        }
    }

    Screen("Preview: ${source.title}", back, scroll = false) {
        HomePreview(model, layout, apps, {
            // a scrolling wallpaper starts at its left edge, the others sit in the middle
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                alignment = if (mode == ScrollMode.SCROLLING) Alignment.CenterStart else Alignment.Center)
        }, screenShape(360).align(Alignment.CenterHorizontally).clipToBounds())
        Screenful {
            val ready = !working && image != null && manager.allowed
            if (working) Text("Applying…")
            Button({ apply(true, false) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Apply to home screen") }
            Button({ apply(false, true) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Apply to lock screen") }
            Button({ apply(true, true) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Apply to both") }
            OutlinedButton(back, Modifier.fillMaxWidth()) { Text("Cancel") }
            if (source !is WallpaperSource.Colors) NavRow("Position and crop") { go("wposition:$id") }
            val favorite = id in model.favoriteWallpapers
            TextButton({
                model.favoriteWallpapers =
                    if (favorite) model.favoriteWallpapers - id else model.favoriteWallpapers + id
            }) { Text(if (favorite) "Remove from favorites" else "Add to favorites") }
            if (source is WallpaperSource.Imported) TextButton({
                repo.delete(source.file)
                model.favoriteWallpapers = model.favoriteWallpapers - id
                back()
            }) { Text("Delete imported image") }
        }
    }
}

@Composable
fun WallpaperPosition(model: AppModel, repo: WallpaperRepository, id: String, back: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { LauncherWallpaperManager(context) }
    val source = remember(id) { WallpaperCatalog.find(id, repo.imported()) }
    if (source == null || source is WallpaperSource.Colors)
        return Screen("Position", back) { Text("There is nothing to position for this wallpaper.") }
    val target = manager.targetSize(model.scrollMode)
    val config = model.wallpaper
    // decoded once; dragging only moves it
    val loaded = loadInBackground<Triple<android.graphics.Bitmap, Int, Int>?>(null, id) { repo.load(source, 1080, 1920) }
    val picture = remember(loaded) { loaded?.first?.asImageBitmap() }
    fun set(next: WallpaperConfiguration) { model.wallpaper = next }

    Screen("Position and crop", back, scroll = false) {
        Box(Modifier.align(Alignment.CenterHorizontally).height(320.dp)
            .aspectRatio(target.first / target.second.toFloat()).clipToBounds()
            .pointerInput(loaded) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val image = loaded ?: return@detectTransformGestures
                    var c = model.wallpaper
                    if (zoom != 1f) {
                        // pinching switches to Custom, starting from the current size
                        if (c.mode != FitMode.CUSTOM) {
                            val shown = place(image.second, image.third, target.first, target.second, c)
                            val fit = place(image.second, image.third, target.first, target.second,
                                c.copy(mode = FitMode.FIT))
                            c = c.copy(mode = FitMode.CUSTOM, zoom = shown.width / fit.width)
                        }
                        c = c.copy(zoom = (c.zoom * zoom).coerceIn(0.25f, 8f))
                    }
                    val p = place(image.second, image.third, target.first, target.second, c)
                    val k = size.width / target.first.toFloat()
                    fun moved(value: Float, delta: Float, room: Float) =
                        if (kotlin.math.abs(room) < 1f) value else (value + delta / k / room).coerceIn(0f, 1f)
                    if (c.mode == FitMode.FILL || c.mode == FitMode.CUSTOM)
                        c = c.copy(panX = moved(c.panX, pan.x, target.first - p.width),
                            panY = moved(c.panY, pan.y, target.second - p.height))
                    model.wallpaper = c
                }
            }) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(androidx.compose.ui.graphics.Color(config.background))
                val image = loaded ?: return@Canvas
                val p = place(image.second, image.third, target.first, target.second, config)
                val k = size.width / target.first
                picture?.let {
                    drawImage(it, dstOffset = IntOffset((p.left * k).roundToInt(), (p.top * k).roundToInt()),
                        dstSize = IntSize((p.width * k).roundToInt(), (p.height * k).roundToInt()))
                }
            }
        }
        Screenful {
            Text("Drag to move, pinch to zoom.", fontSize = 12.sp)
            Choices("Fit", FitMode.entries, config.mode, { it.title }) { set(config.copy(mode = it)) }
            if (config.mode == FitMode.CUSTOM) SliderRow("Zoom %", (config.zoom * 100).roundToInt(), 25..800) {
                set(config.copy(zoom = it / 100f))
            }
            if (config.mode == FitMode.FILL || config.mode == FitMode.CUSTOM) {
                SliderRow("Horizontal position %", (config.panX * 100).roundToInt(), 0..100) {
                    set(config.copy(panX = it / 100f))
                }
                SliderRow("Vertical position %", (config.panY * 100).roundToInt(), 0..100) {
                    set(config.copy(panY = it / 100f))
                }
            }
            ColorChoice("Border color (A = black)", config.background) {
                set(config.copy(background = if (it == 0) 0xFF000000.toInt() else it))
            }
            TextButton({ set(WallpaperConfiguration()) }) { Text("Reset position") }
            Button(back, Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}

private data class Live(val component: ComponentName, val label: String, val icon: ImageBitmap?)

@Composable
fun LiveWallpapers(back: () -> Unit) {
    val context = LocalContext.current
    val installed = loadInBackground<List<Live>?>(null) {
        val pm = context.packageManager
        pm.queryIntentServices(Intent(WallpaperService.SERVICE_INTERFACE), PackageManager.GET_META_DATA).map {
            Live(ComponentName(it.serviceInfo.packageName, it.serviceInfo.name), it.loadLabel(pm).toString(),
                runCatching { it.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull())
        }.sortedBy { it.label.lowercase() }
    }
    Screen("Live wallpapers", back) {
        NavRow("Open Android’s live wallpaper picker") {
            context.start(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        }
        Text("Tap a live wallpaper to preview it in Android’s own screen, where you can set or cancel it.",
            fontSize = 12.sp)
        if (installed == null) Text("Looking…")
        else if (installed.isEmpty()) Text("No live wallpapers are installed")
        installed?.forEach { live ->
            Row(Modifier.fillMaxWidth().clickable {
                context.start(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, live.component))
            }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (live.icon != null) Image(live.icon, null, Modifier.size(48.dp))
                Text("  " + live.label)
            }
        }
    }
}
