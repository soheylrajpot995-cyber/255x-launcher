@file:OptIn(ExperimentalFoundationApi::class)

package com.x255.launcher

import android.app.role.RoleManager
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.ContextCompat
import java.util.Date
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var homePresses by mutableIntStateOf(0)
    private var resumes by mutableIntStateOf(0)
    private var resumed by mutableStateOf(false)
    private lateinit var widgets: WidgetController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        widgets = WidgetController(this)
        setContent {
            val scheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = scheme) {
                Home(homePresses, resumes, resumed, widgets)
            }
        }
    }

    override fun onStart() { super.onStart(); widgets.start() }
    override fun onStop() { widgets.stop(); super.onStop() }
    @Deprecated("Widget configuration still reports through this")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CONFIGURE_WIDGET) widgets.configured(resultCode == RESULT_OK)
    }
    override fun onResume() { super.onResume(); resumes++; resumed = true }
    override fun onPause() { resumed = false; super.onPause() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); homePresses++ }
}

private fun Context.open(intent: Intent) {
    runCatching { startActivity(intent) }
        .onFailure { Toast.makeText(this, "Not available on this device", Toast.LENGTH_SHORT).show() }
}

private fun Context.isDefaultHome(): Boolean {
    if (Build.VERSION.SDK_INT >= 29) {
        return getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    }
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName == packageName
}

private var roleAsked = false

private fun Context.chooseHome() {
    if (Build.VERSION.SDK_INT >= 29 && !isDefaultHome()) {
        val roles = getSystemService(RoleManager::class.java)
        if (!roleAsked && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
            roleAsked = true
            @Suppress("DEPRECATION")
            (this as ComponentActivity).startActivityForResult(
                roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 1)
            return
        }
    }
    if (Build.VERSION.SDK_INT < 29) {
        Toast.makeText(this, "Choose 2.55x Launcher as the Home app", Toast.LENGTH_LONG).show()
    }
    open(Intent(Settings.ACTION_HOME_SETTINGS))
}

@Composable
private fun Clock(time: Boolean, date: Boolean, resumes: Int) {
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
    if (time) Text(android.text.format.DateFormat.getTimeFormat(context).format(now), fontSize = 48.sp)
    if (date) Text(java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(now))
}

@Composable
private fun Home(homePresses: Int, resumes: Int, resumed: Boolean, widgets: WidgetController) {
    val context = LocalContext.current
    val launcher = remember { context.getSystemService(LauncherApps::class.java) }
    val store = remember { Store(context.getSharedPreferences("launcher", Context.MODE_PRIVATE)).also { it.migrate() } }
    val repo = remember { Repository(context.applicationContext, store) }
    var version by remember { mutableIntStateOf(0) }
    var listVersion by remember { mutableIntStateOf(0) }
    var folderRequest by remember { mutableStateOf<String?>(null) }
    var clock by remember { mutableStateOf(store.flag("clock", true)) }
    var date by remember { mutableStateOf(store.flag("date", true)) }
    val model = remember { AppModel(store, repo) }
    var routes by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var searchHidden by remember { mutableStateOf(store.flag("searchHidden", false)) }
    var query by rememberSaveable { mutableStateOf("") }
    var gestureDrawer by remember { mutableStateOf(store.flag("gestureSearchDrawer", false)) }
    var layout by remember { mutableStateOf(store.layout) }
    var drawer by rememberSaveable { mutableStateOf(false) }
    val mode = model.modes.current
    val classic = mode == LauncherMode.CLASSIC
    // a mode sees the shared lists unless it was given its own
    fun favoritesOf(of: LauncherMode): List<String> { listVersion; return store.favoritesFor(of) }
    fun hiddenOf(of: LauncherMode): Set<String> { listVersion; return store.hiddenFor(of) }
    val favorites = favoritesOf(mode)
    val hidden = hiddenOf(mode)
    val isDefault = remember(resumes) { context.isDefaultHome() }

    DisposableEffect(repo) {
        val stop = repo.watch { version++ }
        onDispose { stop() }
    }
    val apps by produceState<List<App>?>(null, version, model.iconVersion) {
        value = withContext(Dispatchers.IO) { repo.load() }
        model.reload()
        listVersion++
        layout = store.layout
    }
    LaunchedEffect(widgets.changes) { layout = store.layout; model.widgetsChanged() }
    // calendar and clock icons from a pack
    DisposableEffect(resumes) {
        fun refresh() { if (repo.refreshDynamic()) model.redraw() }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = refresh()
        }
        val filter = IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        refresh()
        onDispose { context.unregisterReceiver(receiver) }
    }
    val needsUsage = model.drawer.sort.needsUsage || mode == LauncherMode.PRODUCTIVITY ||
        mode == LauncherMode.MINIMAL && (model.minimal.sort.needsUsage || model.minimal.frequentCount > 0)
    val usage by produceState(Usage(), resumes, needsUsage) {
        value = if (needsUsage) withContext(Dispatchers.IO) { readUsage(context) } else Usage()
    }
    fun go(route: String) { routes = ArrayList(routes + route) }
    fun back() { routes = ArrayList(routes.dropLast(1)) }
    var drawerRequest by remember { mutableStateOf<DrawerRequest?>(null) }
    var accessFor by remember { mutableStateOf<ActionType?>(null) }
    val wallpapers = remember { WallpaperRepository(context.applicationContext) }
    val wallpaperManager = remember { LauncherWallpaperManager(context.applicationContext) }
    fun reset() { query = ""; routes = arrayListOf(); drawer = false }
    LaunchedEffect(homePresses) {
        if (homePresses > 0) reset()
    }
    BackHandler(isDefault || drawer || query.isNotEmpty() || routes.isNotEmpty()) {
        if (routes.isNotEmpty()) back() else reset()
    }
    val drawerShowing = classic && drawer && routes.isEmpty()
    WindowBlur(if (drawerShowing) model.drawer.blur else 0)

    fun launch(app: App) {
        val component = ComponentName.unflattenFromString(app.key)!!
        runCatching {
            check(launcher.isActivityEnabled(component, Process.myUserHandle()))
            launcher.startMainActivity(component, Process.myUserHandle(), null, null)
        }.onFailure {
            Toast.makeText(context, "Couldn’t open ${app.label}", Toast.LENGTH_SHORT).show()
            version++
        }
    }
    fun favoriteIn(of: LauncherMode, next: List<String>) { store.setFavoritesFor(of, next); listVersion++ }
    fun favorite(next: List<String>) = favoriteIn(mode, next)
    fun arrange(next: Layout) { layout = next; store.layout = next }
    fun switchMode(to: LauncherMode) {
        model.modes = model.modes.switch(to)
        reset()
    }
    fun openHomeFolder(target: String) {
        if (!target.startsWith("home:")) { go("collection:$target"); return }
        val id = target.removePrefix("home:")
        val slot = layout.folderSlot(id)
        if (slot == null) Toast.makeText(context, "That folder no longer exists", Toast.LENGTH_SHORT).show()
        else if (classic) { routes = arrayListOf(); drawer = false; folderRequest = id }
        else go("collection:home:${slot.page},${slot.col},${slot.row}")
    }
    fun openDrawer(search: Boolean, folder: String? = null) {
        query = ""
        drawer = true
        drawerRequest = DrawerRequest(search, folder)
    }
    val gestureManager = GestureManager(
        openDrawer = { search ->
            // the drawer belongs to Classic Mode; elsewhere its contents open as a page
            if (search && (!gestureDrawer || !classic)) go("usearch")
            else if (classic) openDrawer(search)
            else go("collection:tab:${Tab.ALL}")
        },
        openRoute = ::go,
        openApp = { key ->
            val app = apps.orEmpty().find { it.key == key }
            if (app != null) launch(app)
            else Toast.makeText(context, "That app is no longer installed", Toast.LENGTH_SHORT).show()
        },
        openFolder = { if (classic) openDrawer(false, it) else go("collection:drawer:$it") },
        needsAccess = { accessFor = it },
        openMode = ::switchMode,
        openHomeFolder = ::openHomeFolder
    )
    fun hide(key: String) {
        store.setHiddenFor(mode, if (key in hidden) hidden - key else hidden + key)
        listVersion++
    }
    val all = apps.orEmpty()
    val pickable = all.filter { it.key !in hidden }

    @Composable
    fun Menu(app: App, inFavorites: Boolean, expanded: Boolean, dismiss: () -> Unit) {
        DropdownMenu(expanded, dismiss) {
            @Composable
            fun item(text: String, action: () -> Unit) =
                DropdownMenuItem({ Text(text) }, { dismiss(); action() })
            item("Open") { launch(app) }
            item(if (app.key in favorites) "Remove from favorites" else "Add to favorites") {
                favorite(toggled(favorites, app.key))
            }
            if (inFavorites) item("Move up") {
                favorite(movedUp(favorites, app.key, favorites.filter { key -> pickable.any { it.key == key } }))
            }
            item(if (app.key in hidden) "Restore" else "Hide") { hide(app.key) }
            if (classic) item("Add to Home Screen") { arrange(layout.add(app.key)) }
            if (mode == LauncherMode.PRODUCTIVITY) item(
                if (app.key in model.productivity.shortcuts) "Remove shortcut" else "Add shortcut") {
                model.productivity = model.productivity.copy(shortcuts = toggled(model.productivity.shortcuts, app.key))
            }
            item("Change icon") { go("editor:${app.key}") }
            item("Notification indicator") { go("badges") }
            item("App info") {
                runCatching {
                    launcher.startAppDetailsActivity(
                        ComponentName.unflattenFromString(app.key), Process.myUserHandle(), null, null)
                }
            }
            if (!app.system) item("Uninstall") {
                context.open(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}")))
            }
            item("Share link") {
                val text = "${app.label}: https://play.google.com/store/apps/details?id=${app.pkg}"
                context.open(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            }
        }
    }
    val favoriteMenu: FavoriteMenu = { app, inFavorites, expanded, dismiss -> Menu(app, inFavorites, expanded, dismiss) }

    fun openResult(item: SearchItem) {
        when (item.source) {
            SearchSource.APPS, SearchSource.FAVORITES, SearchSource.SHORTCUTS -> {
                val app = all.find { it.key == item.id }
                if (app != null) { back(); launch(app) }
            }
            SearchSource.FOLDERS, SearchSource.TABS, SearchSource.CATEGORIES -> go("collection:${item.id}")
            SearchSource.SETTINGS -> go(item.id)
            SearchSource.ACTIONS -> {
                val value = item.id.substringAfter(':')
                when (item.id.substringBefore(':')) {
                    "mode" -> switchMode(enumOr(value, mode))
                    "drawer" -> {
                        routes = arrayListOf()
                        // the drawer belongs to Classic Mode; elsewhere the full list is shown
                        if (classic) openDrawer(false) else go("collection:tab:${Tab.ALL}")
                    }
                    "default" -> context.chooseHome()
                    "system" -> gestureManager.perform(GestureAction(enumOr(value, ActionType.NONE)))
                }
            }
        }
    }

    /** The home screen of a mode. A preview shows the same screen and ignores what it asks for. */
    @Composable
    fun ModeBody(shown: LauncherMode, preview: Boolean, modifier: Modifier) {
        val open: (App) -> Unit = if (preview) ({ _: App -> }) else ::launch
        val navigate: (String) -> Unit = if (preview) ({ _: String -> }) else ::go
        val searchAll: () -> Unit = { navigate("usearch") }
        val presses = if (preview) 0 else homePresses
        val favorites = favoritesOf(shown)
        val hidden = hiddenOf(shown)
        val pickable = all.filter { it.key !in hidden }
        when (shown) {
            LauncherMode.CLASSIC -> Column(modifier) {
                if (preview || !drawer) Clock(clock, date, resumes)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("2.55x Launcher", Modifier.weight(1f))
                    TextButton({ drawer = !drawer; query = "" }) { Text(if (drawer && !preview) "Home" else "Apps") }
                    TextButton(searchAll) { Text("Search") }
                    TextButton({ navigate("main") }) { Text("Settings") }
                }
                if (preview || !drawer) ClassicHome(
                    model, layout, all, pickable, open,
                    if (preview) ({ _: Layout -> }) else ::arrange, presses, widgets,
                    if (preview) ({ _: GestureAction -> }) else gestureManager::perform,
                    { token, position, pages ->
                        if (!preview) wallpaperManager.scroll(token, position, pages, model.scrollMode)
                    },
                    navigate, if (preview) null else folderRequest, { folderRequest = null }, Modifier.weight(1f)
                ) else Drawer(
                    model, all, favorites, hidden, searchHidden, query, { query = it }, usage, ::launch,
                    { app, expanded, dismiss -> Menu(app, false, expanded, dismiss) }, ::go,
                    drawerRequest, { drawerRequest = null }, Modifier.weight(1f)
                )
            }
            LauncherMode.PRODUCTIVITY -> Column(modifier) {
                Row(Modifier.fillMaxWidth(), Arrangement.End) { TextButton({ navigate("main") }) { Text("Settings") } }
                ProductivityHome(
                    model, all, pickable, favorites, usage, open, favoriteMenu, widgets, resumes, presses,
                    searchAll, navigate, if (preview) ({ _: List<String> -> }) else ::favorite,
                    if (preview) ({ _: GestureAction -> }) else gestureManager::perform, Modifier.weight(1f)
                )
            }
            LauncherMode.MINIMAL -> Column(modifier) {
                Row(Modifier.fillMaxWidth(), Arrangement.End) { TextButton({ navigate("main") }) { Text("Settings") } }
                MinimalHome(
                    model, all, favorites, hidden, searchHidden, if (preview) "" else query, { query = it }, usage,
                    open, favoriteMenu, widgets, resumes, presses, searchAll,
                    if (preview) ({ _: List<String> -> }) else ::favorite,
                    if (preview) ({ _: GestureAction -> }) else gestureManager::perform,
                    { navigate("minimal") }, Modifier.weight(1f)
                )
            }
        }
    }

    /** The background each mode draws behind its home screen. */
    @Composable
    fun ModeFrame(shown: LauncherMode, content: @Composable () -> Unit) {
        when (shown) {
            LauncherMode.CLASSIC -> MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize(), color = Color.Black.copy(alpha = model.home.dim / 100f),
                    contentColor = Color.White) { content() }
            }
            LauncherMode.PRODUCTIVITY -> model.productivity.let {
                ModeSurface(it.theme, it.wallpaper, it.backgroundColor, it.image, it.dim, it.accent, content)
            }
            LauncherMode.MINIMAL -> model.minimal.let {
                ModeSurface(it.theme, it.wallpaper, it.backgroundColor, it.image, it.dim, it.accent, content)
            }
        }
    }

    @Composable
    fun MainSettings() {
        Screen("Settings", ::back) {
            SettingsSearch(::go)
            NavRow("Launcher modes (using ${mode.title})") { go("modes") }
            NavRow("Classic Mode") { go("classicset") }
            NavRow("Productivity Mode") { go("productivity") }
            NavRow("Minimal Mode") { go("minimal") }
            HorizontalDivider()
            NavRow("Search") { go("usettings") }
            NavRow("Notification indicators") { go("badges") }
            NavRow("Animations") { go("animations") }
            HorizontalDivider()
            NavRow("Home screen") { go("homelook") }
            NavRow("Dock") { go("docklook") }
            NavRow("App drawer") { go("drawer") }
            NavRow("Folders") { go("folderset") }
            NavRow("Icons") { go("iconlook") }
            NavRow("Icon packs") { go("packs") }
            NavRow("Gestures") { go("gestures") }
            NavRow("Wallpapers") { go("wallpaper") }
            NavRow("Widgets") { go("widgetset") }
            HorizontalDivider()
            NavRow("Backup and restore") { go("backup") }
            NavRow("Reset settings") { go("reset") }
            NavRow("Hidden apps") { go("hidden") }
            NavRow(if (isDefault) "Default launcher: yes. Change" else "Default launcher: no. Set") { context.chooseHome() }
            Text("Home screen, Dock and App drawer apply to Classic Mode.", fontSize = 12.sp)
        }
    }

    @Composable
    fun Page(route: String) {
        val id = route.substringAfter(':', "")
        when (route.substringBefore(':')) {
            "main" -> MainSettings()
            "modes" -> ModesScreen(model, ::switchMode, ::go, ::back)
            "modepreview" -> {
                val shown = enumOr(id, mode)
                ModePreview(shown, shown == mode, { switchMode(shown) }, ::back) {
                    ModeFrame(shown) { ModeBody(shown, true, Modifier.fillMaxSize().padding(horizontal = 8.dp)) }
                }
            }
            "classicset" -> Screen("Classic Mode", ::back) {
                OwnLists(LauncherMode.CLASSIC, store) { listVersion++ }
                Toggle("Show clock", clock) { clock = it; store.setFlag("clock", it) }
                Toggle("Show date", date) { date = it; store.setFlag("date", it) }
                NavRow("Home screen appearance") { go("homelook") }
                NavRow("Dock appearance") { go("docklook") }
                NavRow("App drawer") { go("drawer") }
                NavRow("Gestures") { go("gestures") }
            }
            "productivity" -> ProductivitySettings(model, { listVersion++ }, ::back)
            "minimal" -> MinimalSettings(
                model, all.filter { it.key !in hiddenOf(LauncherMode.MINIMAL) }, favoritesOf(LauncherMode.MINIMAL),
                { favoriteIn(LauncherMode.MINIMAL, it) }, widgets, { listVersion++ }, ::go, ::back)
            "usearch" -> UnifiedSearch(model, all, favorites, hidden, searchHidden, layout,
                ::openResult, ::back) { go("usettings") }
            "usettings" -> UnifiedSearchSettings(model, searchHidden,
                { searchHidden = it; store.setFlag("searchHidden", it) }, gestureDrawer,
                { gestureDrawer = it; store.setFlag("gestureSearchDrawer", it) }, ::go, ::back)
            "collection" -> CollectionScreen(model, id, all, favorites, hidden, layout, ::launch, ::back)
            "badges" -> BadgeSettings(model, all, resumes, ::back)
            "animations" -> AllAnimationSettings(model, ::back)
            "folderset" -> Screen("Folders", ::back) {
                NavRow("App drawer folders") { go("folders") }
                Text("Classic home folders are styled from the Style button inside each folder. " +
                    "Productivity folders are managed on the Productivity screen.")
                NavRow("Folder animations") { go("animations") }
            }
            "widgetset" -> Screen("Widgets", ::back) {
                Text("Classic Mode: tap Edit on the home screen to add, move and resize widgets.")
                Text("Productivity Mode: use the Widgets section, and Edit to resize.")
                NavRow("Minimal Mode widgets") { go("minimal") }
            }
            "backup" -> BackupScreen(store, { (context as? android.app.Activity)?.recreate() }, ::back)
            "hidden" -> HiddenApps(all, hidden, ::launch, ::hide, ::back)
            "drawer" -> DrawerHub(::back, ::go)
            "grid" -> GridSettings(model, all, ::back)
            "look" -> LookSettings(model, all, ::back)
            "anim" -> AnimationSettings(model, all, ::back)
            "sort" -> SortSettings(model, resumes, ::back)
            "search" -> SearchSettings(model, searchHidden,
                { searchHidden = it; store.setFlag("searchHidden", it) }, ::back)
            "categories" -> CategoryList(model, ::back, ::go)
            "category" -> CategoryDetail(model, all, id, ::back)
            "tabs" -> TabList(model, ::back, ::go)
            "tab" -> TabDetail(model, id, ::back)
            "folders" -> FolderList(model, ::back, ::go)
            "folder" -> FolderDetail(model, all, id, ::back)
            "packs" -> PackList(model, ::back, ::go)
            "preview" -> PackPreview(model, all, id, ::back)
            "iconlook" -> IconLookSettings(model, all, ::back)
            "homelook" -> HomeLookSettings(model, layout, all, ::arrange, ::back, ::go)
            "docklook" -> DockLookSettings(model, layout, all, ::arrange, ::back)
            "gestures" -> GestureHub(model, all, layout, ::back, ::go)
            "gesture" -> GestureList(model, all, layout, ::arrange,
                enumOr(id.substringBefore(','), LauncherMode.CLASSIC),
                enumOr(id.substringAfter(','), GestureSurface.HOME), ::back)
            "reset" -> ResetScreen(model, layout, ::arrange, ::back)
            "wallpaper" -> WallpaperHub(model, wallpapers, ::back, ::go)
            "wlibrary" -> WallpaperLibrary(model, wallpapers, ::back, ::go)
            "wpreview" -> WallpaperPreview(model, wallpapers, layout, all, id, ::back, ::go)
            "wposition" -> WallpaperPosition(model, wallpapers, id, ::back)
            "wlive" -> LiveWallpapers(::back)
            "editor" -> {
                val app = all.find { it.key == id }
                if (app != null) IconEditorScreen(model, app, ::back)
                else Screen("Icon", ::back) { Text(if (apps == null) "Loading apps…" else "This app is not installed.") }
            }
        }
    }

    val scheme = MaterialTheme.colorScheme
    val icons = IconSettings(model.appearance.scale / 100f, resumed && model.home.secondHand) { repo.tick(it) }
    val badges = BadgeDisplay(model.badges, NotificationBadgeManager.counts)
    val removed = remember(resumes) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val animations = if (removed) model.animations.copy(off = true) else model.animations
    CompositionLocalProvider(LocalIcons provides icons, LocalBadges provides badges,
        LocalAnimations provides animations) {
        val content: @Composable () -> Unit = {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 16.dp)) {
                if (!isDefault) TextButton({ context.chooseHome() }) { Text("Not your default launcher. Set it") }
                key(mode) {
                    ModeBody(mode, false, Modifier.weight(1f).entrance(Anim.FADE, 100, Motion.MODE))
                }
            }
        }
        if (drawerShowing) DrawerBackground(model.drawer, Modifier.fillMaxSize(), content)
        else if (routes.isEmpty()) ModeFrame(mode, content)
        else if (routes.last().startsWith("modepreview:"))
            Box(Modifier.systemBarsPadding().padding(horizontal = 8.dp)) { Page(routes.last()) }
        else Surface(
            Modifier.fillMaxSize(), color = scheme.background.copy(alpha = 0.97f), contentColor = scheme.onBackground
        ) {
            Box(Modifier.systemBarsPadding().imePadding().padding(horizontal = 16.dp)) { Page(routes.last()) }
        }
        accessFor?.let { AccessDialog(it) { accessFor = null } }
    }
}

/** Blurs what is behind the window on Android 12+, where the device allows it. */
@Composable
private fun WindowBlur(radius: Int) {
    val window = (LocalContext.current as? android.app.Activity)?.window ?: return
    if (Build.VERSION.SDK_INT < 31) return
    DisposableEffect(radius) {
        if (radius > 0) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = radius * 3 }
        }
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND) }
    }
}
