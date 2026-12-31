package com.x255.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.unit.dp

/** What the fingers have done so far. */
internal class Tracker(first: PointerInputChange) {
    private val last = LinkedHashMap<PointerId, Offset>().apply { put(first.id, first.position) }
    private var origin = first.position
    var fingers = 1
    var dx = 0f
    var dy = 0f
    var startSpan = 0f
    var endSpan = 0f
    var travelled = 0f
    var down = true

    fun update(changes: List<PointerInputChange>) {
        changes.filter { it.pressed }.forEach { c ->
            if (c.id !in last) {
                last[c.id] = c.position
                if (last.size == 2) {
                    fingers = 2
                    val (a, b) = last.values.toList()
                    origin = (a + b) / 2f
                    startSpan = (a - b).getDistance()
                    endSpan = startSpan
                    dx = 0f
                    dy = 0f
                }
            } else last[c.id] = c.position
        }
        val pressed = changes.filter { it.pressed }.map { it.id }.toSet()
        // movement is frozen once a finger of a two-finger gesture lifts
        if (fingers == 1 || last.size >= 2 && last.keys.take(2).all { it in pressed }) {
            val points = last.values.take(fingers)
            val centre = if (fingers == 1) points[0] else (points[0] + points[1]) / 2f
            val move = centre - origin
            if (fingers == 1) changes.firstOrNull { it.id in last }?.let {
                dx = it.position.x - origin.x
                dy = it.position.y - origin.y
            } else {
                dx = move.x
                dy = move.y
                endSpan = (points[0] - points[1]).getDistance()
            }
        }
        travelled = maxOf(travelled, Offset(dx, dy).getDistance(), kotlin.math.abs(endSpan - startSpan))
        down = pressed.isNotEmpty()
    }
}

sealed interface TouchResult {
    /** A single finger stayed still. It is still down. */
    object Held : TouchResult
    data class Ended(val type: GestureType?) : TouchResult
}

/** Follows a touch that began with [first] until it is held or lifted. */
suspend fun AwaitPointerEventScope.track(first: PointerInputChange): TouchResult {
    val touch = Tracker(first)
    fun step(changes: List<PointerInputChange>) {
        touch.update(changes)
        // two fingers belong to the launcher, so pages must not scroll
        if (touch.fingers >= 2) changes.forEach { it.consume() }
    }
    val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (touch.down && touch.fingers == 1 && touch.travelled <= viewConfiguration.touchSlop) {
            step(awaitPointerEvent(PointerEventPass.Initial).changes)
        }
        true
    }
    if (settled == null) return TouchResult.Held
    while (touch.down) step(awaitPointerEvent(PointerEventPass.Initial).changes)
    return TouchResult.Ended(classify(touch.fingers, touch.dx, touch.dy, touch.startSpan, touch.endSpan,
        touch.travelled > viewConfiguration.touchSlop, 56.dp.toPx()))
}

/** After a first tap: true when a second tap follows in time. */
suspend fun AwaitPointerEventScope.secondTap(near: Offset): Boolean {
    val next = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
        var found: PointerInputChange? = null
        while (found == null) {
            found = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed && !it.previousPressed }
        }
        found
    } ?: return false
    if ((next.position - near).getDistance() > 80.dp.toPx()) return false
    return (track(next) as? TouchResult.Ended)?.type == GestureType.TAP
}

suspend fun AwaitPointerEventScope.drain() {
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
}
