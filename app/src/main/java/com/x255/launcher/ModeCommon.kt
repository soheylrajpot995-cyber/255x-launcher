@file:OptIn(ExperimentalFoundationApi::class)

package com.x255.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The long-press menu shared with the favorites screens. */
typealias FavoriteMenu = @Composable (app: App, inFavorites: Boolean, expanded: Boolean, dismiss: () -> Unit) -> Unit

/**
 * The background and colors of a mode: the Android wallpaper, a picture just for this mode,
 * or a plain color. Changing it never touches the Android wallpaper.
 */
@Composable
fun ModeSurface(
    theme: ModeTheme, wallpaper: Boolean, backgroundColor: Int, image: String, dim: Int, accent: Int,
    content: @Composable () -> Unit
) {
    val dark = when (theme) {
        ModeTheme.SYSTEM -> isSystemInDarkTheme()
        ModeTheme.LIGHT -> false
        ModeTheme.DARK -> true
    }
    var scheme = if (dark) darkColorScheme() else lightColorScheme()
    if (accent != 0) scheme = scheme.copy(primary = Color(accent))
    val context = LocalContext.current
    val picture by produceState<ImageBitmap?>(null, image) {
        value = if (image.isEmpty()) null else withContext(Dispatchers.IO) {
            val repository = WallpaperRepository(context.applicationContext)
            WallpaperCatalog.find(image, repository.imported())
                ?.let { repository.render(it, WallpaperConfiguration(), 1080, 1920) }?.asImageBitmap()
        }
    }
    MaterialTheme(colorScheme = scheme) {
        val base = if (backgroundColor != 0) Color(backgroundColor) else scheme.background
        val onPicture = wallpaper || picture != null
        val text = when {
            onPicture && (dim >= 20 || dark) -> Color.White
            0.299f * base.red + 0.587f * base.green + 0.114f * base.blue > 0.5f -> Color.Black
            else -> Color.White
        }
        Box(Modifier.fillMaxSize()) {
            val shown = picture
            if (shown != null) Image(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else if (!wallpaper) Box(Modifier.fillMaxSize().background(base))
            if (onPicture) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim / 100f)))
            CompositionLocalProvider(LocalContentColor provides text) { content() }
        }
    }
}

/** The current time, updated each minute while shown. */
@Composable
fun rememberNow(resumes: Int): Date {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    DisposableEffect(resumes) {
        now = Date()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { now = Date() }
        }
        val filter = IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return now
}

@Composable
fun ModeClock(resumes: Int, clock: Boolean, date: Boolean, size: Int, style: ClockStyle, centered: Boolean) {
    val context = LocalContext.current
    val now = rememberNow(resumes)
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(Modifier.fillMaxWidth()) {
        if (clock) {
            val time = when (style) {
                ClockStyle.SYSTEM -> android.text.format.DateFormat.getTimeFormat(context).format(now)
                ClockStyle.H12 -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
                ClockStyle.H24 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            }
            Text(time, Modifier.fillMaxWidth(), fontSize = size.sp, lineHeight = (size * 1.15f).sp, textAlign = align)
        }
        if (date) Text(java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(now),
            Modifier.fillMaxWidth(), textAlign = align)
    }
}

/** A searchable list for choosing apps. The order of the result is the order of choosing. */
@Composable
fun AppPicker(
    title: String, apps: List<App>, selected: List<String>, max: Int, close: () -> Unit, done: (List<String>) -> Unit
) {
    var chosen by remember { mutableStateOf(selected.filter { key -> apps.any { it.key == key } }) }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        // choices that are not listed here, such as hidden apps, are kept
        confirmButton = {
            TextButton({ done(chosen + selected.filter { key -> apps.none { it.key == key } }); close() }) { Text("Done") }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Filter apps") })
                if (max < 100) Text("${chosen.size} of $max", fontSize = 12.sp)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(apps.filter { matches(it.label, it.pkg, query) }, key = { it.key }) { app ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(app.key in chosen, {
                                chosen = if (app.key in chosen) chosen - app.key
                                    else if (chosen.size < max) chosen + app.key else chosen
                            })
                            AppIcon(app, 32, description = null)
                            Spacer(Modifier.width(8.dp))
                            Text(app.label)
                        }
                    }
                }
            }
        }
    )
}

/** Android widgets placed in Productivity or Minimal Mode, one below the other. */
@Composable
fun ModeWidgetList(model: AppModel, mode: LauncherMode, widgets: WidgetController, editing: Boolean) {
    val context = LocalContext.current
    val list = model.modeWidgets(mode)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        list.forEachIndexed { index, widget ->
            key(widget.id) {
                AndroidView(
                    factory = { widgets.view(context, widget.id) },
                    modifier = Modifier.fillMaxWidth().height(widget.height.dp),
                    update = {
                        val wide = context.resources.configuration.screenWidthDp - 48
                        @Suppress("DEPRECATION")
                        (it as? android.appwidget.AppWidgetHostView)
                            ?.updateAppWidgetSize(null, wide, widget.height, wide, widget.height)
                    }
                )
                if (editing) Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                    fun save(next: List<ModeWidget>) = model.setModeWidgets(mode, next)
                    TextButton({ save(list.map { if (it.id == widget.id) it.copy(height = (it.height - 40).coerceAtLeast(60)) else it }) }) { Text("Shorter") }
                    TextButton({ save(list.map { if (it.id == widget.id) it.copy(height = (it.height + 40).coerceAtMost(480)) else it }) }) { Text("Taller") }
                    TextButton({ save(moved(list, index, -1)) }, enabled = index > 0) { Text("Up") }
                    TextButton({ widgets.delete(widget.id); save(list.filterNot { it.id == widget.id }) }) { Text("Remove") }
                }
            }
        }
    }
}

/** Choosing a mode's own background picture from the wallpaper collection. */
@Composable
fun BackgroundChoice(
    wallpaper: Boolean, image: String, color: Int, dim: Int,
    change: (wallpaper: Boolean, image: String, color: Int, dim: Int) -> Unit
) {
    val context = LocalContext.current
    val imported = remember { WallpaperRepository(context.applicationContext).imported() }
    val pictures = listOf("") + WallpaperCatalog.builtIn.map { it.id } + imported.map { "file:$it" }
    Toggle("Show the Android wallpaper", wallpaper) { change(it, image, color, dim) }
    var open by remember { mutableStateOf(false) }
    fun name(id: String) = if (id.isEmpty()) "No picture" else
        WallpaperCatalog.find(id, imported)?.let { if (id.startsWith("file:")) "Imported ${imported.indexOf(id.removePrefix("file:")) + 1}" else it.title }
            ?: "Missing picture"
    Box {
        NavRow("Picture for this mode: ${name(image)}") { open = true }
        DropdownMenu(open, { open = false }) {
            pictures.forEach { id -> DropdownMenuItem({ Text(name(id)) }, { open = false; change(wallpaper, id, color, dim) }) }
        }
    }
    Text("To add your own picture, import it on the Wallpapers page first.", fontSize = 12.sp)
    ColorChoice("Plain color (used when the wallpaper is off and there is no picture)", color) { change(wallpaper, image, it, dim) }
    SliderRow("Darkening over wallpaper or picture %", dim, 0..90) { change(wallpaper, image, color, it) }
}
