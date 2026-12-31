package com.x255.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ModesScreen(model: AppModel, switch: (LauncherMode) -> Unit, go: (String) -> Unit, back: () -> Unit) {
    val modes = model.modes
    Screen("Launcher modes", back) {
        Text("Each mode keeps its own layout and appearance. Switching changes nothing in the others.", fontSize = 13.sp)
        LauncherMode.entries.forEach { mode ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(mode.title + if (mode == modes.current) " (in use)" else "",
                        style = MaterialTheme.typography.titleMedium)
                    Text(mode.summary, fontSize = 13.sp)
                    TextButton({ go("modepreview:${mode.name}") }) {
                        Text(if (mode == modes.current) "Preview" else "Preview and switch")
                    }
                }
            }
        }
        modes.previous?.let { previous -> OutlinedButton({ switch(previous) }) { Text("Return to ${previous.title} Mode") } }
    }
}

/**
 * The mode's real screen with its saved setup, over the actual background: this page is left
 * see-through so the Android wallpaper shows where the mode shows it. Touches are blocked.
 */
@Composable
fun ModePreview(mode: LauncherMode, current: Boolean, use: () -> Unit, back: () -> Unit, screen: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(back) { Text("‹ Back") }
                Text("${mode.title} preview", fontSize = 20.sp)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            screen()
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            })
        }
        Button(use, Modifier.fillMaxWidth(), enabled = !current) {
            Text(if (current) "This mode is in use" else "Use ${mode.title} Mode")
        }
    }
}

/** Optional separate favorites and hidden apps. Off means the shared lists. */
@Composable
fun OwnLists(mode: LauncherMode, store: Store, changed: () -> Unit) {
    var favorites by remember(mode) { mutableStateOf(store.ownFavorites(mode)) }
    var hidden by remember(mode) { mutableStateOf(store.ownHidden(mode)) }
    Toggle("Separate favorites for ${mode.title} Mode", favorites) {
        store.setOwnFavorites(mode, it); favorites = it; changed()
    }
    Toggle("Separate hidden apps for ${mode.title} Mode", hidden) {
        store.setOwnHidden(mode, it); hidden = it; changed()
    }
    Text("A separate list starts as a copy. Turning it off returns to the shared list and keeps the copy.", fontSize = 12.sp)
}

@Composable
fun MinimalSettings(
    model: AppModel, apps: List<App>, favorites: List<String>, setFavorites: (List<String>) -> Unit,
    widgets: WidgetController, changed: () -> Unit, go: (String) -> Unit, back: () -> Unit
) {
    val c = model.minimal
    fun set(next: MinimalConfiguration) { model.minimal = next }
    var picking by remember { mutableStateOf(false) }
    var addingWidget by remember { mutableStateOf(false) }
    Screen("Minimal Mode", back) {
        Text("List", style = MaterialTheme.typography.titleSmall)
        Toggle("App icons", c.icons) { set(c.copy(icons = it)) }
        if (c.icons) SliderRow("Icon size", c.iconSize, 24..64) { set(c.copy(iconSize = it)) }
        SliderRow("Text size", c.textSize, 14..40) { set(c.copy(textSize = it)) }
        SliderRow("Row spacing", c.spacing, 0..32) { set(c.copy(spacing = it)) }
        Choices("Font", LabelFont.entries, c.font, { it.title }) { set(c.copy(font = it)) }
        Choices("Sort apps", MinimalSort.entries, c.sort, { it.title }) { set(c.copy(sort = it)) }
        if (c.sort.needsUsage || c.frequentCount > 0) {
            Text("Usage sorting needs usage access.", fontSize = 12.sp)
            NavRow("Grant usage access") { go("sort") }
        }
        Toggle("A to Z bar (alphabetical sorting)", c.rail) { set(c.copy(rail = it)) }
        Toggle("A to Z bar on the left", c.railLeft) { set(c.copy(railLeft = it)) }
        SliderRow("Start lower for one-handed use (% of screen)", c.oneHanded, 0..50) { set(c.copy(oneHanded = it)) }
        Stepper("Often used apps shown", c.frequentCount, 0..8) { set(c.copy(frequentCount = it)) }

        HorizontalDivider()
        Text("Favorites", style = MaterialTheme.typography.titleSmall)
        OwnLists(LauncherMode.MINIMAL, model.store, changed)
        Toggle("Show favorites", c.showFavorites) { set(c.copy(showFavorites = it)) }
        Stepper("Most favorites shown", c.favoriteCount, 1..100) { set(c.copy(favoriteCount = it)) }
        FavoritesOrder(favorites, apps, setFavorites)
        OutlinedButton({ picking = true }) { Text("Choose favorites") }

        HorizontalDivider()
        Text("Clock and date", style = MaterialTheme.typography.titleSmall)
        Toggle("Clock", c.clock) { set(c.copy(clock = it)) }
        Toggle("Date", c.date) { set(c.copy(date = it)) }
        SliderRow("Clock size", c.clockSize, 24..96) { set(c.copy(clockSize = it)) }
        Choices("Clock format", ClockStyle.entries, c.clockStyle, { it.title }) { set(c.copy(clockStyle = it)) }
        Toggle("Center the clock and date", c.centerClock) { set(c.copy(centerClock = it)) }

        HorizontalDivider()
        Text("Colors and background", style = MaterialTheme.typography.titleSmall)
        Choices("Theme", ModeTheme.entries, c.theme, { it.title }) { set(c.copy(theme = it)) }
        ColorChoice("App names", c.textColor) { set(c.copy(textColor = it)) }
        ColorChoice("Accent", c.accent) { set(c.copy(accent = it)) }
        BackgroundChoice(c.wallpaper, c.image, c.backgroundColor, c.dim) { wallpaper, image, color, dim ->
            set(c.copy(wallpaper = wallpaper, image = image, backgroundColor = color, dim = dim))
        }

        HorizontalDivider()
        Text("Widgets", style = MaterialTheme.typography.titleSmall)
        ModeWidgetList(model, LauncherMode.MINIMAL, widgets, true)
        OutlinedButton({ addingWidget = true }) { Text("Add widget") }
        NavRow("Hidden apps") { go("hidden") }
    }
    if (picking) AppPicker("Favorites", apps, favorites, 100, { picking = false }, setFavorites)
    if (addingWidget) WidgetPicker(widgets, { addingWidget = false }) {
        addingWidget = false
        widgets.add(it, 0, LauncherMode.MINIMAL)
    }
}

@Composable
fun ProductivitySettings(model: AppModel, changed: () -> Unit, back: () -> Unit) {
    val c = model.productivity
    fun set(next: ProductivityConfiguration) { model.productivity = next }
    Screen("Productivity Mode", back) {
        Text("Pages", style = MaterialTheme.typography.titleSmall)
        c.pageNames.forEachIndexed { i, name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(name, { set(c.renamePage(i, it.take(20))) }, Modifier.weight(1f), singleLine = true,
                    label = { Text("Page ${i + 1}") })
                TextButton({ set(c.removePage(i)) }, enabled = c.pageNames.size > 1) { Text("Remove") }
            }
        }
        OutlinedButton({ set(c.addPage("Page ${c.pageNames.size + 1}")) },
            enabled = c.pageNames.size < ProductivityConfiguration.MAX_PAGES) { Text("Add page") }

        HorizontalDivider()
        Text("Sections", style = MaterialTheme.typography.titleSmall)
        c.sections.sortedBy { it.page }.forEach { slot ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(8.dp)) {
                    if (slot.enabled) Toggle("Half width", slot.half) { set(c.resize(slot.section, it, slot.height)) }
                    Toggle(slot.section.title, slot.enabled) { set(c.toggle(slot.section, it)) }
                    if (slot.enabled) {
                        Choices("", c.pageNames.indices.toList(), slot.page, { c.pageNames[it].ifBlank { "Page ${it + 1}" } }) {
                            set(c.moveToPage(slot.section, it))
                        }
                        Row {
                            TextButton({ set(c.move(slot.section, -1)) }) { Text("Move up") }
                            TextButton({ set(c.move(slot.section, 1)) }) { Text("Move down") }
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Text("Appearance", style = MaterialTheme.typography.titleSmall)
        Choices("Theme", ModeTheme.entries, c.theme, { it.title }) { set(c.copy(theme = it)) }
        ColorChoice("Accent", c.accent) { set(c.copy(accent = it)) }
        SliderRow("Card opacity %", c.cardOpacity, 20..100) { set(c.copy(cardOpacity = it)) }
        SliderRow("Card corner radius", c.corner, 0..40) { set(c.copy(corner = it)) }
        Stepper("App columns", c.columns, 3..6) { set(c.copy(columns = it)) }
        SliderRow("Icon size", c.iconSize, 24..64) { set(c.copy(iconSize = it)) }
        Toggle("App names", c.labels) { set(c.copy(labels = it)) }
        Toggle("Dock", c.showDock) { set(c.copy(showDock = it)) }
        BackgroundChoice(c.wallpaper, c.image, c.backgroundColor, c.dim) { wallpaper, image, color, dim ->
            set(c.copy(wallpaper = wallpaper, image = image, backgroundColor = color, dim = dim))
        }
        HorizontalDivider()
        Text("Lists", style = MaterialTheme.typography.titleSmall)
        OwnLists(LauncherMode.PRODUCTIVITY, model.store, changed)
        Text("Shortcuts, folders, dock apps and widgets are chosen on the Productivity screen itself.", fontSize = 12.sp)
    }
}

@Composable
fun HiddenApps(apps: List<App>, hidden: Set<String>, launch: (App) -> Unit, restore: (String) -> Unit, back: () -> Unit) {
    Screen("Hidden apps", back) {
        Text("Hiding doesn’t uninstall, disable or lock an app.", fontSize = 12.sp)
        val list = apps.filter { it.key in hidden }
        if (list.isEmpty()) Text("No hidden apps")
        list.forEach { app ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, 40, description = null)
                Spacer(Modifier.width(12.dp))
                Text(app.label, Modifier.weight(1f))
                TextButton({ launch(app) }) { Text("Open") }
                TextButton({ restore(app.key) }) { Text("Restore") }
            }
        }
    }
}
