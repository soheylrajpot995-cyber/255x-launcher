@file:OptIn(ExperimentalFoundationApi::class)

package com.x255.launcher

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pages of cards over the user's own apps and local data, with a dock. */
@Composable
fun ProductivityHome(
    model: AppModel, apps: List<App>, pickable: List<App>, favorites: List<String>, usage: Usage,
    launch: (App) -> Unit, menu: FavoriteMenu, widgets: WidgetController, resumes: Int, homePresses: Int,
    search: () -> Unit, navigate: (String) -> Unit, setFavorites: (List<String>) -> Unit,
    perform: (GestureAction) -> Unit, modifier: Modifier
) {
    val c = model.productivity
    val byKey = pickable.associateBy { it.key }
    val pager = rememberPagerState { c.pageNames.size }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var folderId by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<String?>(null) } // "shortcuts", "dock", "favorites" or a folder id
    var addingWidget by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }
    var editPage by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(homePresses) {
        if (homePresses > 0) { editing = false; folderId = null; pager.scrollToPage(0) }
    }
    BackHandler(editing) { editing = false }
    val gestures = model.gesturesFor(LauncherMode.PRODUCTIVITY)
    fun startEditing() { editPage = pager.currentPage; editing = true }
    fun act(action: GestureAction) { if (action.type == ActionType.EDIT_MODE) startEditing() else perform(action) }
    val lists = remember { HashMap<Int, LazyListState>() }

    @Composable
    fun Tile(app: App, inFavorites: Boolean, tile: Modifier) {
        var open by remember { mutableStateOf(false) }
        Box(tile) {
            Column(
                Modifier.fillMaxWidth().itemGestures(gestures, GestureSurface.ICON, { launch(app) }, { open = true }, ::act)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AppIcon(app, c.iconSize)
                if (c.labels) Text(app.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            menu(app, inFavorites, open) { open = false }
        }
    }

    @Composable
    fun <T> Grid(items: List<T>, columns: Int, cell: @Composable (T, Modifier) -> Unit) {
        items.chunked(columns).forEach { line ->
            Row {
                line.forEach { cell(it, Modifier.weight(1f)) }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    @Composable
    fun Body(section: Section, columns: Int) {
        when (section) {
            Section.CLOCK -> ModeClock(resumes, true, true, 40, ClockStyle.SYSTEM, false)
            Section.SEARCH -> OutlinedButton(search, Modifier.fillMaxWidth()) {
                Text("Search apps, folders and settings", Modifier.weight(1f))
            }
            Section.FAVORITES -> {
                val list = favorites.mapNotNull { byKey[it] }
                if (list.isEmpty()) Text("No favorites yet. Hold an app to add it.")
                Grid(list, columns) { app, m -> Tile(app, true, m) }
                TextButton({ picking = "favorites" }) { Text("Choose favorites") }
            }
            Section.SHORTCUTS -> {
                val list = c.shortcuts.filter { it.startsWith("folder:") || it in byKey }
                if (list.isEmpty()) Text("Add apps and folders you want close by.")
                Grid(list, columns) { id, m ->
                    val app = byKey[id]
                    if (app != null) Tile(app, false, m)
                    else c.folders.find { "folder:${it.id}" == id }?.let { folder ->
                        Column(m.itemGestures(gestures, GestureSurface.FOLDER, { folderId = folder.id },
                            { folderId = folder.id }, ::act).padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(c.iconSize.dp).background(MaterialTheme.colorScheme.primaryContainer,
                                RoundedCornerShape(30)), Alignment.Center) {
                                FolderBadge(folder.apps.filter { it in byKey })
                                Column {
                                    folder.apps.mapNotNull { byKey[it] }.take(4).chunked(2).forEach { pair ->
                                        Row { pair.forEach { AppIcon(it, c.iconSize / 2 - 4, description = null) } }
                                    }
                                }
                            }
                            if (c.labels) Text(folder.name, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
                Row {
                    TextButton({ picking = "shortcuts" }) { Text("Choose apps") }
                    TextButton({ newFolder = true }) { Text("New folder") }
                }
            }
            Section.FREQUENT -> {
                val context = LocalContext.current
                val access = remember(resumes) { hasUsageAccess(context) }
                if (!access) {
                    Text("Shows the apps you open most. Android asks you to grant usage access; " +
                        "it is read on this device only.", fontSize = 13.sp)
                    TextButton({
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    }) { Text("Open usage access settings") }
                } else {
                    val list = pickable.filter { (usage.opens[it.pkg] ?: 0) > 0 }
                        .sortedByDescending { usage.opens[it.pkg] ?: 0 }.take(columns * 2)
                    if (list.isEmpty()) Text("Nothing to show yet")
                    Grid(list, columns) { app, m -> Tile(app, false, m) }
                }
            }
            Section.CALENDAR -> CalendarSection(resumes)
            Section.TODO -> TodoSection(model)
            Section.NOTES -> NotesSection(model)
            Section.FEED -> {
                Text("Built from what is on this device. There is no news source and nothing is downloaded.",
                    fontSize = 12.sp)
                val open = model.todos.count { !it.done }
                Text(if (open == 0) "No open tasks" else "$open open task${if (open == 1) "" else "s"}")
                model.notes.maxByOrNull { it.updated }?.let { Text("Last note: ${it.title.ifBlank { "Untitled" }}") }
                val since = System.currentTimeMillis() - 14L * 24 * 60 * 60 * 1000
                val recent = pickable.filter { it.installed > since }.sortedByDescending { it.installed }.take(5)
                if (recent.isNotEmpty()) Text("Installed in the last 14 days", fontSize = 13.sp)
                recent.forEach { app ->
                    Row(Modifier.fillMaxWidth().clickable { launch(app) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 28, description = null)
                        Spacer(Modifier.width(12.dp))
                        Text(app.label)
                    }
                }
            }
            Section.WIDGETS -> {
                ModeWidgetList(model, LauncherMode.PRODUCTIVITY, widgets, editing)
                TextButton({ addingWidget = true }) { Text("Add widget") }
            }
        }
    }

    @Composable
    fun Card(slot: SectionSlot, columns: Int, card: Modifier, footer: @Composable () -> Unit) {
        Surface(
            card, RoundedCornerShape(c.corner.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = c.cardOpacity / 100f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(Modifier.padding(12.dp)) {
                val section = slot.section
                if (section != Section.CLOCK && section != Section.SEARCH || editing)
                    Text(section.title, style = MaterialTheme.typography.titleSmall)
                val body = if (slot.height > 0) Modifier.height(slot.height.dp).verticalScroll(rememberScrollState())
                    else Modifier
                Column(body) { Body(section, columns) }
                footer()
            }
        }
    }

    @Composable
    fun Tabs(selected: Int, state: ReorderState?, pick: (Int) -> Unit) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            c.pageNames.forEachIndexed { i, name ->
                TextButton({ pick(i) }, if (state == null) Modifier else Modifier.reorderItem(state, "page:$i")) {
                    Text(name, color = if (selected == i) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                        textDecoration = if (selected == i) TextDecoration.Underline else null)
                }
            }
        }
    }

    Column(modifier) {
        if (!editing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Tabs(pager.currentPage, null) { scope.launch { pager.animateScrollToPage(it) } } }
                TextButton({ startEditing() }) { Text("Edit") }
            }
            val background = Modifier.scrollingHomeGestures(
                gestures, true,
                atTop = { lists[pager.currentPage]?.let { it.firstVisibleItemIndex == 0 && it.firstVisibleItemScrollOffset == 0 } ?: true },
                firstPage = { pager.currentPage == 0 }, lastPage = { pager.currentPage == c.pageNames.lastIndex },
                rowsSwipe = false, perform = ::act)
            HorizontalPager(pager, Modifier.weight(1f).then(background)) { page ->
                val list = rememberLazyListState()
                SideEffect { lists[page] = list }
                LazyColumn(Modifier.fillMaxSize().pageMotion(pager, page), list,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val rows = c.rows(page)
                    if (rows.isEmpty()) item { Text("This page is empty. Tap Edit to arrange sections.") }
                    items(rows, key = { row -> row.first().section.name }) { row ->
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                            row.forEach { slot ->
                                Card(slot, if (slot.half) maxOf(2, c.columns / 2) else c.columns, Modifier.weight(1f)) {}
                            }
                            // a single half-width card stays half as wide
                            if (row.size == 1 && row[0].half) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            val state = remember { ReorderState() }
            val scroll = rememberScrollState()
            val page = editPage.coerceIn(0, c.pageNames.lastIndex)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Editing", Modifier.weight(1f))
                TextButton({ navigate("productivity") }) { Text("Pages and colors") }
                Button({ editing = false }) { Text("Done") }
            }
            Text("Hold a card and drag it to reorder, or drop it on a page name.", fontSize = 12.sp)
            ReorderBox(
                enabled = true, state = state,
                move = { dragged, target ->
                    val from = Section.entries.find { it.name == dragged }
                    val to = Section.entries.find { it.name == target }
                    if (from != null && to != null) model.productivity = model.productivity.reorder(from, to)
                },
                hold = {},
                edge = { _, y -> scroll.scrollBy(y * 24f); delay(16) },
                ghost = { key ->
                    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(Section.entries.find { it.name == key }?.title ?: "", Modifier.padding(12.dp))
                    }
                },
                modifier = Modifier.weight(1f),
                drop = { dragged, target ->
                    val section = Section.entries.find { it.name == dragged }
                    val to = target?.takeIf { it.startsWith("page:") }?.removePrefix("page:")?.toIntOrNull()
                    if (section != null && to != null) model.productivity = model.productivity.moveToPage(section, to)
                }
            ) {
                Column {
                    Tabs(page, state) { editPage = it }
                    Column(Modifier.fillMaxSize().verticalScroll(scroll), Arrangement.spacedBy(10.dp)) {
                        c.sections.filter { it.enabled && it.page == page }.forEach { slot ->
                            key(slot.section) {
                                var dragged by remember(slot.height) { mutableFloatStateOf(slot.height.toFloat()) }
                                var measured by remember { mutableIntStateOf(0) }
                                val density = LocalDensity.current.density
                                Box(Modifier.reorderItem(state, slot.section.name)
                                    .onSizeChanged { measured = it.height }
                                    .alpha(if (state.dragging == slot.section.name) 0.3f else 1f)) {
                                    val shown = slot.copy(height = dragged.toInt())
                                    Card(shown, c.columns, Modifier.fillMaxWidth(if (slot.half) 0.5f else 1f)) {
                                        fun resize(half: Boolean, height: Int) {
                                            model.productivity = model.productivity.resize(slot.section, half, height)
                                        }
                                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                                            TextButton({ resize(!slot.half, slot.height) }) {
                                                Text(if (slot.half) "Full width" else "Half width")
                                            }
                                            TextButton({ resize(slot.half, 0) }, enabled = slot.height > 0) { Text("Auto height") }
                                            TextButton({ model.productivity = model.productivity.toggle(slot.section, false) }) {
                                                Text("Turn off")
                                            }
                                        }
                                        Box(
                                            Modifier.fillMaxWidth().height(36.dp).pointerInput(slot.section, slot.height, slot.half) {
                                                detectVerticalDragGestures(
                                                    onDragStart = {
                                                        // from automatic, start at the size it has now
                                                        if (dragged <= 0f) dragged = maxOf(80f, measured / density - 100f)
                                                    },
                                                    onDragEnd = { resize(slot.half, dragged.toInt()) },
                                                    onDragCancel = { dragged = slot.height.toFloat() }
                                                ) { change, amount ->
                                                    change.consume()
                                                    dragged = (dragged + amount / density).coerceIn(80f, 600f)
                                                }
                                            },
                                            Alignment.Center
                                        ) { Text("═  drag to resize  ═", fontSize = 12.sp) }
                                    }
                                }
                            }
                        }
                        val off = c.sections.filter { !it.enabled }
                        if (off.isNotEmpty()) Text("Turned off")
                        off.forEach { slot ->
                            OutlinedButton({
                                model.productivity = model.productivity.toggle(slot.section, true)
                                    .moveToPage(slot.section, page)
                            }) { Text("Add ${slot.section.title}") }
                        }
                    }
                }
            }
        }
        if (c.showDock) Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = c.cardOpacity / 100f),
                RoundedCornerShape(c.corner.dp)).padding(6.dp),
            Arrangement.SpaceEvenly, Alignment.CenterVertically
        ) {
            CompositionLocalProvider(LocalBadgeSurface provides BadgeSurface.DOCK,
                LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                val dock = c.dock.mapNotNull { byKey[it] }
                dock.forEach { app ->
                    var open by remember(app.key) { mutableStateOf(false) }
                    Box {
                        AppIcon(app, c.iconSize, Modifier.itemGestures(
                            gestures, GestureSurface.DOCK, { launch(app) }, { open = true }, ::act))
                        menu(app, false, open) { open = false }
                    }
                }
                if (dock.isEmpty() || editing) TextButton({ picking = "dock" }) { Text("Choose dock apps") }
            }
        }
    }

    picking?.let { target ->
        val folder = c.folders.find { it.id == target }
        val selected = when (target) {
            "dock" -> c.dock
            "shortcuts" -> c.shortcuts
            "favorites" -> favorites
            else -> folder?.apps.orEmpty()
        }
        AppPicker("Choose apps", pickable, selected,
            if (target == "dock") ProductivityConfiguration.MAX_DOCK else 100, { picking = null }) { chosen ->
            val now = model.productivity
            when (target) {
                "dock" -> model.productivity = now.copy(dock = chosen)
                "shortcuts" -> model.productivity = now.chooseShortcuts(chosen)
                "favorites" -> setFavorites(chosen)
                else -> folder?.let { model.productivity = now.update(it.copy(apps = chosen)) }
            }
        }
    }
    folderId?.let { id ->
        val folder = c.folders.find { it.id == id } ?: return@let
        AlertDialog(
            onDismissRequest = { folderId = null },
            confirmButton = { TextButton({ folderId = null }) { Text("Close") } },
            dismissButton = {
                TextButton({ model.productivity = c.deleteFolder(id); folderId = null }) { Text("Delete folder") }
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(folder.name, { model.productivity = c.update(folder.copy(name = it)) },
                        singleLine = true, label = { Text("Name") })
                    val inside = folder.apps.mapNotNull { byKey[it] }
                    val others = c.folders.filter { it.id != id }
                    if (inside.isEmpty()) Text("This folder is empty.")
                    FolderGrid(
                        inside, 3, 3, others.map { it.id to "To ${it.name}" }, { folderId = null; launch(it) }, null,
                        reorder = { a, b ->
                            model.productivity = c.update(folder.copy(
                                apps = reorderWithin(folder.apps, inside.map { it.key }, a, b)))
                        },
                        takeOut = { model.productivity = c.takeOut(id, it) },
                        moveTo = { key, other ->
                            others.find { it.id == other }?.let { target ->
                                model.productivity = c.update(folder.copy(apps = folder.apps - key))
                                    .update(target.copy(apps = (target.apps + key).distinct()))
                            }
                        }
                    )
                    TextButton({ picking = id; folderId = null }) { Text("Add or remove apps") }
                }
            }
        )
    }
    if (newFolder) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newFolder = false },
            confirmButton = {
                TextButton({
                    val next = c.addFolder(name.trim())
                    model.productivity = next
                    newFolder = false
                    picking = next.folders.last().id
                }) { Text("Create") }
            },
            dismissButton = { TextButton({ newFolder = false }) { Text("Cancel") } },
            title = { Text("New folder") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) }
        )
    }
    if (addingWidget) WidgetPicker(widgets, { addingWidget = false }) {
        addingWidget = false
        widgets.add(it, 0, LauncherMode.PRODUCTIVITY)
    }
}

