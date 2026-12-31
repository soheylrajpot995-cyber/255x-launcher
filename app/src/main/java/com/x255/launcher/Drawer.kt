@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.x255.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Something a gesture asked the drawer to do. */
data class DrawerRequest(val search: Boolean = false, val folder: String? = null)

@Composable
fun Drawer(
    model: AppModel, apps: List<App>, favorites: List<String>, hidden: Set<String>, searchHidden: Boolean,
    query: String, onQuery: (String) -> Unit, usage: Usage, launch: (App) -> Unit, menu: AppMenu,
    navigate: (String) -> Unit, request: DrawerRequest?, handled: () -> Unit, modifier: Modifier
) {
    val settings = model.drawer
    val library = model.library
    val byKey = apps.associateBy { it.key }
    val visible = apps.filter { it.key !in hidden }
    var chosen by rememberSaveable { mutableStateOf(library.defaultTab) }
    var openFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    // a gesture asked for search or a folder
    LaunchedEffect(request) {
        if (request != null) {
            openFolder = request.folder
            if (request.search) searchFocus.requestFocus()
            handled()
        }
    }

    fun inTab(tab: Tab, app: App) =
        library.inTab(tab, app.key, app.key in favorites, app.system, categoryName(app.category))
    val tabs = library.visibleTabs { tab -> library.foldersIn(tab).isNotEmpty() || visible.any { inTab(tab, it) } }
    val tab = tabs.find { it.id == chosen } ?: tabs.find { it.id == library.defaultTab } ?: tabs.first()

    fun folderApps(folder: DrawerFolder) = folder.apps.mapNotNull { byKey[it] }.filter { it.key !in hidden }
    fun itemsOf(folders: List<DrawerFolder>, list: List<App>): List<DrawerItem> {
        val order = appOrder()
        val alphabetical = (folders.map { DrawerItem.FolderItem(it, folderApps(it)) } + list.map { DrawerItem.AppItem(it) })
            .sortedWith { a: DrawerItem, b: DrawerItem -> order.compare(a.label, b.label) }
        fun members(item: DrawerItem) = when (item) {
            is DrawerItem.AppItem -> listOf(item.app)
            is DrawerItem.FolderItem -> item.apps
        }
        return sortItems(alphabetical, settings.sort, { it.key },
            installed = { i -> members(i).maxOfOrNull { it.installed } ?: 0 },
            uses = { i -> members(i).map { it.pkg }.distinct().sumOf { usage.opens[it] ?: 0 } },
            lastUsed = { i -> members(i).maxOfOrNull { usage.lastUsed[it.pkg] ?: 0 } ?: 0 },
            manual = model.manualOrder)
    }

    val folders = library.foldersIn(tab)
    val foldered = if (settings.hideFoldered) folders.flatMap { it.apps }.toSet() else emptySet()
    val shown = itemsOf(folders, visible.filter { inTab(tab, it) && it.key !in foldered })

    fun reorder(dragged: String, target: String) {
        // the saved order covers everything, so other tabs keep their arrangement
        val full = itemsOf(library.folders, apps).map { it.key }
        model.manualOrder = reorderWithin(full, shown.map { it.key }, dragged, target)
    }

    fun open(app: App) { if (query.isNotBlank()) model.remember(query); launch(app) }

    val searching = query.isNotBlank()
    BackHandler(searching) { onQuery("") }

    val scope = if (settings.searchTab) visible.filter { inTab(tab, it) } else visible
    val results: List<App> = if (!searching) emptyList() else {
        val pool = scope + if (searchHidden) apps.filter { it.key in hidden && (!settings.searchTab || inTab(tab, it)) }
            else emptyList()
        val docs = pool.map { app ->
            SearchDoc(app.key, app.label, app.pkg,
                categories = library.categories.filter { app.key in it.apps }.map { it.name } +
                    listOfNotNull(categoryName(app.category)),
                folders = library.folders.filter { app.key in it.apps }.map { it.name },
                tabs = library.tabs.filter { !it.hidden && it.id != Tab.ALL && inTab(it, app) }.map { it.name })
        }
        search(docs, query).mapNotNull { byKey[it] }
    }

    Column(modifier.padding(horizontal = 8.dp).entrance(settings.anim, settings.speed)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query, onQuery, Modifier.weight(1f).focusRequester(searchFocus).onFocusChanged { focused = it.isFocused }, singleLine = true,
                placeholder = { Text(if (settings.searchTab) "Search ${tab.name}" else "Search apps") },
                trailingIcon = { if (query.isNotEmpty()) TextButton({ onQuery("") }) { Text("✕") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { results.firstOrNull()?.let(::open) })
            )
            TextButton({ navigate("drawer") }) { Text("Options") }
        }

        if (focused && !searching && settings.history && model.history.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                model.history.forEach { SuggestionChip({ onQuery(it) }, { Text(it) }) }
                TextButton({ model.history = emptyList() }) { Text("Clear") }
            }
        }

        if (searching) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(settings.searchTab, { model.drawer = settings.copy(searchTab = true) }, { Text("This tab") })
                FilterChip(!settings.searchTab, { model.drawer = settings.copy(searchTab = false) }, { Text("All apps") })
            }
            val tabHits = tabs.filter { matchRange(it.name, query) != null }
            val categoryHits = library.categories.filter { matchRange(it.name, query) != null }
            val folderHits = library.folders.filter { matchRange(it.name, query) != null }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                tabHits.forEach { t -> SuggestionChip({ chosen = t.id; onQuery("") }, { Text("Tab: ${t.name}") }) }
                categoryHits.forEach { c -> SuggestionChip({ onQuery(c.name) }, { Text("Category: ${c.name}") }) }
                folderHits.forEach { f -> SuggestionChip({ openFolder = f.id }, { Text("Folder: ${f.name}") }) }
            }
        } else {
            TabBar(tabs, tab, settings) { chosen = it; openFolder = null }
        }

        val folder = openFolder?.let(library::folder)
        if (folder != null) {
            if (folder.style == FolderStyle.EXPANDED) BackHandler { openFolder = null }
            FolderView(model, folder, folderApps(folder), { open(it) }, menu,
                edit = { openFolder = null; navigate("folder:${folder.id}") }, close = { openFolder = null })
        }

        if (searching) {
            if (results.isEmpty()) Column(
                Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally
            ) {
                Text("No apps match “${query.trim()}”")
                if (settings.searchTab) TextButton({ model.drawer = settings.copy(searchTab = false) }) {
                    Text("Search all apps")
                }
            } else LazyColumn(Modifier.weight(1f)) {
                items(results, key = { it.key }) { AppCell(it, settings, true, query, { a -> open(a) }, menu) }
            }
        } else {
            if (shown.isEmpty()) Text("No apps in this tab")
            fun addToFolder(app: String, folder: String) {
                library.folder(folder)?.let { model.library = library.update(it.copy(apps = (it.apps + app).distinct())) }
            }
            DrawerContent(shown, settings, ::reorder, ::addToFolder, Modifier.weight(1f).fillMaxWidth(),
                launch = { open(it) }, openFolder = { openFolder = it },
                editFolder = { navigate("folder:$it") }, menu = menu)
        }
    }
}

@Composable
private fun TabBar(tabs: List<Tab>, selected: Tab, settings: DrawerSettings, pick: (String) -> Unit) {
    val row = if (settings.tabScroll) Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        else Modifier.fillMaxWidth()
    Row(row, Arrangement.spacedBy(4.dp)) {
        tabs.forEach { tab ->
            val text = when (settings.tabStyle) {
                TabStyle.TEXT -> tab.name
                TabStyle.ICON -> tab.icon.ifEmpty { tab.name }
                TabStyle.BOTH -> (tab.icon + " " + tab.name).trim()
            }
            val share = if (settings.tabScroll) Modifier else Modifier.weight(1f)
            if (settings.tabPills) FilterChip(tab.id == selected.id, { pick(tab.id) }, { Text(text, maxLines = 1) }, share)
            else Column(share.clickable { pick(tab.id) }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, maxLines = 1,
                    color = if (tab.id == selected.id) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                if (tab.id == selected.id) HorizontalDivider(Modifier.width(24.dp), 2.dp, MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** The grid, list or pages of a tab, with drag reordering when the sort is Custom order. */
@Composable
private fun DrawerContent(
    items: List<DrawerItem>, settings: DrawerSettings, reorder: (String, String) -> Unit,
    addToFolder: (app: String, folder: String) -> Unit, modifier: Modifier,
    launch: (App) -> Unit, openFolder: (String) -> Unit, editFolder: (String) -> Unit, menu: AppMenu
) {
    val manual = settings.sort == DrawerSort.MANUAL
    val state = remember { ReorderState() }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val row = settings.style == DrawerStyle.LIST || settings.style == DrawerStyle.COMPACT
    val paged = settings.style == DrawerStyle.PAGES
    val horizontal = !row && (settings.direction == Direction.HORIZONTAL ||
        settings.direction == Direction.DEFAULT && paged)
    val gridState = rememberLazyGridState()
    val perPage = settings.cols * settings.rows
    val pageCount = maxOf(1, (items.size + perPage - 1) / perPage)
    val pager = rememberPagerState { pageCount }

    @Composable
    fun cell(item: DrawerItem, outer: Modifier) {
        val tap = {
            when (item) {
                is DrawerItem.AppItem -> launch(item.app)
                is DrawerItem.FolderItem -> openFolder(item.folder.id)
            }
        }
        Box(outer.reorderItem(state, item.key).alpha(if (state.dragging == item.key) 0.3f else 1f)) {
            // holding is handled by the reorder box, which also supports dragging onto folders
            ItemCell(item, settings, row, "", Modifier.clickable(onClick = tap))
            if (item is DrawerItem.AppItem) menu(item.app, menuFor == item.key) { menuFor = null }
            else DropdownMenu(menuFor == item.key, { menuFor = null }) {
                DropdownMenuItem({ Text("Edit folder") }, {
                    menuFor = null
                    editFolder((item as DrawerItem.FolderItem).folder.id)
                })
            }
        }
    }

    fun joins(dragged: String, target: String) = dragged.startsWith("app:") && target.startsWith("folder:")
    ReorderBox(
        true, state,
        move = { dragged, target ->
            // apps dropped on a folder join it, so folders are not pushed out of the way
            if (manual && !joins(dragged, target)) {
                // keep the scroll position instead of following the first item when it moves
                if (!paged) gridState.requestScrollToItem(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
                reorder(dragged, target)
            }
        },
        hold = { menuFor = it },
        edge = { x, y ->
            if (paged) {
                delay(700)
                val step = if (horizontal) x else y
                val next = pager.currentPage + step
                if (step != 0 && next in 0 until pager.pageCount) pager.animateScrollToPage(next)
            } else {
                gridState.scrollBy((if (horizontal) x else y) * 24f)
                delay(16)
            }
        },
        ghost = { key -> items.find { it.key == key }?.let { ItemIcon(it, settings.iconSize) } },
        modifier = modifier,
        drop = { dragged, target ->
            if (target != null && joins(dragged, target))
                addToFolder(dragged.removePrefix("app:"), target.removePrefix("folder:"))
        }
    ) {
        val padding = PaddingValues(settings.padding.dp)
        val across = Arrangement.spacedBy(settings.hSpacing.dp)
        val down = Arrangement.spacedBy(settings.vSpacing.dp)
        if (paged) {
            val page: @Composable (Int) -> Unit = { p ->
                val lines = items.drop(p * perPage).take(perPage).chunked(settings.cols)
                Column(Modifier.fillMaxSize().padding(padding), down) {
                    repeat(settings.rows) { r ->
                        Row(Modifier.weight(1f), across) {
                            repeat(settings.cols) { c ->
                                Box(Modifier.weight(1f)) {
                                    lines.getOrNull(r)?.getOrNull(c)?.let { key(it.key) { cell(it, Modifier) } }
                                }
                            }
                        }
                    }
                }
            }
            if (horizontal) HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = state.dragging == null) { page(it) }
            else VerticalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = state.dragging == null) { page(it) }
        } else if (horizontal) BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth / settings.cols
            LazyHorizontalGrid(
                GridCells.Fixed(settings.rows), Modifier.fillMaxSize(), gridState, padding,
                horizontalArrangement = across, verticalArrangement = down,
                userScrollEnabled = state.dragging == null
            ) { items(items, key = { it.key }) { cell(it, Modifier.width(width)) } }
        } else LazyVerticalGrid(
            GridCells.Fixed(if (row) 1 else settings.cols), Modifier.fillMaxSize(), gridState, padding,
            verticalArrangement = down, horizontalArrangement = across, userScrollEnabled = state.dragging == null
        ) { items(items, key = { it.key }) { cell(it, Modifier) } }
    }
}
