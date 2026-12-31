@file:OptIn(ExperimentalLayoutApi::class)

package com.x255.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Stepper(text: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        TextButton({ change(value - 1) }, enabled = value > range.first) { Text("−") }
        Text("$value")
        TextButton({ change(value + 1) }, enabled = value < range.last) { Text("+") }
    }
}

@Composable
fun Toggle(text: String, value: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Switch(value, change, enabled = enabled)
    }
}

@Composable
fun SliderRow(text: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    var live by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column {
        Text("$text: ${live.toInt()}")
        Slider(live, { live = it }, valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChangeFinished = { change(live.toInt()) })
    }
}

@Composable
fun <T> Choices(title: String, options: List<T>, selected: T, label: (T) -> String, pick: (T) -> Unit) {
    Column {
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { FilterChip(it == selected, { pick(it) }, { Text(label(it)) }) }
        }
    }
}

private val swatches = listOf(0, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF455A64.toInt(), 0xFFD32F2F.toInt(),
    0xFFF57C00.toInt(), 0xFFFBC02D.toInt(), 0xFF388E3C.toInt(), 0xFF1976D2.toInt(), 0xFF7B1FA2.toInt())

/** 0 means automatic. */
@Composable
fun ColorChoice(title: String, value: Int, change: (Int) -> Unit) {
    var hex by remember(value) { mutableStateOf(if (value == 0) "" else "#%08X".format(value)) }
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            swatches.forEach { color ->
                OutlinedButton({ change(color) }, Modifier.size(40.dp), shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (color == 0) Color.Transparent else Color(color))) {
                    Text(if (color == value) "✓" else if (color == 0) "A" else "",
                        color = if (color == 0) LocalContentColor.current else Color.Gray)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(hex, { hex = it }, Modifier.weight(1f), singleLine = true,
                label = { Text("Hex #RRGGBB (A = automatic)") })
            // applied on tap, so a longer #AARRGGBB value can be typed in full
            TextButton({ parseColor(hex)?.let(change) }, enabled = parseColor(hex) != null) { Text("Set") }
        }
    }
}

private val symbols = listOf("", "★", "♥", "⚙", "♫", "✉", "⌂", "✈", "🎮", "📷", "💼", "💬", "🛒", "📚")

/** Icons for tabs, categories and folders are a symbol or emoji, so they work offline. */
@Composable
fun SymbolChoice(value: String, change: (String) -> Unit) {
    Column {
        Choices("Icon", symbols, value, { it.ifEmpty { "None" } }, change)
        OutlinedTextField(value, { change(it.take(8)) }, singleLine = true, label = { Text("Or type an emoji") })
    }
}

@Composable
fun NameField(value: String, valid: (String) -> Boolean, action: String, clear: Boolean, save: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true, label = { Text("Name") })
        TextButton({ save(text.trim()); if (clear) text = "" }, enabled = valid(text)) { Text(action) }
    }
}

/** A full settings page with a back button. */
@Composable
fun Screen(title: String, back: () -> Unit, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(back) { Text("‹ Back") }
            Text(title, fontSize = 20.sp)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content
        )
    }
}

@Composable
fun NavRow(text: String, open: () -> Unit) {
    TextButton(open, Modifier.fillMaxWidth()) { Text(text, Modifier.weight(1f)); Text("›") }
}

val LocalAnimations = compositionLocalOf { AnimationConfiguration() }

/** Entrance animation; replays when the element is composed again. */
@Composable
fun Modifier.entrance(anim: Anim, speed: Int, motion: Motion = Motion.DRAWER): Modifier {
    val settings = LocalAnimations.current
    val style = settings.style(motion, anim)
    val pace = settings.combinedSpeed(speed)
    val progress = remember(style, pace) { Animatable(if (style == Anim.NONE) 1f else 0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(duration(style, pace))) }
    return graphicsLayer {
        val f = intensify(frame(style, progress.value), settings.strength)
        alpha = f.alpha
        scaleX = f.scale
        scaleY = f.scale
        translationY = f.offset * size.height
    }
}

/** How a home page looks while it is swiped. */
@Composable
fun Modifier.pageMotion(pager: PagerState, page: Int): Modifier {
    val settings = LocalAnimations.current
    if (settings.pages == PageMotion.SLIDE || settings.still) return this
    return graphicsLayer {
        val f = pageFrame(settings.pages, pager.currentPage - page + pager.currentPageOffsetFraction, settings.strength)
        alpha = f.alpha
        scaleX = f.scale
        scaleY = f.scale
    }
}

/** Shrinks or grows an icon while a finger is on it. Touches are only observed, never taken. */
@Composable
fun Modifier.pressEffect(): Modifier {
    val settings = LocalAnimations.current
    if (settings.press == PressMotion.NONE || settings.still) return this
    var down by remember { mutableStateOf(false) }
    val change = 0.15f * settings.strength
    val target = if (!down) 1f else if (settings.press == PressMotion.SHRINK) 1f - change else 1f + change
    val scale by animateFloatAsState(target, tween(10000 / settings.speed), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) down = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
        }
    }
}

fun composeShape(shape: IconShape): Shape = when (shape) {
    IconShape.CIRCLE -> CircleShape
    IconShape.ROUNDED, IconShape.SYSTEM -> RoundedCornerShape(22)
    IconShape.SQUIRCLE -> RoundedCornerShape(40)
    IconShape.TEARDROP -> RoundedCornerShape(50, 50, 12, 50)
    IconShape.CUSTOM -> RectangleShape
}
