package com.x255.launcher

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

class Store(private val prefs: SharedPreferences) {
    var favorites: List<String>
        get() = prefs.getString("favorites", null)?.split('\n')?.filter { it.isNotEmpty() }
            ?: prefs.getStringSet("fav", emptySet())!!.sorted() // 0.1 format
        set(v) = prefs.edit().putString("favorites", v.joinToString("\n")).apply()
    var hidden: Set<String>
        get() = prefs.getStringSet("hidden", emptySet())!!.toSet()
        set(v) = prefs.edit().putStringSet("hidden", v).apply()
    var layout: Layout
        get() {
            val raw = prefs.getString("layout", null)
            val result = Layout.decode(raw)
            // keep the original if reading it changed anything
            if (raw != null && raw != result.encode()) prefs.edit().putString("layout_backup", raw).apply()
            return result
        }
        set(v) = prefs.edit().putString("layout", v.encode()).apply()
    var iconPack: String?
        get() = prefs.getString("iconPack", null)
        set(v) = prefs.edit().putString("iconPack", v).apply()
    fun iconChoice(key: String) = IconChoice.decode(prefs.getString("icon.$key", null))
    fun setIconChoice(key: String, value: IconChoice) =
        prefs.edit().putString("icon.$key", value.encode()).apply()
    val iconChoices: Map<String, IconChoice>
        get() = prefs.all.keys.filter { it.startsWith("icon.") }
            .associate { it.removePrefix("icon.") to iconChoice(it.removePrefix("icon.")) }

    /** Migrated from v0.10 on first read; the old "categories" value is left in place. */
    var library: Library
        get() = prefs.getString("library", null)?.let(Library::decode)
            ?: Library.migrate(prefs.getString("categories", null)).also { library = it }
        set(v) = prefs.edit().putString("library", v.encode()).apply()
    var drawer: DrawerSettings
        get() = prefs.getString("drawer", null)?.let(DrawerSettings::decode)
            ?: DrawerSettings.migrate(
                prefs.getInt("drawerStyle", 0), prefs.getInt("drawerSort", 0), prefs.getInt("drawerCols", 4),
                prefs.getInt("drawerRows", 5), prefs.getInt("drawerIcon", 48), prefs.getBoolean("labels", true)
            ).also { drawer = it }
        set(v) = prefs.edit().putString("drawer", v.encode()).apply()
    var appearance: IconAppearance
        get() = IconAppearance.decode(prefs.getString("appearance", "")!!)
        set(v) = prefs.edit().putString("appearance", v.encode()).apply()
    var manualOrder: List<String>
        get() = decList(prefs.getString("manualOrder", "")!!)
        set(v) = prefs.edit().putString("manualOrder", encList(v)).apply()
    var searchHistory: List<String>
        get() = decList(prefs.getString("searchHistory", "")!!)
        set(v) = prefs.edit().putString("searchHistory", encList(v)).apply()
    var home: HomeAppearance
        get() = HomeAppearance.decode(prefs.getString("home", "")!!)
        set(v) = prefs.edit().putString("home", v.encode()).apply()
    var dock: DockAppearance
        get() = DockAppearance.decode(prefs.getString("dock", "")!!)
        set(v) = prefs.edit().putString("dock", v.encode()).apply()
    var gestures: GestureConfiguration
        get() = GestureConfiguration.decode(prefs.getString("gestures", "")!!)
        set(v) = prefs.edit().putString("gestures", v.encode()).apply()
    var wallpaper: WallpaperConfiguration
        get() = decodeWallpaperConfiguration(prefs.getString("wallpaper", "")!!)
        set(v) = prefs.edit().putString("wallpaper", v.encode()).apply()
    var wallpaperSource: String
        get() = prefs.getString("wallpaperSource", "")!!
        set(v) = prefs.edit().putString("wallpaperSource", v).apply()
    var scrollMode: ScrollMode
        get() = enumOr(prefs.getString("scrollMode", null), ScrollMode.STATIC)
        set(v) = prefs.edit().putString("scrollMode", v.name).apply()
    var favoriteWallpapers: Set<String>
        get() = prefs.getStringSet("favoriteWallpapers", emptySet())!!.toSet()
        set(v) = prefs.edit().putStringSet("favoriteWallpapers", v).apply()

    var modes: LauncherModeManager
        get() = LauncherModeManager(
            enumOr(prefs.getString("mode", null), if (flag("classic", false)) LauncherMode.CLASSIC else LauncherMode.MINIMAL),
            LauncherMode.entries.find { it.name == prefs.getString("previousMode", null) })
        set(v) = prefs.edit().putString("mode", v.current.name).putString("previousMode", v.previous?.name)
            .putBoolean("classic", v.current == LauncherMode.CLASSIC).apply()
    var minimal: MinimalConfiguration
        get() = MinimalConfiguration.decode(prefs.getString("minimal", "")!!)
        set(v) = prefs.edit().putString("minimal", v.encode()).apply()
    var productivity: ProductivityConfiguration
        get() = ProductivityConfiguration.decode(prefs.getString("productivity", "")!!)
        set(v) = prefs.edit().putString("productivity", v.encode()).apply()
    var todos: List<Todo>
        get() = decodeTodos(prefs.getString("todos", "")!!)
        set(v) = prefs.edit().putString("todos", encodeTodos(v)).apply()
    var notes: List<Note>
        get() = decodeNotes(prefs.getString("notes", "")!!)
        set(v) = prefs.edit().putString("notes", encodeNotes(v)).apply()
    var badges: BadgeConfiguration
        get() = BadgeConfiguration.decode(prefs.getString("badges", "")!!)
        set(v) = prefs.edit().putString("badges", v.encode()).apply()
    var animations: AnimationConfiguration
        get() = AnimationConfiguration.decode(prefs.getString("animations", "")!!)
        set(v) = prefs.edit().putString("animations", v.encode()).apply()
    var searchSources: Set<SearchSource>
        get() = prefs.getString("searchSources", null)?.let { text ->
            val names = decList(text)
            SearchSource.entries.filter { it.name in names }.toSet()
        }?.ifEmpty { null } ?: SearchSource.entries.toSet()
        set(v) = prefs.edit().putString("searchSources", encList(v.map { it.name })).apply()

    /* A mode may keep its own favorites and hidden apps. The shared lists are never touched by that. */
    fun ownFavorites(mode: LauncherMode) = flag("own.favorites.${mode.name}", false)
    fun ownHidden(mode: LauncherMode) = flag("own.hidden.${mode.name}", false)

    fun favoritesFor(mode: LauncherMode): List<String> =
        (if (!ownFavorites(mode)) favorites
        else prefs.getString("favorites.${mode.name}", "")!!.split('\n').filter { it.isNotEmpty() }).distinct()
    fun setFavoritesFor(mode: LauncherMode, list: List<String>) {
        if (!ownFavorites(mode)) favorites = list
        else prefs.edit().putString("favorites.${mode.name}", list.joinToString("\n")).apply()
    }
    fun hiddenFor(mode: LauncherMode): Set<String> =
        if (!ownHidden(mode)) hidden else prefs.getStringSet("hidden.${mode.name}", emptySet())!!.toSet()
    fun setHiddenFor(mode: LauncherMode, set: Set<String>) {
        if (!ownHidden(mode)) hidden = set else prefs.edit().putStringSet("hidden.${mode.name}", set).apply()
    }

    /** Starts as a copy of the shared list. Switching it off keeps the copy for next time. */
    fun setOwnFavorites(mode: LauncherMode, own: Boolean) {
        if (own && !prefs.contains("favorites.${mode.name}"))
            prefs.edit().putString("favorites.${mode.name}", favorites.joinToString("\n")).apply()
        setFlag("own.favorites.${mode.name}", own)
    }
    fun setOwnHidden(mode: LauncherMode, own: Boolean) {
        if (own && !prefs.contains("hidden.${mode.name}"))
            prefs.edit().putStringSet("hidden.${mode.name}", hidden).apply()
        setFlag("own.hidden.${mode.name}", own)
    }

    fun gesturesFor(mode: LauncherMode) =
        if (mode == LauncherMode.CLASSIC) gestures
        else GestureConfiguration.decode(prefs.getString("gestures.${mode.name}", "")!!, mode)
    fun setGesturesFor(mode: LauncherMode, value: GestureConfiguration) {
        if (mode == LauncherMode.CLASSIC) gestures = value
        else prefs.edit().putString("gestures.${mode.name}", value.encode()).apply()
    }

    fun clearIconChoices() {
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith("icon.") }.forEach { edit.remove(it) }
        edit.apply()
    }

    fun snapshot(): Map<String, Any?> = prefs.all

    /** Writes a restore in one step. False when it could not be saved. */
    fun restore(plan: RestoreManager): Boolean {
        val edit = prefs.edit()
        plan.remove.forEach { edit.remove(it) }
        plan.write.forEach { (key, value) ->
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        return edit.commit()
    }

    /** Widget ids belong to this device, so these are never part of a backup. */
    fun modeWidgets(mode: LauncherMode) = decodeWidgets(prefs.getString("widgets.${mode.name}", "")!!)
    fun setModeWidgets(mode: LauncherMode, list: List<ModeWidget>) =
        prefs.edit().putString("widgets.${mode.name}", encodeWidgets(list)).apply()

    /** Versioned upgrades, run once at startup. */
    fun migrate() {
        val version = prefs.getInt("schema", 11)
        if (version < 12) {
            val edit = prefs.edit()
            // 0.12 keeps home labels with the other home-screen settings
            if (!prefs.contains("home"))
                edit.putString("home", HomeAppearance(labels = prefs.getBoolean("labels", true)).encode())
            prefs.getString("layout", null)?.let { edit.putString("layout_backup_0_11", it) }
            edit.putInt("schema", 12).apply()
        }
        if (version < 13) {
            val edit = prefs.edit()
            // the earlier list home screen continues as Minimal Mode, with the same clock, date and favorites
            val classic = flag("classic", false)
            if (!prefs.contains("mode"))
                edit.putString("mode", (if (classic) LauncherMode.CLASSIC else LauncherMode.MINIMAL).name)
            if (!prefs.contains("minimal")) edit.putString("minimal", MinimalConfiguration(
                clock = flag("clock", true), date = flag("date", true), dim = home.dim,
                favoriteCount = maxOf(8, favorites.size).coerceAtMost(100)).encode())
            prefs.getString("layout", null)?.let { edit.putString("layout_backup_0_12", it) }
            edit.putInt("schema", 13).apply()
        }
        if (version < 14) {
            // 0.14 only adds settings; the copy of the layout is a precaution
            val edit = prefs.edit()
            prefs.getString("layout", null)?.let { edit.putString("layout_backup_0_13", it) }
            edit.putInt("schema", 14).apply()
        }
    }
    fun flag(name: String, default: Boolean) = prefs.getBoolean(name, default)
    fun setFlag(name: String, value: Boolean) = prefs.edit().putBoolean(name, value).apply()
    fun prune(installed: (String) -> Boolean) {
        favorites = valid(favorites, installed)
        hidden = valid(hidden, installed).toSet()
        LauncherMode.entries.forEach { mode ->
            if (ownFavorites(mode)) setFavoritesFor(mode, valid(favoritesFor(mode), installed))
            if (ownHidden(mode)) setHiddenFor(mode, valid(hiddenFor(mode), installed).toSet())
        }
    }
}

data class App(val key: String, val label: String, val pkg: String, val system: Boolean, val icon: ImageBitmap,
               val installed: Long = 0, val category: Int = -1, val clock: Boolean = false)

class Repository(private val context: Context, private val store: Store) {
    private val launcher = context.getSystemService(LauncherApps::class.java)
    private val icons = ConcurrentHashMap<String, Rendered>()
    val renderer = IconRenderer(context)
    @Volatile private var signature = ""
    @Volatile private var minute = 0L
    @Volatile private var day = 0

    fun clearIcons() { icons.clear(); clocks.clear(); renderer.clear() }

    private fun usedPacks(): Set<String> =
        (store.iconChoices.values.filterIsInstance<IconChoice.FromPack>().map { it.pkg } +
            listOfNotNull(store.iconPack)).toSet()

    fun evict(pkg: String) {
        if (pkg in usedPacks()) clearIcons()
        icons.keys.removeAll { it.startsWith("$pkg/") }
    }

    /** Drops calendar and clock icons that are out of date. True when something needs redrawing. */
    fun refreshDynamic(): Boolean {
        val now = Calendar.getInstance()
        val newMinute = now.timeInMillis / 60_000
        val newDay = now.get(Calendar.DAY_OF_YEAR)
        val stale = icons.filterValues {
            it.dynamic == Dynamic.CLOCK && newMinute != minute || it.dynamic == Dynamic.CALENDAR && newDay != day
        }.keys
        minute = newMinute
        day = newDay
        stale.forEach { icons.remove(it) }
        return stale.isNotEmpty()
    }

    private fun activity(key: String): LauncherActivityInfo? = runCatching {
        val component = ComponentName.unflattenFromString(key)!!
        launcher.getActivityList(component.packageName, Process.myUserHandle())
            .find { it.componentName == component }
    }.getOrNull()

    /** An icon as it would look with the given choice and pack, without saving anything. */
    fun preview(key: String, choice: IconChoice, pack: String?, look: IconAppearance = store.appearance): ImageBitmap {
        val info = activity(key)
        return renderer.render(key, { info?.getIcon(0) }, choice, pack, look).bitmap.asImageBitmap()
    }

    private val clocks = ConcurrentHashMap<String, LauncherActivityInfo>()

    /** A clock icon with its second hand set to now. */
    fun tick(key: String): ImageBitmap? {
        val info = clocks[key] ?: activity(key)?.also { clocks[key] = it } ?: return null
        return renderer.render(key, { info.getIcon(0) }, store.iconChoice(key), store.iconPack, store.appearance,
            seconds = true).bitmap.asImageBitmap()
    }

    /** Reports package changes on the main thread. Returns a function that stops watching. */
    fun watch(onChange: () -> Unit): () -> Unit {
        fun changed(vararg packages: String) { packages.forEach { evict(it) }; onChange() }
        val callback = object : LauncherApps.Callback() {
            override fun onPackageAdded(p: String, u: UserHandle) = changed(p)
            override fun onPackageRemoved(p: String, u: UserHandle) {
                if (u == Process.myUserHandle()) {
                    store.prune { it != p }
                    store.layout = store.layout.without(p)
                    store.library = store.library.without(p)
                    store.manualOrder = store.manualOrder.filterNot { it.startsWith("app:$p/") }
                    store.productivity = store.productivity.without(p)
                }
                changed(p)
            }
            override fun onPackageChanged(p: String, u: UserHandle) = changed(p)
            override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = changed(*p)
            override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = changed(*p)
        }
        launcher.registerCallback(callback, Handler(Looper.getMainLooper()))
        return { launcher.unregisterCallback(callback) }
    }

    /** Call off the main thread. */
    fun load(): List<App> {
        store.prune { true } // malformed and duplicate entries only
        val pack = store.iconPack
        val look = store.appearance
        // redraw everything when a pack was updated or removed, or the look changed
        val next = usedPacks().sorted().joinToString { p ->
            p + runCatching { context.packageManager.getPackageInfo(p, 0).lastUpdateTime }.getOrDefault(0L)
        } + pack + look.encode() + context.resources.configuration.uiMode
        if (next != signature) { clearIcons(); signature = next }
        val order = appOrder()
        return launcher.getActivityList(null, Process.myUserHandle())
            .filter { it.componentName.packageName != context.packageName }
            .mapNotNull { runCatching {
                val key = it.componentName.flattenToString()
                val icon = icons.getOrPut(key) {
                    renderer.render(key, { it.getIcon(0) }, store.iconChoice(key), pack, look)
                }
                App(key, it.label.toString(), it.componentName.packageName,
                    it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                    icon.bitmap.asImageBitmap(), it.firstInstallTime, it.applicationInfo.category,
                    icon.dynamic == Dynamic.CLOCK)
            }.getOrNull() }
            .sortedWith { a, b -> order.compare(a.label, b.label) }
    }
}
