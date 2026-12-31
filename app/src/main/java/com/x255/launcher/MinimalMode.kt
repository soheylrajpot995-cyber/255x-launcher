@file:OptIn(ExperimentalFoundationApi::class)

package com.x255.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** One scrolling list built for one hand: clock, favorites, then every app by name. */
@Composable
fun MinimalHome(
    model: AppModel, apps: List<App>, favorites: List<String>, hidden: Set<String>, searchHidden: Boolean,
    query: String, onQuery: (String) -> Unit, usage: Usage, launch: (App) -> Unit, menu: FavoriteMenu,
    widgets: WidgetController, resumes: Int, homePresses: Int, searchAll: () -> Unit,
    setFavorites: (List<String>) -> Unit, perform: (GestureAction) -> Unit, edit: () -> Unit, modifier: Modifier
) {
    val c = model.minimal
    val searching = query.isNotBlank()
    val visible = apps.filter { matches(it.label, it.pkg, query) && shown(it.key, hidden, searching, searchHidden) }
    val order = appOrder()
    val alphabetical = visible.sortedWith { a, b -> order.compare(a.label, b.label) }
    val sorted = when (c.sort) {
        MinimalSort.AZ -> alphabetical
        MinimalSort.ZA -> alphabetical.reversed()
        MinimalSort.NEWEST -> alphabetical.sortedByDescending { it.installed }
        MinimalSort.MOST_USED -> alphabetical.sortedByDescending { usage.opens[it.pkg] ?: 0 }
        MinimalSort.RECENT -> alphabetical.sortedByDescending { usage.lastUsed[it.pkg] ?: 0 }
    }
    val favoriteApps = if (searching || !c.showFavorites) emptyList() else
        favorites.mapNotNull { key -> visible.find { it.key == key } }.take(c.favoriteCount)
    val frequent = if (searching || c.frequentCount == 0) emptyList() else
        visible.filter { (usage.opens[it.pkg] ?: 0) > 0 && it.key !in favorites }
            .sortedByDescending { usage.opens[it.pkg] ?: 0 }.take(c.frequentCount)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val screen = LocalConfiguration.current.screenHeightDp
    var arranging by remember { mutableStateOf(false) }
    LaunchedEffect(homePresses) { if (homePresses > 0) { arranging = false; list.scrollToItem(0) } }
    val gestures = model.gesturesFor(LauncherMode.MINIMAL)
    fun act(action: GestureAction) { if (action.type == ActionType.EDIT_MODE) edit() else perform(action) }
    val group = remember { deviceLetterGroup() }
    val labels = sorted.map { it.label }
    val sections = remember(labels) { railSections(labels, group) }

    // items that come before the full list: header, two section titles and their rows
    val before = 1 + (if (favoriteApps.isEmpty()) 0 else favoriteApps.size + 1) +
        (if (frequent.isEmpty()) 0 else frequent.size + 1)

    @Composable
    fun Line(app: App, inFavorites: Boolean) {
        var open by remember { mutableStateOf(false) }
        Box {
            Row(
                Modifier.fillMaxWidth()
                    .itemGestures(gestures, GestureSurface.ICON, { launch(app) }, { open = true }, ::act)
                    .padding(vertical = c.spacing.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (c.icons) {
                    AppIcon(app, c.iconSize, description = null)
                    Spacer(Modifier.width(16.dp))
                }
                Text(app.label, Modifier.weight(1f), fontSize = c.textSize.sp, lineHeight = (c.textSize * 1.25f).sp,
                    fontFamily = fontFamily(c.font), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (c.textColor != 0) Color(c.textColor) else LocalContentColor.current)
            }
            menu(app, inFavorites, open) { open = false }
        }
    }

    @Composable
    fun Heading(text: String) = Text(text, Modifier.padding(top = 8.dp), fontSize = 13.sp,
        color = MaterialTheme.colorScheme.primary)

    Column(modifier) {
        Row(Modifier.weight(1f)) {
            val rail: @Composable () -> Unit = {
                if (c.rail && c.sort.alphabetical && !searching && sections.isNotEmpty()) {
                    var touched by remember { mutableStateOf<String?>(null) }
                    Column(
                        Modifier.width(28.dp).fillMaxHeight().pointerInput(sections, before) {
                            awaitEachGesture {
                                var change = awaitFirstDown()
                                while (change.pressed) {
                                    val i = (change.position.y / size.height * sections.size).toInt()
                                        .coerceIn(0, sections.lastIndex)
                                    val section = sections[i]
                                    touched = section.title
                                    scope.launch { list.scrollToItem(before + section.index) }
                                    change.consume()
                                    change = awaitPointerEvent().changes.first()
                                }
                                touched = null
                            }
                        }
                    ) {
                        sections.forEach {
                            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                                Text(it.title, fontSize = 10.sp, maxLines = 1,
                                    color = if (it.title == touched) MaterialTheme.colorScheme.primary
                                    else LocalContentColor.current)
                            }
                        }
                    }
                }
            }
            if (c.railLeft) rail()
            val background = Modifier.scrollingHomeGestures(
                gestures, !searching,
                atTop = { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 },
                firstPage = { true }, lastPage = { true }, rowsSwipe = true, perform = ::act)
            LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp).then(background), state = list) {
                item(key = "header") {
                    Column {
                        if (!searching) {
                            Spacer(Modifier.height((screen * c.oneHanded / 100).dp))
                            ModeClock(resumes, c.clock, c.date, c.clockSize, c.clockStyle, c.centerClock)
                            ModeWidgetList(model, LauncherMode.MINIMAL, widgets, false)
                        }
                    }
                }
                if (favoriteApps.isNotEmpty()) {
                    item(key = "favorites") {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Heading("Favorites")
                            TextButton({ arranging = true }) { Text("Arrange", fontSize = 12.sp) }
                        }
                    }
                    items(favoriteApps, key = { "favorite:" + it.key }) { Line(it, true) }
                }
                if (frequent.isNotEmpty()) {
                    item(key = "frequent") { Heading("Often used") }
                    items(frequent, key = { "often:" + it.key }) { Line(it, false) }
                }
                items(sorted, key = { it.key }) { Line(it, false) }
                if (sorted.isEmpty()) item { Text(if (apps.isEmpty()) "Loading apps…" else "No apps here") }
            }
            if (!c.railLeft) rail()
        }
        // at the bottom, within reach of a thumb
        OutlinedTextField(
            query, onQuery, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Search apps") },
            trailingIcon = {
                if (query.isNotEmpty()) TextButton({ onQuery("") }) { Text("✕") }
                else TextButton(searchAll) { Text("All") }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { sorted.firstOrNull()?.let(launch) })
        )
    }
    if (arranging) AlertDialog(
        onDismissRequest = { arranging = false },
        confirmButton = { TextButton({ arranging = false }) { Text("Done") } },
        title = { Text("Arrange favorites") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                FavoritesOrder(favorites, apps.filter { it.key !in hidden }, setFavorites)
            }
        }
    )
}
