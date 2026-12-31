package com.x255.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp

@Composable
private fun ListRow(text: String, up: (() -> Unit)?, down: (() -> Unit)?, open: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(open, Modifier.weight(1f)) { Text(text, Modifier.weight(1f)) }
        TextButton({ up?.invoke() }, enabled = up != null) { Text("↑") }
        TextButton({ down?.invoke() }, enabled = down != null) { Text("↓") }
    }
}

@Composable
private fun Check(text: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, change)
        Text(text, Modifier.weight(1f))
    }
}

@Composable
private fun ConfirmDelete(message: String, dismiss: () -> Unit, delete: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        text = { Text(message) },
        confirmButton = { TextButton(delete) { Text("Delete") } },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } }
    )
}

/** A searchable checklist of apps with [header] items above it. */
@Composable
private fun ColumnScope.AppChecklist(
    apps: List<App>, selected: Collection<String>, change: (String, Boolean) -> Unit,
    header: @Composable () -> Unit
) {
    var query by remember { mutableStateOf("") }
    LazyColumn(Modifier.weight(1f)) {
        item { Column { header() } }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search apps") })
        }
        items(apps.filter { matches(it.label, it.pkg, query) }, key = { it.key }) { app ->
            Check(app.label, app.key in selected) { change(app.key, it) }
        }
    }
}

@Composable
fun CategoryList(model: AppModel, back: () -> Unit, go: (String) -> Unit) {
    val library = model.library
    Screen("Categories", back) {
        NameField("", { library.canNameCategory(it) }, "Create", clear = true) { model.library = library.addCategory(it) }
        if (library.categories.isEmpty()) Text("A category is a group of apps. Add it to a tab to browse it.")
        library.categories.forEachIndexed { i, c ->
            ListRow("${c.icon} ${c.name} (${c.apps.size})",
                if (i > 0) ({ model.library = library.moveCategory(c.id, -1) }) else null,
                if (i < library.categories.lastIndex) ({ model.library = library.moveCategory(c.id, 1) }) else null
            ) { go("category:${c.id}") }
        }
    }
}

@Composable
fun CategoryDetail(model: AppModel, apps: List<App>, id: String, back: () -> Unit) {
    val library = model.library
    val category = library.category(id) ?: return Screen("Category", back) { Text("This category was deleted.") }
    var deleting by remember { mutableStateOf(false) }
    Screen(category.name, back, scroll = false) {
        AppChecklist(apps, category.apps, { key, on ->
            model.library = library.update(category.copy(apps = if (on) category.apps + key else category.apps - key))
        }) {
            NameField(category.name, { library.canNameCategory(it, id) }, "Rename", clear = false) {
                model.library = library.update(category.copy(name = it))
            }
            SymbolChoice(category.icon) { model.library = library.update(category.copy(icon = it)) }
            TextButton({ deleting = true }) { Text("Delete category") }
            Text("Apps", style = MaterialTheme.typography.titleSmall)
        }
    }
    if (deleting) ConfirmDelete("Delete this category? Apps stay installed.", { deleting = false }) {
        model.library = library.deleteCategory(id)
        back()
    }
}

@Composable
fun TabList(model: AppModel, back: () -> Unit, go: (String) -> Unit) {
    val library = model.library
    val d = model.drawer
    Screen("Tabs", back) {
        NameField("", { library.canNameTab(it) }, "Create", clear = true) { model.library = library.addTab(it) }
        library.tabs.forEachIndexed { i, t ->
            val notes = listOfNotNull("default".takeIf { library.defaultTab == t.id }, "hidden".takeIf { t.hidden })
            ListRow("${t.icon} ${t.name}" + if (notes.isEmpty()) "" else " (${notes.joinToString()})",
                if (i > 0) ({ model.library = library.moveTab(t.id, -1) }) else null,
                if (i < library.tabs.lastIndex) ({ model.library = library.moveTab(t.id, 1) }) else null
            ) { go("tab:${t.id}") }
        }
        Text("Built-in tabs with no apps are not shown in the drawer.", fontSize = 12.sp)
        HorizontalDivider()
        library.tab(Tab.ALL)?.let { all ->
            Toggle("Show the All tab", !all.hidden) { model.library = library.update(all.copy(hidden = !it)) }
        }
        Choices("Tab appearance", TabStyle.entries, d.tabStyle, { it.title }) { model.drawer = d.copy(tabStyle = it) }
        Toggle("Pill-shaped tabs", d.tabPills) { model.drawer = d.copy(tabPills = it) }
        Toggle("Scroll tabs horizontally", d.tabScroll) { model.drawer = d.copy(tabScroll = it) }
    }
}

@Composable
fun TabDetail(model: AppModel, id: String, back: () -> Unit) {
    val library = model.library
    val tab = library.tab(id) ?: return Screen("Tab", back) { Text("This tab was deleted.") }
    var deleting by remember { mutableStateOf(false) }
    Screen(tab.name, back) {
        NameField(tab.name, { library.canNameTab(it, id) }, "Rename", clear = false) {
            model.library = library.update(tab.copy(name = it))
        }
        SymbolChoice(tab.icon) { model.library = library.update(tab.copy(icon = it)) }
        Toggle("Hide this tab", tab.hidden) { model.library = library.update(tab.copy(hidden = it)) }
        TextButton({ model.library = library.copy(defaultTab = id) }, enabled = library.defaultTab != id) {
            Text(if (library.defaultTab == id) "This is the default tab" else "Make default tab")
        }
        Text("Categories in this tab", style = MaterialTheme.typography.titleSmall)
        if (library.categories.isEmpty()) Text("Create categories first.")
        library.categories.forEach { c ->
            Check(c.name, c.id in tab.categories) { on ->
                model.library = library.update(tab.copy(categories = if (on) tab.categories + c.id else tab.categories - c.id))
            }
        }
        if (!tab.builtIn) TextButton({ deleting = true }) { Text("Delete tab") }
    }
    if (deleting) ConfirmDelete("Delete this tab? Its categories and apps are kept.", { deleting = false }) {
        model.library = library.deleteTab(id)
        back()
    }
}

@Composable
fun FolderList(model: AppModel, back: () -> Unit, go: (String) -> Unit) {
    val library = model.library
    val d = model.drawer
    Screen("Drawer folders", back) {
        NameField("", { it.isNotBlank() }, "Create", clear = true) { model.library = library.addFolder(it) }
        library.folders.forEach { f ->
            NavRow("${f.icon} ${f.name} (${f.apps.size})") { go("folder:${f.id}") }
        }
        HorizontalDivider()
        Toggle("Hide apps that are in a folder shown on the same tab", d.hideFoldered) {
            model.drawer = d.copy(hideFoldered = it)
        }
        Text("Drawer folders are separate from home-screen folders.", fontSize = 12.sp)
    }
}

@Composable
fun FolderDetail(model: AppModel, apps: List<App>, id: String, back: () -> Unit) {
    val library = model.library
    val folder = library.folder(id) ?: return Screen("Folder", back) { Text("This folder was deleted.") }
    var deleting by remember { mutableStateOf(false) }
    fun save(next: DrawerFolder) { model.library = library.update(next) }
    val byKey = apps.associateBy { it.key }
    Screen(folder.name, back, scroll = false) {
        AppChecklist(apps, folder.apps, { key, on -> save(folder.copy(apps = if (on) folder.apps + key else folder.apps - key)) }) {
            NameField(folder.name, { it.isNotBlank() }, "Rename", clear = false) { save(folder.copy(name = it)) }
            SymbolChoice(folder.icon) { save(folder.copy(icon = it)) }
            ColorChoice("Background (A = automatic)", folder.color) { save(folder.copy(color = it)) }
            Choices("Shape", IconShape.entries - IconShape.SYSTEM - IconShape.CUSTOM, folder.shape, { it.title }) {
                save(folder.copy(shape = it))
            }
            Stepper("Columns", folder.columns, 2..6) { save(folder.copy(columns = it)) }
            Choices("Display style", FolderStyle.entries, folder.style, { it.title }) { save(folder.copy(style = it)) }
            SliderRow("Opacity %", folder.opacity, 20..100) { save(folder.copy(opacity = it)) }
            SliderRow("Corner radius", folder.corner, 0..48) { save(folder.copy(corner = it)) }
            Choices("Opening animation", Anim.entries, folder.anim, { it.title }) { save(folder.copy(anim = it)) }
            SliderRow("Animation speed %", folder.speed, 50..200) { save(folder.copy(speed = it)) }
            Text("Show in tabs (All always shows it)", style = MaterialTheme.typography.titleSmall)
            library.tabs.filter { it.id != Tab.ALL }.forEach { t ->
                Check(t.name, t.id in folder.tabs) { on ->
                    save(folder.copy(tabs = if (on) folder.tabs + t.id else folder.tabs - t.id))
                }
            }
            if (library.categories.isNotEmpty()) Text("Categories", style = MaterialTheme.typography.titleSmall)
            library.categories.forEach { c ->
                Check(c.name, c.id in folder.categories) { on ->
                    save(folder.copy(categories = if (on) folder.categories + c.id else folder.categories - c.id))
                }
            }
            val inside = folder.apps.filter { it in byKey }
            if (inside.isNotEmpty()) Text("Order in folder", style = MaterialTheme.typography.titleSmall)
            inside.forEachIndexed { i, key ->
                fun move(target: Int) = save(folder.copy(apps = reorderWithin(folder.apps, inside, key, inside[target])))
                ListRow(byKey.getValue(key).label,
                    if (i > 0) ({ move(i - 1) }) else null,
                    if (i < inside.lastIndex) ({ move(i + 1) }) else null) {}
            }
            TextButton({ deleting = true }) { Text("Delete folder") }
            Text("Add or remove apps", style = MaterialTheme.typography.titleSmall)
        }
    }
    if (deleting) ConfirmDelete("Delete this folder? Its apps stay installed.", { deleting = false }) {
        model.library = library.deleteFolder(id)
        back()
    }
}
