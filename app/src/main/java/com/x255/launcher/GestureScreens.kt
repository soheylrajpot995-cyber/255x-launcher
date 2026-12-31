package com.x255.launcher

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Home folders a gesture can open, as "argument" to name. Classic ones without an id get one when picked. */
private fun homeFolders(model: AppModel, layout: Layout): List<Triple<String, String, Slot?>> =
    layout.items.entries.mapNotNull { (slot, entry) ->
        if (entry !is Entry.Folder) null else Triple(
            if (entry.look.id.isEmpty()) "" else "home:${entry.look.id}",
            entry.name + if (slot.page == DOCK) " (Classic dock)" else " (Classic page ${slot.page + 1})", slot)
    } + model.productivity.folders.map { Triple("prod:${it.id}", it.name + " (Productivity)", null) }

private fun describe(
    action: GestureAction, apps: List<App>, model: AppModel, layout: Layout
): String = when (action.type) {
    ActionType.APP -> "Open " + (apps.find { it.key == action.argument }?.label ?: "a removed app")
    ActionType.FOLDER -> "Open folder " +
        (model.library.folders.find { it.id == action.argument }?.name ?: "(deleted)")
    ActionType.HOME_FOLDER -> "Open " +
        (homeFolders(model, layout).find { it.first == action.argument }?.second ?: "a removed folder")
    else -> action.type.title
}

/** Explains the accessibility service before sending the user to turn it on. */
@Composable
fun AccessDialog(type: ActionType, close: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Accessibility access needed") },
        text = {
            Text("To “${type.title.lowercase()}”, Android requires the launcher’s accessibility service. " +
                "It is used only for the system actions you assign: notifications, quick settings, recent apps " +
                "and lock screen. It does not read the screen or collect anything.\n\n" +
                "If Android says the setting is restricted (common for apps installed from an APK), open " +
                "this app’s App info, use the menu to allow restricted settings, then try again.")
        },
        confirmButton = {
            TextButton({
                close()
                runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onFailure { Toast.makeText(context, "Not available on this device", Toast.LENGTH_SHORT).show() }
            }) { Text("Open settings") }
        },
        dismissButton = { TextButton(close) { Text("Not now") } }
    )
}

@Composable
fun GestureHub(model: AppModel, apps: List<App>, layout: Layout, back: () -> Unit, go: (String) -> Unit) {
    var seen by remember { mutableStateOf<GestureType?>(null) }
    var resetting by remember { mutableStateOf(false) }
    Screen("Gestures", back, scroll = false) {
        var mode by rememberSaveable { mutableStateOf(model.modes.current) }
        Choices("Mode", LauncherMode.entries, mode, { it.title }) { mode = it }
        GestureSurface.entries.filter { s -> Gestures.slots(mode).any { it.surface == s } }.forEach { surface ->
            NavRow("${surface.title} gestures") { go("gesture:${mode.name},${surface.name}") }
        }
        TextButton({ resetting = true }) { Text("Reset all gestures") }
        if (mode != LauncherMode.CLASSIC)
            Text("These screens scroll, so swiping up and swiping rows up or down are not offered.", fontSize = 12.sp)
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(bottom = 12.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        when (val result = track(down)) {
                            TouchResult.Held -> { seen = GestureType.LONG_PRESS; drain() }
                            is TouchResult.Ended -> seen =
                                if (result.type == GestureType.TAP && secondTap(down.position)) GestureType.DOUBLE_TAP
                                else result.type
                        }
                    }
                },
            Alignment.Center
        ) {
            val type = seen
            Text(if (type == null) "Try a gesture here"
                else if (GestureSlot(GestureSurface.HOME, type) !in Gestures.slots) type.title
                else if (GestureSlot(GestureSurface.HOME, type) !in Gestures.slots(mode)) "${type.title}\nNot used in this mode"
                else "${type.title}\nOn the home screen: " +
                    describe(model.gesturesFor(mode)[GestureSurface.HOME, type], apps, model, layout))
        }
    }
    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false },
        text = { Text("Put the gestures of all three modes back to their defaults?") },
        confirmButton = {
            TextButton({
                LauncherMode.entries.forEach { model.setGesturesFor(it, GestureConfiguration(mode = it)) }
                resetting = false
            }) { Text("Reset") }
        },
        dismissButton = { TextButton({ resetting = false }) { Text("Cancel") } }
    )
}

@Composable
fun GestureList(
    model: AppModel, apps: List<App>, layout: Layout, arrange: (Layout) -> Unit, mode: LauncherMode,
    surface: GestureSurface, back: () -> Unit
) {
    val config = model.gesturesFor(mode)
    var editing by remember { mutableStateOf<GestureSlot?>(null) }
    var choosing by remember { mutableStateOf<ActionType?>(null) }
    var confirming by remember { mutableStateOf<GestureAction?>(null) }
    var access by remember { mutableStateOf<ActionType?>(null) }

    fun close() { editing = null; choosing = null; confirming = null }
    fun save(action: GestureAction) {
        val slot = editing ?: return
        model.setGesturesFor(mode, config.set(slot, action))
        if (action.type.system && ActionService.instance == null) access = action.type
        close()
    }
    fun pick(action: GestureAction) {
        val slot = editing ?: return
        if (config.warning(slot, action) != null) { confirming = action; choosing = null }
        else save(action)
    }

    Screen("${mode.title}: ${surface.title}", back) {
        if (surface == GestureSurface.DOCK) Text("A single tap on a dock icon follows the App icons setting.", fontSize = 12.sp)
        if (surface != GestureSurface.HOME && mode == LauncherMode.CLASSIC)
            Text("A swipe set to None counts as a home-screen swipe.", fontSize = 12.sp)
        if (surface == GestureSurface.HOME && mode != LauncherMode.CLASSIC)
            Text("Swipe down works when the list is at the top. Holding and double tap work on empty space.", fontSize = 12.sp)
        Gestures.slots(mode).filter { it.surface == surface }.forEach { slot ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(slot.type.title)
                    Text(describe(config[slot], apps, model, layout), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary)
                }
                TextButton({ editing = slot }) { Text("Edit") }
                TextButton({ model.setGesturesFor(mode, config.reset(slot)) }, enabled = slot in config.changes) {
                    Text("Reset")
                }
            }
        }
    }

    editing?.let { slot ->
        val pending = confirming
        val choice = choosing
        when {
            pending != null -> AlertDialog(
                onDismissRequest = { close() },
                text = { Text(config.warning(slot, pending).orEmpty()) },
                confirmButton = { TextButton({ save(pending) }) { Text("Use it") } },
                dismissButton = { TextButton({ close() }) { Text("Cancel") } }
            )
            else -> AlertDialog(
                onDismissRequest = { close() },
                title = { Text(slot.type.title) },
                confirmButton = { TextButton({ close() }) { Text("Cancel") } },
                text = {
                    LazyColumn {
                        when (choice) {
                            ActionType.APP -> items(apps, key = { it.key }) { app ->
                                NavRow(app.label) { pick(GestureAction(ActionType.APP, app.key)) }
                            }
                            ActionType.FOLDER -> {
                                if (model.library.folders.isEmpty())
                                    item { Text("Create a drawer folder first (App drawer, then Folders).") }
                                items(model.library.folders, key = { it.id }) { folder ->
                                    NavRow(folder.name) { pick(GestureAction(ActionType.FOLDER, folder.id)) }
                                }
                            }
                            ActionType.HOME_FOLDER -> {
                                val folders = homeFolders(model, layout)
                                if (folders.isEmpty()) item { Text("There are no home folders yet.") }
                                items(folders) { (argument, name, place) ->
                                    NavRow(name) {
                                        var target = argument
                                        if (target.isEmpty() && place != null) {
                                            layout.identifyFolder(place, java.util.UUID.randomUUID().toString().take(8))
                                                ?.let { (next, id) -> arrange(next); target = "home:$id" }
                                        }
                                        if (target.isNotEmpty()) pick(GestureAction(ActionType.HOME_FOLDER, target))
                                    }
                                }
                            }
                            else -> items(Gestures.allowed(slot, mode).filter { ActionService.supported(it) }) { type ->
                                Text(type.title, Modifier.fillMaxWidth().clickable {
                                    if (type == ActionType.APP || type == ActionType.FOLDER || type == ActionType.HOME_FOLDER)
                                        choosing = type
                                    else pick(GestureAction(type))
                                }.padding(12.dp))
                            }
                        }
                    }
                }
            )
        }
    }
    access?.let { AccessDialog(it) { access = null } }
}
