package com.x255.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A screen-shaped box of the given height. */
@Composable
fun screenShape(height: Int): Modifier {
    val screen = LocalConfiguration.current
    val width = height * screen.screenWidthDp.toFloat() / maxOf(1, screen.screenHeightDp)
    return Modifier.size(width.dp, height.dp)
}

@Composable
fun HomeLookSettings(
    model: AppModel, layout: Layout, apps: List<App>, arrange: (Layout) -> Unit, back: () -> Unit, go: (String) -> Unit
) {
    val home = model.home
    fun set(next: HomeAppearance) { model.home = next }
    Screen("Home screen appearance", back, scroll = false) {
        HomePreview(model, layout, apps, null, screenShape(260))
        Screenful {
            Stepper("Columns", layout.cols, 3..12) { arrange(layout.resize(it, layout.rows, layout.dock)) }
            Stepper("Rows", layout.rows, 3..12) { arrange(layout.resize(layout.cols, it, layout.dock)) }
            SliderRow("Icon size", home.iconSize, 24..96) { set(home.copy(iconSize = it)) }
            SliderRow("Space between icon and label", home.iconGap, 0..24) { set(home.copy(iconGap = it)) }
            SliderRow("Horizontal spacing", home.hSpacing, 0..24) { set(home.copy(hSpacing = it)) }
            SliderRow("Vertical spacing", home.vSpacing, 0..24) { set(home.copy(vSpacing = it)) }
            Toggle("Show labels", home.labels) { set(home.copy(labels = it)) }
            SliderRow("Label size", home.labelSize, 8..20) { set(home.copy(labelSize = it)) }
            Choices("Label font", LabelFont.entries, home.font, { it.title }) { set(home.copy(font = it)) }
            ColorChoice("Label color (A = white)", home.labelColor) { set(home.copy(labelColor = it)) }
            SliderRow("Page padding", home.pagePadding, 0..40) { set(home.copy(pagePadding = it)) }
            SliderRow("Top margin", home.top, 0..120) { set(home.copy(top = it)) }
            SliderRow("Bottom margin", home.bottom, 0..120) { set(home.copy(bottom = it)) }
            SliderRow("Wallpaper dimming %", home.dim, 0..90) { set(home.copy(dim = it)) }
            Toggle("Move the second hand on clock icons", home.secondHand) { set(home.copy(secondHand = it)) }
            Text("Only clock icons from a supporting pack, and only while the launcher is in front.", fontSize = 12.sp)
            NavRow("Dock appearance") { go("docklook") }
            TextButton({ set(HomeAppearance()) }) { Text("Reset home appearance") }
        }
    }
}

/** The scrolling controls under a preview that stays put. */
@Composable
fun ColumnScope.Screenful(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        Arrangement.spacedBy(8.dp), content = content)
}

@Composable
fun DockLookSettings(model: AppModel, layout: Layout, apps: List<App>, arrange: (Layout) -> Unit, back: () -> Unit) {
    val dock = model.dock
    fun set(next: DockAppearance) { model.dock = next }
    Screen("Dock appearance", back, scroll = false) {
        HomePreview(model, layout, apps, null, screenShape(260))
        Screenful {
            Toggle("Show the dock", dock.visible) { set(dock.copy(visible = it)) }
            Stepper("Dock slots (0 moves icons to pages)", layout.dock, 0..7) {
                arrange(layout.resize(layout.cols, layout.rows, it))
            }
            SliderRow("Dock height", dock.height, 48..140) { set(dock.copy(height = it)) }
            SliderRow("Dock icon size", dock.iconSize, 24..96) { set(dock.copy(iconSize = it)) }
            ColorChoice("Dock background (A = black)", dock.color) { set(dock.copy(color = it)) }
            SliderRow("Dock opacity %", dock.opacity, 0..100) { set(dock.copy(opacity = it)) }
            SliderRow("Dock corner radius", dock.corner, 0..48) { set(dock.copy(corner = it)) }
            TextButton({ set(DockAppearance()) }) { Text("Reset dock appearance") }
        }
    }
}
