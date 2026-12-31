package com.x255.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp

/** Looks through page names and the options on each page. */
@Composable
fun SettingsSearch(go: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val index = remember {
        UnifiedSearchManager(settingsPages.map { (title, route, words) ->
            SearchItem(SearchSource.SETTINGS, route, title, keywords = words.split(',').map { it.trim() })
        })
    }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("Search settings") },
        trailingIcon = { if (query.isNotEmpty()) TextButton({ query = "" }) { Text("✕") } })
    if (query.isNotBlank()) {
        val found = index.search(query)
        if (found.isEmpty()) Text("No setting matches")
        found.forEach { NavRow(it.title) { go(it.id) } }
        HorizontalDivider()
    }
}

private class Reset(val title: String, val what: String, val run: () -> Unit)

/** Each section on its own, always after asking. Apps, favorites, layouts and pages are never removed. */
@Composable
fun ResetScreen(model: AppModel, layout: Layout, arrange: (Layout) -> Unit, back: () -> Unit) {
    var asking by remember { mutableStateOf<Reset?>(null) }
    var done by remember { mutableStateOf("") }
    val sections = listOf(
        Reset("Home screen appearance", "Classic icon, label and spacing settings.") { model.home = HomeAppearance() },
        Reset("Dock appearance", "Classic dock look. Dock apps stay.") { model.dock = DockAppearance() },
        Reset("App drawer", "Drawer grid, look, sorting and search options. Tabs, categories and folders stay.") {
            model.drawer = DrawerSettings()
        },
        Reset("Folder appearance", "Colors and shapes of Classic and drawer folders. Their apps stay.") {
            arrange(layout.copy(items = layout.items.mapValues { (_, entry) ->
                if (entry is Entry.Folder) entry.copy(look = FolderLook(id = entry.look.id)) else entry
            }))
            model.library = model.library.copy(folders = model.library.folders.map {
                DrawerFolder(it.id, it.name, it.icon, it.apps, tabs = it.tabs, categories = it.categories)
            })
        },
        Reset("Icon pack and appearance", "Icon shape, size and pack. Per-app choices stay.") {
            model.appearance = IconAppearance()
            model.iconPack = null
        },
        Reset("Per-app icon choices", "Every app goes back to the pack or its own icon.") {
            model.store.clearIconChoices()
            model.iconsChanged()
        },
        Reset("Gestures", "All gestures in all three modes.") {
            LauncherMode.entries.forEach { model.setGesturesFor(it, GestureConfiguration(mode = it)) }
        },
        Reset("Wallpaper options", "Position and page scrolling. The wallpaper itself is not changed.") {
            model.wallpaper = WallpaperConfiguration()
            model.scrollMode = ScrollMode.STATIC
        },
        Reset("Productivity Mode look and arrangement", "Sections and colors. Pages, shortcuts, folders, dock, tasks and notes stay.") {
            model.productivity = model.productivity.resetLook()
        },
        Reset("Minimal Mode", "List, clock and color settings. Favorites stay.") { model.minimal = MinimalConfiguration() },
        Reset("Search", "Which sources are searched. Recent searches are cleared.") {
            model.searchSources = SearchSource.entries.toSet()
            model.history = emptyList()
            model.store.setFlag("gestureSearchDrawer", false)
        },
        Reset("Notification indicators", "Indicators are turned off and their look reset. Android's access is unchanged.") {
            model.badges = BadgeConfiguration()
        },
        Reset("Animations", "Speed, styles and effects.") { model.animations = AnimationConfiguration() }
    )
    Screen("Reset settings", back) {
        if (done.isNotEmpty()) Text(done)
        sections.forEach { section ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(section.title)
                    Text(section.what, fontSize = 12.sp)
                }
                TextButton({ asking = section }) { Text("Reset") }
            }
        }
        Text("Widgets have no settings to reset; remove them where they are shown.", fontSize = 12.sp)
    }
    asking?.let { section ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text("Reset ${section.title.lowercase()}?") },
            text = { Text(section.what + " This cannot be undone.") },
            confirmButton = {
                TextButton({ section.run(); done = "${section.title} was reset."; asking = null }) { Text("Reset") }
            },
            dismissButton = { TextButton({ asking = null }) { Text("Cancel") } }
        )
    }
}
