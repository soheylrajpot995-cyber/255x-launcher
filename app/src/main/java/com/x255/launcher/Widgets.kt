package com.x255.launcher

import android.app.Activity
import android.appwidget.*
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.ceil

const val CONFIGURE_WIDGET = 2

/** Owns the widget host and the allocate, bind, configure, place flow. Create in onCreate. */
class WidgetController(private val activity: ComponentActivity) {
    private val prefs = activity.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    private val store = Store(prefs)
    private val host = AppWidgetHost(activity.applicationContext, 255)
    val manager: AppWidgetManager = AppWidgetManager.getInstance(activity)
    var changes by mutableIntStateOf(0)
        private set
    private val pending get() = prefs.getInt("pendingWidget", 0)
    private val bind = activity.registerForActivityResult(StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) configure() else cancel()
    }

    init {
        // release ids that are no longer on any page
        val used = store.layout.items.values.filterIsInstance<Entry.Widget>().map { it.id } +
            LauncherMode.entries.flatMap { mode -> store.modeWidgets(mode).map { it.id } }
        host.appWidgetIds.filter { it !in used && it != pending }.forEach(host::deleteAppWidgetId)
    }

    fun start() { runCatching { host.startListening() } }
    fun stop() { runCatching { host.stopListening() } }

    /** [mode] says which screen receives the widget. */
    fun add(info: AppWidgetProviderInfo, page: Int, mode: LauncherMode = LauncherMode.CLASSIC) {
        val id = host.allocateAppWidgetId()
        prefs.edit().putInt("pendingWidget", id).putInt("pendingPage", page)
            .putString("pendingMode", mode.name).apply()
        if (manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) configure()
        else runCatching {
            bind.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider))
        }.onFailure { cancel() }
    }

    private fun configure() {
        val info = manager.getAppWidgetInfo(pending) ?: return cancel()
        if (info.configure == null) place()
        else runCatching {
            host.startAppWidgetConfigureActivityForResult(activity, pending, 0, CONFIGURE_WIDGET, null)
        }.onFailure { cancel() }
    }

    fun configured(ok: Boolean) { if (ok) place() else cancel() }

    private fun cancel() {
        if (pending != 0) host.deleteAppWidgetId(pending)
        prefs.edit().remove("pendingWidget").apply()
    }

    private fun place() {
        val info = manager.getAppWidgetInfo(pending) ?: return cancel()
        val mode = enumOr(prefs.getString("pendingMode", null), LauncherMode.CLASSIC)
        if (mode != LauncherMode.CLASSIC) {
            val height = (info.minHeight / activity.resources.displayMetrics.density).toInt().coerceIn(110, 320)
            store.setModeWidgets(mode, store.modeWidgets(mode) + ModeWidget(pending, height))
            prefs.edit().remove("pendingWidget").apply()
            changes++
            return
        }
        val layout = store.layout
        val screen = activity.resources.displayMetrics
        val w = ceil(info.minWidth * layout.cols / screen.widthPixels.toFloat()).toInt().coerceIn(1, layout.cols)
        val h = ceil(info.minHeight * layout.rows / (screen.heightPixels * 0.6f)).toInt().coerceIn(1, layout.rows)
        store.layout = layout.add(
            Entry.Widget(pending, w, h, info.provider.flattenToString()), prefs.getInt("pendingPage", 0))
        prefs.edit().remove("pendingWidget").apply()
        changes++
    }

    fun delete(id: Int) = host.deleteAppWidgetId(id)

    /** Allowed width and height in cells, from the provider's pixel sizes. */
    fun limits(e: Entry.Widget, cols: Int, rows: Int): Pair<IntRange, IntRange> {
        val info = manager.getAppWidgetInfo(e.id) ?: return e.w..e.w to e.h..e.h
        val screen = activity.resources.displayMetrics
        val s = android.os.Build.VERSION.SDK_INT >= 31
        fun range(now: Int, can: Boolean, minResize: Int, min: Int, max: Int, cell: Float, n: Int): IntRange {
            if (!can) return now..now
            val low = ceil((if (minResize in 1..min) minResize else min) / cell).toInt().coerceIn(1, n)
            val high = if (max > 0) (max / cell).toInt().coerceIn(low, n) else n
            return low..high
        }
        return range(e.w, info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0,
            info.minResizeWidth, info.minWidth, if (s) info.maxResizeWidth else 0,
            screen.widthPixels / cols.toFloat(), cols) to
            range(e.h, info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
                info.minResizeHeight, info.minHeight, if (s) info.maxResizeHeight else 0,
                screen.heightPixels * 0.6f / rows, rows)
    }

    fun view(context: Context, id: Int): View {
        val info = manager.getAppWidgetInfo(id)
            ?: return TextView(context).apply { text = "Widget unavailable" }
        return host.createView(context, id, info)
    }
}

@Composable
fun WidgetPicker(widgets: WidgetController, close: () -> Unit, pick: (AppWidgetProviderInfo) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pm = context.packageManager
    fun appName(pkg: String) = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
    val groups = remember { widgets.manager.installedProviders.groupBy { appName(it.provider.packageName) }.toSortedMap() }
    val density = context.resources.displayMetrics.density
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(close) { Text("Cancel") } },
        title = { Text("Widgets") },
        text = {
            LazyColumn {
                if (groups.isEmpty()) item { Text("No widgets available") }
                groups.forEach { (app, providers) ->
                    item { Text(app, style = MaterialTheme.typography.titleMedium) }
                    items(providers) { info ->
                        val image = remember(info) {
                            runCatching {
                                (info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0))
                                    ?.toBitmap()?.asImageBitmap()
                            }.getOrNull()
                        }
                        Column(Modifier.fillMaxWidth().clickable { pick(info) }.padding(8.dp)) {
                            image?.let { Image(it, null, Modifier.height(64.dp)) }
                            Text(info.loadLabel(pm))
                            Text("Min ${(info.minWidth / density).toInt()} × ${(info.minHeight / density).toInt()} dp" +
                                if (info.resizeMode != 0) ", resizable" else "")
                        }
                    }
                }
            }
        }
    )
}
