package com.x255.launcher

import androidx.compose.runtime.*

/** Observable settings and drawer data. Every setter saves immediately. */
class AppModel(val store: Store, val repo: Repository) {
    private val drawerState = mutableStateOf(store.drawer)
    var drawer: DrawerSettings
        get() = drawerState.value
        set(v) { drawerState.value = v; store.drawer = v }

    private val libraryState = mutableStateOf(store.library)
    var library: Library
        get() = libraryState.value
        set(v) { libraryState.value = v; store.library = v }

    private val orderState = mutableStateOf(store.manualOrder)
    var manualOrder: List<String>
        get() = orderState.value
        set(v) { orderState.value = v; store.manualOrder = v }

    private val historyState = mutableStateOf(store.searchHistory)
    var history: List<String>
        get() = historyState.value
        set(v) { historyState.value = v; store.searchHistory = v }

    private val appearanceState = mutableStateOf(store.appearance)
    var appearance: IconAppearance
        get() = appearanceState.value
        set(v) { appearanceState.value = v; store.appearance = v; iconsChanged() }

    private val packState = mutableStateOf(store.iconPack)
    var iconPack: String?
        get() = packState.value
        set(v) { packState.value = v; store.iconPack = v; iconsChanged() }

    private val homeState = mutableStateOf(store.home)
    var home: HomeAppearance
        get() = homeState.value
        set(v) { homeState.value = v; store.home = v }

    private val dockState = mutableStateOf(store.dock)
    var dock: DockAppearance
        get() = dockState.value
        set(v) { dockState.value = v; store.dock = v }

    private val gestureState = mutableStateOf(store.gestures)
    var gestures: GestureConfiguration
        get() = gestureState.value
        set(v) { gestureState.value = v; store.gestures = v }

    private val modeGestureState = mutableStateOf(
        LauncherMode.entries.filter { it != LauncherMode.CLASSIC }.associateWith { store.gesturesFor(it) })
    fun gesturesFor(mode: LauncherMode) =
        if (mode == LauncherMode.CLASSIC) gestures else modeGestureState.value.getValue(mode)
    fun setGesturesFor(mode: LauncherMode, value: GestureConfiguration) {
        if (mode == LauncherMode.CLASSIC) gestures = value
        else {
            modeGestureState.value = modeGestureState.value + (mode to value)
            store.setGesturesFor(mode, value)
        }
    }

    private val wallpaperState = mutableStateOf(store.wallpaper)
    var wallpaper: WallpaperConfiguration
        get() = wallpaperState.value
        set(v) { wallpaperState.value = v; store.wallpaper = v }

    private val scrollState = mutableStateOf(store.scrollMode)
    var scrollMode: ScrollMode
        get() = scrollState.value
        set(v) { scrollState.value = v; store.scrollMode = v }

    /** Which wallpaper the saved crop belongs to; a different one starts from the default. */
    fun cropFor(id: String) {
        if (store.wallpaperSource != id) {
            store.wallpaperSource = id
            wallpaper = WallpaperConfiguration()
        }
    }

    private val favoriteState = mutableStateOf(store.favoriteWallpapers)
    var favoriteWallpapers: Set<String>
        get() = favoriteState.value
        set(v) { favoriteState.value = v; store.favoriteWallpapers = v }

    private val modeState = mutableStateOf(store.modes)
    var modes: LauncherModeManager
        get() = modeState.value
        set(v) { modeState.value = v; store.modes = v }

    private val minimalState = mutableStateOf(store.minimal)
    var minimal: MinimalConfiguration
        get() = minimalState.value
        set(v) { minimalState.value = v; store.minimal = v }

    private val productivityState = mutableStateOf(store.productivity)
    var productivity: ProductivityConfiguration
        get() = productivityState.value
        set(v) { productivityState.value = v; store.productivity = v }

    private val todoState = mutableStateOf(store.todos)
    var todos: List<Todo>
        get() = todoState.value
        set(v) { todoState.value = v; store.todos = v }

    private val noteState = mutableStateOf(store.notes)
    var notes: List<Note>
        get() = noteState.value
        set(v) { noteState.value = v; store.notes = v }

    private val badgeState = mutableStateOf(store.badges)
    var badges: BadgeConfiguration
        get() = badgeState.value
        set(v) { badgeState.value = v; store.badges = v }

    private val animationState = mutableStateOf(store.animations)
    var animations: AnimationConfiguration
        get() = animationState.value
        set(v) { animationState.value = v; store.animations = v }

    private val sourceState = mutableStateOf(store.searchSources)
    var searchSources: Set<SearchSource>
        get() = sourceState.value
        set(v) { sourceState.value = v; store.searchSources = v }

    private var widgetVersion by mutableIntStateOf(0)
    fun modeWidgets(mode: LauncherMode): List<ModeWidget> {
        widgetVersion // observed, so screens redraw after a change
        return store.modeWidgets(mode)
    }
    /** A widget was placed by the widget controller, which writes to storage directly. */
    fun widgetsChanged() { widgetVersion++ }
    fun setModeWidgets(mode: LauncherMode, list: List<ModeWidget>) { store.setModeWidgets(mode, list); widgetVersion++ }

    var iconVersion by mutableIntStateOf(0)
        private set

    fun iconsChanged() { repo.clearIcons(); iconVersion++ }
    fun redraw() { iconVersion++ }

    fun setChoice(key: String, choice: IconChoice) { store.setIconChoice(key, choice); iconsChanged() }

    fun remember(query: String) {
        if (drawer.history) history = remembered(history, query)
    }

    /** Picks up changes made by the package watcher. */
    fun reload() {
        libraryState.value = store.library
        orderState.value = store.manualOrder
        productivityState.value = store.productivity
    }
}
