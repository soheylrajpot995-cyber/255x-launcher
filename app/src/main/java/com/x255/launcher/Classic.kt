@file:OptIn(ExperimentalFoundationApi::class)

package com.x255.launcher

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ClassicHome(
    model: AppModel, layout: Layout, apps: List<App>, pickable: List<App>,
    launch: (App) -> Unit, change: (Layout) -> Unit, homePresses: Int, widgets: WidgetController,
    perform: (GestureAction) -> Unit, scrolled: (android.os.IBinder?, Float, Int) -> Unit,
    navigate: (String) -> Unit, folderRequest: String?, folderHandled: () -> Unit, modifier: Modifier
) {
    val home = model.home
    val dock = model.dock
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val pager = rememberPagerState(layout.home) { layout.pages }
    val current by rememberUpdatedState(layout)
    val apply by rememberUpdatedState(change)
    val known by rememberUpdatedState(byKey)
    val start by rememberUpdatedState(launch)
    val gestures by rememberUpdatedState(model.gestures)
    val global by rememberUpdatedState(perform)
    val onScroll by rememberUpdatedState(scrolled)
    val bounds = remember { HashMap<Slot, Rect>() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableIntStateOf(0) }
    var from by remember { mutableStateOf<Slot?>(null) }
    var at by remember { mutableStateOf(Offset.Zero) }
    var overview by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var editMenu by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var selected by remember { mutableStateOf<Slot?>(null) }
    var open by remember { mutableStateOf<Slot?>(null) }
    var adding by remember { mutableStateOf<Slot?>(null) }
    var filling by remember { mutableStateOf<Slot?>(null) }
    var customizing by remember { mutableStateOf(false) }
    val density = LocalDensity.current.density
    val view = LocalView.current

    fun hit(point: Offset) = bounds.entries.firstOrNull { (s, r) ->
        (s.page == pager.currentPage || s.page == DOCK) && current.fits(s) && r.contains(point + origin)
    }
    /** The middle of an occupied cell makes a folder; its edges swap. */
    fun merging(source: Slot, point: Offset): Boolean {
        val (slot, r) = hit(point) ?: return false
        val distance = point + origin - r.center
        return current.canMerge(source, slot) &&
            kotlin.math.abs(distance.x) < r.width / 4 && kotlin.math.abs(distance.y) < r.height / 4
    }
    fun openItem(slot: Slot) {
        when (val e = current.items[slot]) {
            is Entry.Shortcut -> known[e.key]?.let(start)
            is Entry.Folder -> { customizing = false; open = slot }
            is Entry.Widget -> selected = slot
            null -> {}
        }
    }
    fun run(action: GestureAction, slot: Slot?) {
        when (action.type) {
            ActionType.OPEN_ITEM -> slot?.let(::openItem)
            ActionType.EDIT_ITEM -> if (slot != null && slot in current.items) selected = slot
            ActionType.ADD_ITEM -> if (slot != null && slot !in current.items) adding = slot
            ActionType.EDIT_MODE -> editMenu = true
            else -> global(action)
        }
    }

    LaunchedEffect(homePresses) {
        if (homePresses > 0) { overview = false; open = null; editMenu = false; pager.scrollToPage(current.home) }
    }
    LaunchedEffect(pager, model.scrollMode, layout.pages) {
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }
            .collect { onScroll(view.windowToken, it, current.pages) }
    }

    // a gesture asked for one folder, wherever it is now
    LaunchedEffect(folderRequest) {
        val id = folderRequest ?: return@LaunchedEffect
        current.folderSlot(id)?.let { slot ->
            if (slot.page != DOCK) pager.scrollToPage(slot.page)
            customizing = false
            open = slot
        }
        folderHandled()
    }

    val edge = when {
        from == null -> 0
        at.x < 32 * density -> -1
        at.x > width - 32 * density -> 1
        else -> 0
    }
    LaunchedEffect(edge) {
        while (edge != 0) {
            delay(700)
            val next = pager.currentPage + edge
            if (next !in 0 until current.pages) break
            pager.animateScrollToPage(next)
        }
    }

    @Composable
    fun Cell(slot: Slot, m: Modifier, size: Int, label: Boolean) {
        val entry = layout.items[slot]
        val over = from != null && from != slot && hit(at)?.key == slot
        val tint = if (!over) Color.Transparent else
            MaterialTheme.colorScheme.primary.copy(alpha = if (merging(from!!, at)) 0.45f else 0.18f)
        // a hidden dock or removed page must not stay hittable
        DisposableEffect(slot) { onDispose { bounds.remove(slot) } }
        Box(m.onGloballyPositioned { bounds[slot] = it.boundsInRoot() }
            .semantics { onClick { openItem(slot); true } }
            .background(tint, MaterialTheme.shapes.medium)
            .padding(horizontal = (home.hSpacing / 2).dp, vertical = (home.vSpacing / 2).dp), Alignment.Center) {
            if (entry != null && entry !is Entry.Widget && from != slot) EntryView(entry, byKey, size, home, label)
        }
    }

    Box(modifier
        .padding(top = home.top.dp, bottom = home.bottom.dp)
        .onGloballyPositioned { origin = it.positionInRoot(); width = it.size.width }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // buttons consume their own touches; an open folder handles its own
                if (down.isConsumed || open != null) return@awaitEachGesture
                val cell = hit(down.position)?.key
                val slot = cell?.let { current.at(it) ?: it }
                val entry = slot?.let { current.items[it] }
                if (entry is Entry.Widget && !editing) return@awaitEachGesture
                val surface = when {
                    entry == null -> GestureSurface.HOME
                    entry is Entry.Folder -> GestureSurface.FOLDER
                    slot.page == DOCK -> GestureSurface.DOCK
                    else -> GestureSurface.ICON
                }
                val firstPage = pager.currentPage == 0
                val lastPage = pager.currentPage == current.pages - 1
                // dock icons share tap with other icons but have their own other gestures
                fun assigned(type: GestureType) = gestures[
                    if (surface == GestureSurface.DOCK && type == GestureType.TAP) GestureSurface.ICON else surface, type]

                when (val result = track(down)) {
                    TouchResult.Held -> {
                        if (slot == null || entry == null) {
                            run(gestures[GestureSurface.HOME, GestureType.LONG_PRESS], slot)
                            drain()
                            return@awaitEachGesture
                        }
                        from = slot
                        at = down.position
                        var travelled = 0f
                        try {
                            val dropped = drag(down.id) {
                                at = it.position
                                travelled = maxOf(travelled, (it.position - down.position).getDistance())
                                it.consume()
                            }
                            if (dropped) {
                                if (travelled < viewConfiguration.touchSlop) {
                                    run(assigned(GestureType.LONG_PRESS), slot)
                                } else {
                                    val target = hit(at)?.key?.let {
                                        if (current.items[slot] is Entry.Widget) it else current.at(it) ?: it
                                    }
                                    if (target != null) apply(
                                        if (merging(slot, at)) current.merge(slot, target) else current.move(slot, target))
                                }
                            }
                        } finally {
                            from = null
                        }
                    }
                    is TouchResult.Ended -> when (val type = result.type) {
                        null -> {}
                        GestureType.TAP -> {
                            val single = assigned(GestureType.TAP)
                            val double = assigned(GestureType.DOUBLE_TAP)
                            // only wait for a second tap when something is assigned to it
                            if (double.type != ActionType.NONE && secondTap(down.position)) run(double, slot)
                            else run(single, slot)
                        }
                        GestureType.SWIPE_UP, GestureType.SWIPE_DOWN -> {
                            val own = if (surface == GestureSurface.HOME) Gestures.none else assigned(type)
                            run(if (own.type != ActionType.NONE) own else gestures[GestureSurface.HOME, type], slot)
                        }
                        GestureType.SWIPE_LEFT -> if (lastPage) run(gestures[GestureSurface.HOME, type], slot)
                        GestureType.SWIPE_RIGHT -> if (firstPage) run(gestures[GestureSurface.HOME, type], slot)
                        else -> run(gestures[GestureSurface.HOME, type], slot)
                    }
                }
            }
        }
    ) {
        Column(Modifier.fillMaxSize()) {
            HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = from == null && open == null) { page ->
                BoxWithConstraints(Modifier.fillMaxSize().pageMotion(pager, page).padding(home.pagePadding.dp)) {
                    val cw = maxWidth / layout.cols
                    val ch = maxHeight / layout.rows
                    Column(Modifier.fillMaxSize()) {
                        repeat(layout.rows) { r ->
                            Row(Modifier.weight(1f)) {
                                repeat(layout.cols) { c ->
                                    Cell(Slot(page, c, r), Modifier.weight(1f).fillMaxHeight(), home.iconSize, home.labels)
                                }
                            }
                        }
                    }
                    layout.items.forEach { (s, e) ->
                        if (s.page == page && e is Entry.Widget) key(e.id) {
                            val wide = cw * e.w
                            val tall = ch * e.h
                            Box(Modifier.offset(cw * s.col, ch * s.row).size(wide, tall).padding(4.dp), Alignment.Center) {
                                if (editing) OutlinedCard(Modifier.fillMaxSize()) {
                                    Text("Widget: drag to move, tap to resize", Modifier.padding(8.dp))
                                } else androidx.compose.ui.viewinterop.AndroidView(
                                    factory = { widgets.view(context, e.id) },
                                    modifier = Modifier.fillMaxSize(),
                                    update = {
                                        @Suppress("DEPRECATION")
                                        (it as? android.appwidget.AppWidgetHostView)?.updateAppWidgetSize(null,
                                            wide.value.toInt(), tall.value.toInt(), wide.value.toInt(), tall.value.toInt())
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                Text("${pager.currentPage + 1} / ${layout.pages}")
                TextButton({ if (editing) editing = false else editMenu = true }) { Text(if (editing) "Done" else "Edit") }
            }
            if (layout.dock > 0 && dock.visible) Row(
                Modifier.fillMaxWidth().height(dock.height.dp).dockBackground(dock)
            ) {
                repeat(layout.dock) { c ->
                    CompositionLocalProvider(LocalBadgeSurface provides BadgeSurface.DOCK) {
                        Cell(Slot(DOCK, c, 0), Modifier.weight(1f).fillMaxHeight(), dock.iconSize, false)
                    }
                }
            }
        }
        val dragged = from?.let { layout.items[it] }
        if (dragged != null) Box(Modifier.offset {
            IntOffset((at.x - 28 * density).roundToInt(), (at.y - 56 * density).roundToInt())
        }) { EntryView(dragged, byKey, home.iconSize, home, false) }

        open?.let { slot ->
            val folder = layout.items[slot] as? Entry.Folder ?: return@let
            val look = folder.look
            BackHandler { open = null }
            fun save(next: Entry.Folder) = change(layout.put(slot, next))
            // the scrim swallows touches meant for the home screen and closes the folder
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))
                .pointerInput(Unit) { detectTapGestures { open = null } }, Alignment.Center) {
                val base = if (look.color != 0) Color(look.color) else MaterialTheme.colorScheme.surface
                Surface(
                    Modifier.fillMaxWidth().padding(8.dp).entrance(Anim.SCALE, look.speed, Motion.FOLDER)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .pointerInput(slot) {
                            var total = 0f
                            detectVerticalDragGestures(onDragStart = { total = 0f }) { _, dy ->
                                val action = gestures[GestureSurface.FOLDER, GestureType.CONTENT_SWIPE_DOWN]
                                total += dy
                                if (action.type == ActionType.CLOSE_FOLDER && total > 80.dp.toPx()) open = null
                            }
                        },
                    shape = RoundedCornerShape(look.corner.dp), color = base.copy(alpha = look.opacity / 100f)
                ) {
                    Column(Modifier.padding(12.dp).heightIn(max = 520.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(folder.name, { save(folder.copy(name = it)) }, Modifier.weight(1f),
                                singleLine = true)
                            TextButton({ customizing = !customizing }) { Text(if (customizing) "Apps" else "Style") }
                            TextButton({ open = null }) { Text("Close") }
                        }
                        if (customizing) Column(Modifier.verticalScroll(rememberScrollState())) {
                            fun style(next: FolderLook) = save(folder.copy(look = next))
                            Stepper("Columns", look.columns, 2..6) { style(look.copy(columns = it)) }
                            ColorChoice("Background (A = automatic)", look.color) { style(look.copy(color = it)) }
                            SliderRow("Opacity %", look.opacity, 20..100) { style(look.copy(opacity = it)) }
                            SliderRow("Corner radius", look.corner, 0..48) { style(look.copy(corner = it)) }
                            SliderRow("Animation speed %", look.speed, 50..200) { style(look.copy(speed = it)) }
                            SymbolChoice(look.symbol) { style(look.copy(symbol = it)) }
                        } else {
                            val inside = folder.keys.mapNotNull { byKey[it] }
                            val others = layout.items.entries.mapNotNull { (s, e) ->
                                if (s != slot && e is Entry.Folder) s to e.name else null
                            }
                            FolderGrid(
                                inside, look.columns, 3,
                                others.mapIndexed { i, (_, name) -> "$i" to "To $name" },
                                { open = null; launch(it) }, null,
                                reorder = { a, b ->
                                    save(folder.copy(keys = reorderWithin(folder.keys, inside.map { it.key }, a, b)))
                                },
                                takeOut = { change(layout.takeOut(slot, it)) },
                                moveTo = { key, id -> change(layout.takeOut(slot, key, others[id.toInt()].first)) }
                            )
                            TextButton({ filling = slot; open = null }) { Text("Add app") }
                        }
                    }
                }
            }
        }
    }

    val scope = rememberCoroutineScope()
    if (editMenu) AlertDialog(
        onDismissRequest = { editMenu = false },
        confirmButton = { TextButton({ editMenu = false }) { Text("Close") } },
        title = { Text("Edit home screen") },
        text = {
            Column {
                NavRow("Pages") { editMenu = false; overview = true }
                NavRow("Add widget") { editMenu = false; picking = true }
                NavRow("Move or resize widgets") { editMenu = false; editing = true }
                NavRow("Home appearance") { editMenu = false; navigate("homelook") }
                NavRow("Dock appearance") { editMenu = false; navigate("docklook") }
                NavRow("Wallpaper") { editMenu = false; navigate("wallpaper") }
            }
        }
    )
    if (overview) Pages(layout, byKey, change, { overview = false }) { page ->
        overview = false
        scope.launch { pager.scrollToPage(page) }
    }
    if (picking) WidgetPicker(widgets, { picking = false }) {
        picking = false
        widgets.add(it, pager.currentPage)
    }
    selected?.let { slot ->
        AlertDialog(
            onDismissRequest = { selected = null },
            confirmButton = { TextButton({ (layout.items[slot] as? Entry.Widget)?.let { widgets.delete(it.id) }; change(layout.remove(slot)); selected = null }) {
                Text(if (layout.items[slot] is Entry.Folder) "Delete folder" else "Remove from home") } },
            title = {
                (layout.items[slot] as? Entry.Widget)?.let { e ->
                    val (wide, tall) = widgets.limits(e, layout.cols, layout.rows)
                    Column {
                        Stepper("Width", e.w, wide) { change(layout.resizeWidget(slot, it, e.h)) }
                        Stepper("Height", e.h, tall) { change(layout.resizeWidget(slot, e.w, it)) }
                    }
                }
            },
            dismissButton = { TextButton({ selected = null }) { Text("Cancel") } },
            text = { Text("Apps stay installed.") }
        )
    }
    (adding ?: filling)?.let { slot ->
        fun done() { adding = null; filling = null }
        AlertDialog(
            onDismissRequest = { done() },
            confirmButton = { TextButton({ done() }) { Text("Cancel") } },
            title = { Text("Add app") },
            text = {
                LazyColumn {
                    if (adding != null) item {
                        TextButton({ change(layout.put(slot, Entry.Folder("Folder", emptyList()))); done(); open = slot }) {
                            Text("New folder")
                        }
                    }
                    items(pickable, key = { it.key }) { app ->
                        TextButton({
                            val folder = layout.items[slot] as? Entry.Folder
                            change(layout.put(slot,
                                folder?.copy(keys = (folder.keys + app.key).distinct()) ?: Entry.Shortcut(app.key)))
                            done()
                        }) { Text(app.label) }
                    }
                }
            }
        )
    }
}
