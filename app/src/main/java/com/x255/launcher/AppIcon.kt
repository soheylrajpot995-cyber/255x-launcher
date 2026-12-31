package com.x255.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** [scale] above 1 enlarges every icon; [live] is true while clock second hands should move. */
class IconSettings(val scale: Float, val live: Boolean, val render: (String) -> ImageBitmap?)

val LocalIcons = compositionLocalOf { IconSettings(1f, false) { null } }

/** The indicator settings and the number of notifications waiting per package. */
data class BadgeDisplay(val settings: BadgeConfiguration, val counts: Map<String, Int>)

val LocalBadges = compositionLocalOf { BadgeDisplay(BadgeConfiguration(), emptyMap()) }
val LocalBadgeSurface = compositionLocalOf { BadgeSurface.HOME }

/** Every screen draws app icons through this. */
@Composable
fun AppIcon(app: App, size: Int, modifier: Modifier = Modifier, description: String? = app.label) {
    val icons = LocalIcons.current
    val badges = LocalBadges.current
    val surface = LocalBadgeSurface.current
    var image by remember(app.icon) { mutableStateOf(app.icon) }
    // only clock icons that are on screen tick, and only while the launcher is in front
    if (app.clock && icons.live) LaunchedEffect(app.key, app.icon) {
        while (true) {
            withContext(Dispatchers.IO) { icons.render(app.key) }?.let { image = it }
            delay(1000 - System.currentTimeMillis() % 1000)
        }
    }
    Box(modifier.size((size * maxOf(icons.scale, 1f)).dp)) {
        Image(image, description, Modifier.fillMaxSize().pressEffect())
        val text = badges.settings.text(app.pkg, badges.counts[app.pkg] ?: 0, surface)
        if (text != null) Badge(text, badges.settings.style(surface))
    }
}

/** A folder shows the total for its apps, leaving out apps whose indicator is hidden. */
@Composable
fun BoxScope.FolderBadge(keys: List<String>) {
    val badges = LocalBadges.current
    val surface = LocalBadgeSurface.current
    val settings = badges.settings
    val total = keys.map { it.substringBefore('/') }.distinct()
        .filter { settings.apps[it] != AppBadge.OFF }.sumOf { badges.counts[it] ?: 0 }
    val text = settings.text("", total, surface)
    if (text != null) Badge(text, settings.style(surface))
}

@Composable
fun BoxScope.Badge(text: String, style: BadgeStyle) {
    val corner = when (style.corner) {
        BadgeCorner.TOP_END -> Alignment.TopEnd
        BadgeCorner.TOP_START -> Alignment.TopStart
        BadgeCorner.BOTTOM_END -> Alignment.BottomEnd
        BadgeCorner.BOTTOM_START -> Alignment.BottomStart
    }
    val color = Color(style.color)
    val size = if (text.isEmpty()) (style.size * 0.65f).dp else style.size.dp
    val bright = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue > 0.6f
    Box(Modifier.align(corner).zIndex(1f).defaultMinSize(size, size).background(color, CircleShape), Alignment.Center) {
        if (text.isNotEmpty()) Text(text, Modifier.padding(horizontal = 3.dp), color = if (bright) Color.Black else Color.White,
            fontSize = (style.size * 0.6f).sp, maxLines = 1)
    }
}
