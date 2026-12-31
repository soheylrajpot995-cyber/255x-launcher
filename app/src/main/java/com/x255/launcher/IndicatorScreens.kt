package com.x255.launcher

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun StyleControls(title: String, s: BadgeStyle, change: (BadgeStyle) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Toggle("Show indicators", s.enabled) { change(s.copy(enabled = it)) }
    if (!s.enabled) return
    Toggle("Show numbers instead of dots", s.numbers) { change(s.copy(numbers = it)) }
    SliderRow("Size", s.size, 8..28) { change(s.copy(size = it)) }
    Choices("Position", BadgeCorner.entries, s.corner, { it.title }) { change(s.copy(corner = it)) }
    ColorChoice("Color", s.color) { change(s.copy(color = if (it == 0) BadgeStyle().color else it)) }
}

@Composable
fun BadgeSettings(model: AppModel, apps: List<App>, resumes: Int, back: () -> Unit) {
    val context = LocalContext.current
    val c = model.badges
    val granted = remember(resumes) { NotificationBadgeManager.granted(context) }
    var explaining by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    fun set(next: BadgeConfiguration) { model.badges = next }
    Screen("Notification indicators", back) {
        Toggle("Notification dots and numbers", c.enabled) {
            set(c.copy(enabled = it))
            if (it && !granted) explaining = true
        }
        Text(if (granted) "Notification access: allowed" else "Notification access: not allowed, so nothing is shown")
        if (c.enabled && !granted) Text("Indicators stay off until access is allowed. The rest of the launcher " +
            "works without it.", fontSize = 13.sp)
        TextButton({ explaining = true }) { Text(if (granted) "Change access" else "Allow access") }
        Text("Numbers come from the notifications waiting right now. They can differ from an app's own unread " +
            "count. Ongoing notifications and channels with dots turned off are not counted.", fontSize = 12.sp)
        if (c.enabled) {
            StyleControls("Home screen, lists and drawer", c.home) { set(c.copy(home = it)) }
            HorizontalDivider()
            StyleControls("Dock", c.dock) { set(c.copy(dock = it)) }
            HorizontalDivider()
            Text("Per app", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Find an app") })
            val shown = apps.distinctBy { it.pkg }
                .filter { if (filter.isBlank()) it.pkg in c.apps else matches(it.label, it.pkg, filter) }.take(20)
            if (filter.isBlank() && shown.isEmpty()) Text("All apps use the settings above. Search to change one.", fontSize = 12.sp)
            shown.forEach { app ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 32, description = null)
                        Spacer(Modifier.width(12.dp))
                        Text(app.label)
                    }
                    Choices("", AppBadge.entries, c.apps[app.pkg] ?: AppBadge.DEFAULT, { it.title }) { set(c.set(app.pkg, it)) }
                }
            }
        }
    }
    if (explaining) AlertDialog(
        onDismissRequest = { explaining = false },
        title = { Text("Notification access") },
        text = {
            Text("Android's notification access lets an app see all your notifications, including their contents. " +
                "2.55x Launcher reads only which app posted each one and how many there are. It does not read titles " +
                "or text, and it saves and sends nothing.\n\nOn the next screen, turn on \"2.55x Launcher indicators\". " +
                "If it is greyed out, open this app's info page, use the menu to allow restricted settings, and try again. " +
                "You can turn access off there at any time.")
        },
        confirmButton = {
            TextButton({
                explaining = false
                runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    .onFailure {
                        Toast.makeText(context, "This device has no notification access screen", Toast.LENGTH_LONG).show()
                    }
            }) { Text("Open settings") }
        },
        dismissButton = { TextButton({ explaining = false }) { Text("Not now") } }
    )
}

@Composable
fun AllAnimationSettings(model: AppModel, back: () -> Unit) {
    val a = model.animations
    fun set(next: AnimationConfiguration) { model.animations = next }
    var replay by remember { mutableIntStateOf(0) }
    Screen("Animations", back) {
        Toggle("Turn off launcher animations", a.off) { set(a.copy(off = it)) }
        Toggle("Reduced motion (short fades only)", a.reduced, enabled = !a.off) { set(a.copy(reduced = it)) }
        if (!a.off) SliderRow("Speed %", a.speed, 50..200) { set(a.copy(speed = it)) }
        if (!a.still) {
            SliderRow("Intensity %", a.intensity, 0..200) { set(a.copy(intensity = it)) }
            Motion.entries.forEach { motion ->
                Choices(motion.title, listOf<Anim?>(null) + Anim.entries, a.styles[motion],
                    { it?.title ?: if (motion == Motion.FOLDER || motion == Motion.DRAWER) "Own setting" else "Default" }) {
                    set(a.copy(styles = if (it == null) a.styles - motion else a.styles + (motion to it)))
                    replay++
                }
            }
            Choices("Home page switching", PageMotion.entries, a.pages, { it.title }) { set(a.copy(pages = it)) }
            Choices("Icon while touched", PressMotion.entries, a.press, { it.title }) { set(a.copy(press = it)) }
        }
        key(replay, a) {
            OutlinedCard(Modifier.fillMaxWidth().height(72.dp).entrance(Anim.SCALE, 100, Motion.FOLDER)) {
                Text("Folder animation sample", Modifier.padding(16.dp))
            }
        }
        TextButton({ replay++ }) { Text("Replay") }
        Text("The app drawer and each folder also keep their own style settings.", fontSize = 12.sp)
    }
}

@Composable
fun UnifiedSearchSettings(
    model: AppModel, searchHidden: Boolean, setSearchHidden: (Boolean) -> Unit,
    gestureDrawer: Boolean, setGestureDrawer: (Boolean) -> Unit, go: (String) -> Unit, back: () -> Unit
) {
    Screen("Search", back) {
        Text("Sources", style = MaterialTheme.typography.titleSmall)
        SearchSource.entries.forEach { source ->
            val on = source in model.searchSources
            Toggle(source.title, on) {
                val next = if (on) model.searchSources - source else model.searchSources + source
                model.searchSources = next.ifEmpty { SearchSource.entries.toSet() }
            }
        }
        Toggle("Find hidden apps", searchHidden) { setSearchHidden(it) }
        Toggle("Keep recent searches", model.drawer.history) {
            model.drawer = model.drawer.copy(history = it)
            if (!it) model.history = emptyList()
        }
        TextButton({ model.history = emptyList() }, enabled = model.history.isNotEmpty()) { Text("Clear search history") }
        Toggle("Search gesture opens drawer search (Classic)", gestureDrawer) { setGestureDrawer(it) }
        NavRow("App drawer search settings") { go("search") }
        Text("Search works entirely on this device.", fontSize = 12.sp)
    }
}
