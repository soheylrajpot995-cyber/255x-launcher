@file:OptIn(ExperimentalFoundationApi::class)

package com.x255.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * Gestures on the background of a scrolling screen. Scrolling keeps priority: swipe down only counts
 * when the list was already at the top, and a sideways swipe only when nothing else can use it.
 */
@Composable
fun Modifier.scrollingHomeGestures(
    config: GestureConfiguration, enabled: Boolean, atTop: () -> Boolean, firstPage: () -> Boolean,
    lastPage: () -> Boolean, rowsSwipe: Boolean, perform: (GestureAction) -> Unit
): Modifier {
    if (!enabled) return this
    val current by rememberUpdatedState(config)
    val run by rememberUpdatedState(perform)
    val top by rememberUpdatedState(atTop)
    val first by rememberUpdatedState(firstPage)
    val last by rememberUpdatedState(lastPage)
    val rows by rememberUpdatedState(rowsSwipe)
    fun fire(type: GestureType) {
        val action = current[GestureSurface.HOME, type]
        if (action.type != ActionType.NONE) run(action)
    }
    val double = config[GestureSurface.HOME, GestureType.DOUBLE_TAP].type != ActionType.NONE
    val held = config[GestureSurface.HOME, GestureType.LONG_PRESS].type != ActionType.NONE
    // rows and buttons take their own touches, so these only see empty space
    val taps = if (!double && !held) Modifier else Modifier.pointerInput(double, held) {
        detectTapGestures(
            onDoubleTap = if (double) { _ -> fire(GestureType.DOUBLE_TAP) } else null,
            onLongPress = if (held) { _ -> fire(GestureType.LONG_PRESS) } else null
        )
    }
    return then(taps).pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val wasTop = top()
            val wasFirst = first()
            val wasLast = last()
            val touch = Tracker(down)
            var taken = false
            while (touch.down) {
                val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                touch.update(changes)
                // two fingers belong to the launcher, so the list must not scroll
                if (touch.fingers >= 2) changes.forEach { it.consume() }
                else if (rows) {
                    // a row that swipes sideways consumes the movement before this pass
                    val after = awaitPointerEvent(PointerEventPass.Final).changes
                    if (after.any { it.isConsumed }) taken = true
                }
            }
            val type = classify(touch.fingers, touch.dx, touch.dy, touch.startSpan, touch.endSpan,
                touch.travelled > viewConfiguration.touchSlop, 56.dp.toPx())
            when (type) {
                null, GestureType.TAP, GestureType.SWIPE_UP -> {}
                GestureType.SWIPE_DOWN -> if (wasTop) fire(type)
                // vertical scrolling also consumes, but a sideways movement is never a scroll
                GestureType.SWIPE_LEFT -> if (wasLast && !taken) fire(type)
                GestureType.SWIPE_RIGHT -> if (wasFirst && !taken) fire(type)
                else -> fire(type)
            }
        }
    }
}

/** Tap, hold, double tap and any offered swipes on one app, dock icon or folder. */
@Composable
fun Modifier.itemGestures(
    config: GestureConfiguration, surface: GestureSurface, open: () -> Unit, menu: () -> Unit,
    perform: (GestureAction) -> Unit
): Modifier {
    val current by rememberUpdatedState(config)
    val opened by rememberUpdatedState(open)
    val held by rememberUpdatedState(menu)
    val run by rememberUpdatedState(perform)
    fun action(type: GestureType) = current[
        // dock icons share their tap with other icons
        if (surface == GestureSurface.DOCK && type == GestureType.TAP) GestureSurface.ICON else surface, type]
    fun fire(type: GestureType) {
        val action = action(type)
        when (action.type) {
            ActionType.NONE -> {}
            ActionType.OPEN_ITEM -> opened()
            ActionType.EDIT_ITEM -> held()
            else -> run(action)
        }
    }
    fun assigned(type: GestureType) = action(type).type != ActionType.NONE
    var result = combinedClickable(
        onClick = { fire(GestureType.TAP) },
        onLongClick = { fire(GestureType.LONG_PRESS) },
        onDoubleClick = if (assigned(GestureType.DOUBLE_TAP)) { { fire(GestureType.DOUBLE_TAP) } } else null
    )
    if (assigned(GestureType.SWIPE_LEFT) || assigned(GestureType.SWIPE_RIGHT)) result = result.pointerInput(surface) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                if (total < -56.dp.toPx()) fire(GestureType.SWIPE_LEFT)
                else if (total > 56.dp.toPx()) fire(GestureType.SWIPE_RIGHT)
            }
        ) { change, amount -> change.consume(); total += amount }
    }
    if (assigned(GestureType.SWIPE_UP) || assigned(GestureType.SWIPE_DOWN)) result = result.pointerInput(surface) {
        var total = 0f
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                if (total < -40.dp.toPx()) fire(GestureType.SWIPE_UP)
                else if (total > 40.dp.toPx()) fire(GestureType.SWIPE_DOWN)
            }
        ) { change, amount -> change.consume(); total += amount }
    }
    return result
}
