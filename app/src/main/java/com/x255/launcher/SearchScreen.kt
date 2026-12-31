@file:OptIn(ExperimentalLayoutApi::class)

package com.x255.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Settings pages that search can open: title, route and other words for them, separated by commas. */
val settingsPages = listOf(
    Triple("Settings", "main", "options, preferences"),
    Triple("Launcher modes", "modes", "classic, productivity, minimal, switch, preview"),
    Triple("Classic Mode settings", "classicset", "show clock, show date, separate favorites, separate hidden apps"),
    Triple("Productivity Mode settings", "productivity", "pages, sections, dock, theme, accent, cards, columns, background, half width"),
    Triple("Minimal Mode settings", "minimal", "font, text size, row spacing, app icons, sort, a to z bar, one-handed, clock format, favorites, theme"),
    Triple("Search settings", "usettings", "recent searches, history, sources, hidden apps"),
    Triple("Notification indicators", "badges", "dots, badges, counts, notification access"),
    Triple("Animations", "animations", "motion, transitions, reduced motion, speed, intensity"),
    Triple("Home screen appearance", "homelook", "grid, icon size, labels, columns, rows, padding, dimming"),
    Triple("Dock appearance", "docklook", "dock height, dock color, corner radius"),
    Triple("App drawer", "drawer", "grid, tabs, categories, sorting, drawer search"),
    Triple("Folders", "folderset", "groups, folder animations"),
    Triple("Icon packs", "packs", "theme, pack"),
    Triple("Icon appearance", "iconlook", "shape, size, padding, background"),
    Triple("Gestures", "gestures", "swipe, tap, double tap, pinch, long press"),
    Triple("Wallpaper", "wallpaper", "background, lock screen, live wallpaper, scrolling"),
    Triple("Widgets", "widgetset", "clock, weather"),
    Triple("Backup and restore", "backup", "export, import, archive, undo"),
    Triple("Reset settings", "reset", "default, defaults, restore defaults"),
    Triple("Hidden apps", "hidden", "restore, unhide")
)

fun searchItems(
    model: AppModel, apps: List<App>, favorites: List<String>, hidden: Set<String>, searchHidden: Boolean,
    layout: Layout
): List<SearchItem> = buildList {
    val findable = apps.filter { it.key !in hidden || searchHidden }
    val byKey = findable.associateBy { it.key }
    findable.forEach { add(SearchItem(SearchSource.APPS, it.key, it.label, it.pkg, listOf(it.pkg))) }
    favorites.mapNotNull { byKey[it] }.forEach {
        add(SearchItem(SearchSource.FAVORITES, it.key, it.label, "Favorite", listOf(it.pkg)))
    }
    fun shortcut(key: String, place: String) {
        byKey[key]?.let { add(SearchItem(SearchSource.SHORTCUTS, key, it.label, place)) }
    }
    layout.items.forEach { (slot, entry) ->
        val place = if (slot.page == DOCK) "Classic dock" else "Classic home, page ${slot.page + 1}"
        when (entry) {
            is Entry.Shortcut -> shortcut(entry.key, place)
            is Entry.Folder -> add(SearchItem(SearchSource.FOLDERS,
                "home:${slot.page},${slot.col},${slot.row}", entry.name, place))
            is Entry.Widget -> {}
        }
    }
    val p = model.productivity
    p.shortcuts.forEach { shortcut(it, "Productivity shortcuts") }
    p.dock.forEach { shortcut(it, "Productivity dock") }
    p.folders.forEach { add(SearchItem(SearchSource.FOLDERS, "prod:${it.id}", it.name, "Productivity folder")) }
    val library = model.library
    library.folders.forEach { add(SearchItem(SearchSource.FOLDERS, "drawer:${it.id}", it.name, "Drawer folder")) }
    library.tabs.filter { !it.hidden }.forEach {
        add(SearchItem(SearchSource.TABS, "tab:${it.id}", it.name, "Drawer tab"))
    }
    library.categories.forEach { add(SearchItem(SearchSource.CATEGORIES, "cat:${it.id}", it.name, "Drawer category")) }
    settingsPages.forEach { (title, route, words) ->
        add(SearchItem(SearchSource.SETTINGS, route, title, "Setting", words.split(',').map { it.trim() }))
    }
    fun action(id: String, title: String, words: String = "") =
        add(SearchItem(SearchSource.ACTIONS, id, title, "Action", words.split(' ').filter { it.isNotEmpty() }))
    LauncherMode.entries.forEach { action("mode:${it.name}", "Switch to ${it.title} Mode") }
    action("drawer", "Open app drawer", "all apps")
    action("default", "Set default launcher", "home app")
    ActionType.entries.filter { it.system && ActionService.supported(it) }
        .forEach { action("system:${it.name}", it.title) }
}

private fun highlight(text: String, query: String, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text)
    matchRange(text, query)?.let { addStyle(style, it.first, (it.last + 1).coerceAtMost(text.length)) }
}

@Composable
fun UnifiedSearch(
    model: AppModel, apps: List<App>, favorites: List<String>, hidden: Set<String>, searchHidden: Boolean,
    layout: Layout, open: (SearchItem) -> Unit, back: () -> Unit, settings: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState()
    val manager = remember(apps, favorites, hidden, searchHidden, layout, model.library, model.productivity) {
        UnifiedSearchManager(searchItems(model, apps, favorites, hidden, searchHidden, layout))
    }
    val sources = model.searchSources
    val results = remember(manager, query, sources) { manager.search(query, sources) }
    val byKey = remember(apps) { apps.associateBy { it.key } }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query, sources) { selected = 0 }
    LaunchedEffect(selected) { if (selected in results.indices) list.animateScrollToItem(selected) }

    fun choose(item: SearchItem) { model.remember(query); open(item) }

    Column(Modifier.fillMaxSize().entrance(Anim.FADE, 100, Motion.SEARCH)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(back) { Text("‹ Back") }
            OutlinedTextField(
                query, { query = it },
                Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) false
                    else when (event.key) {
                        Key.DirectionDown -> { selected = moveSelection(selected, 1, results.size); true }
                        Key.DirectionUp -> { selected = moveSelection(selected, -1, results.size); true }
                        Key.Enter, Key.NumPadEnter -> { results.getOrNull(selected)?.let { choose(it) }; true }
                        else -> false
                    }
                },
                singleLine = true, placeholder = { Text("Search everything") },
                trailingIcon = { if (query.isNotEmpty()) TextButton({ query = "" }) { Text("✕") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { results.getOrNull(selected)?.let { choose(it) } })
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val all = SearchSource.entries.toSet()
            FilterChip(sources == all, { model.searchSources = all }, { Text("All") })
            SearchSource.entries.forEach { source ->
                FilterChip(sources != all && source in sources, {
                    // from "All", tapping one source searches only that one
                    val next = if (sources == all) setOf(source)
                        else if (source in sources) sources - source else sources + source
                    model.searchSources = next.ifEmpty { all }
                }, { Text(source.title) })
            }
        }
        LazyColumn(Modifier.weight(1f), state = list) {
            if (query.isBlank()) {
                if (model.drawer.history && model.history.isNotEmpty()) {
                    item { Text("Recent searches", style = MaterialTheme.typography.titleSmall) }
                    items(model.history) { past ->
                        Text(past, Modifier.fillMaxWidth().clickable { query = past }.padding(12.dp))
                    }
                    item { TextButton({ model.history = emptyList() }) { Text("Clear search history") } }
                }
            } else {
                if (results.isEmpty()) item { Text("Nothing matches “${query.trim()}”", Modifier.padding(16.dp)) }
                itemsIndexed(results) { index, item ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (index == selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { choose(item) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val app = byKey[item.id]
                        if (app != null) AppIcon(app, 36, description = null)
                        else Box(Modifier.size(36.dp), Alignment.Center) { Text("›", fontSize = 20.sp) }
                        Spacer(Modifier.width(12.dp))
                        val marked = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Column {
                            Text(highlight(item.title, query, marked))
                            Text(highlight(item.subtitle, query, marked), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        TextButton(settings) { Text("Search settings") }
    }
}

/** The apps of a folder, tab or category, so any mode can show what search found. */
@Composable
fun CollectionScreen(
    model: AppModel, id: String, apps: List<App>, favorites: List<String>, hidden: Set<String>, layout: Layout,
    launch: (App) -> Unit, back: () -> Unit
) {
    val visible = apps.filter { it.key !in hidden }
    val byKey = visible.associateBy { it.key }
    val ref = id.substringAfter(':')
    val library = model.library
    var title = "Not found"
    var list = emptyList<App>()
    when (id.substringBefore(':')) {
        "drawer" -> library.folder(ref)?.let { f -> title = f.name; list = f.apps.mapNotNull { byKey[it] } }
        "prod" -> model.productivity.folders.find { it.id == ref }?.let { f ->
            title = f.name; list = f.apps.mapNotNull { byKey[it] }
        }
        "home" -> {
            val parts = ref.split(',').mapNotNull { it.toIntOrNull() }
            val folder = if (parts.size == 3) layout.items[Slot(parts[0], parts[1], parts[2])] as? Entry.Folder else null
            if (folder != null) { title = folder.name; list = folder.keys.mapNotNull { byKey[it] } }
        }
        "tab" -> library.tab(ref)?.let { tab ->
            title = tab.name
            list = visible.filter {
                library.inTab(tab, it.key, it.key in favorites, it.system, categoryName(it.category))
            }
        }
        "cat" -> library.category(ref)?.let { c -> title = c.name; list = visible.filter { it.key in c.apps } }
    }
    Screen(title, back) {
        if (list.isEmpty()) Text("No apps here")
        list.forEach { app ->
            Row(Modifier.fillMaxWidth().clickable { launch(app) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, 40, description = null)
                Spacer(Modifier.width(16.dp))
                Text(app.label, fontSize = 18.sp)
            }
        }
    }
}
