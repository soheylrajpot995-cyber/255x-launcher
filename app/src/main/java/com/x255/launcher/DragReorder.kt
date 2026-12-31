package com.x255.launcher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

class ReorderState {
    val bounds = HashMap<String, Rect>()
    var dragging by mutableStateOf<String?>(null)
}

@Composable
fun Modifier.reorderItem(state: ReorderState, key: String): Modifier {
    DisposableEffect(key) { onDispose { state.bounds.remove(key) } }
    return onGloballyPositioned { state.bounds[key] = it.boundsInRoot() }
}

/**
 * Long-press and drag items reported with [reorderItem]. Releasing without moving calls [hold].
 * [edge] is called repeatedly while dragging near an edge and must suspend between steps.
 */
@Composable
fun ReorderBox(
    enabled: Boolean, state: ReorderState, move: (String, String) -> Unit, hold: (String) -> Unit,
    edge: suspend (x: Int, y: Int) -> Unit, ghost: @Composable (String) -> Unit,
    modifier: Modifier, drop: (String, String?) -> Unit = { _, _ -> }, content: @Composable () -> Unit
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableIntStateOf(0) }
    var height by remember { mutableIntStateOf(0) }
    var at by remember { mutableStateOf(Offset.Zero) }
    val onMove by rememberUpdatedState(move)
    val onHold by rememberUpdatedState(hold)
    val onDrop by rememberUpdatedState(drop)
    val onEdge by rememberUpdatedState(edge)
    val density = LocalDensity.current.density

    fun hit(point: Offset) = state.bounds.entries.firstOrNull { it.value.contains(point + origin) }?.key

    val near = 40 * density
    val dx = if (state.dragging == null) 0 else if (at.x < near) -1 else if (at.x > width - near) 1 else 0
    val dy = if (state.dragging == null) 0 else if (at.y < near) -1 else if (at.y > height - near) 1 else 0
    LaunchedEffect(dx, dy) { while (dx != 0 || dy != 0) onEdge(dx, dy) }

    val gestures = if (!enabled) Modifier else Modifier.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val key = hit(down.position) ?: return@awaitEachGesture
            val endedEarly = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
                true
            }
            if (endedEarly != null) return@awaitEachGesture
            at = down.position
            state.dragging = key
            var moved = false
            var last: String? = null
            try {
                while (true) {
                    // the Initial pass runs before the list, so it cannot scroll while we drag
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    event.changes.forEach { it.consume() }
                    if (!change.pressed) {
                        if (!moved) onHold(key) else onDrop(key, hit(change.position))
                        break
                    }
                    at = change.position
                    if ((at - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved) {
                        val target = hit(at)
                        if (target == null || target == key) last = null
                        else if (target != last) { last = target; onMove(key, target) }
                    }
                }
            } finally {
                state.dragging = null
            }
        }
    }

    Box(modifier
        .onGloballyPositioned { origin = it.positionInRoot(); width = it.size.width; height = it.size.height }
        .then(gestures)
    ) {
        content()
        state.dragging?.let { key ->
            Box(Modifier.offset {
                IntOffset((at.x - 28 * density).roundToInt(), (at.y - 56 * density).roundToInt())
            }) { ghost(key) }
        }
    }
}
