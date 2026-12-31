package com.x255.launcher

import kotlin.math.abs

enum class GestureSurface(val title: String) {
    HOME("Home screen"), DOCK("Dock icons"), ICON("App icons"), FOLDER("Folders")
}

enum class GestureType(val title: String) {
    TAP("Single tap"), DOUBLE_TAP("Double tap"), LONG_PRESS("Long press"),
    SWIPE_UP("Swipe up"), SWIPE_DOWN("Swipe down"), SWIPE_LEFT("Swipe left"), SWIPE_RIGHT("Swipe right"),
    TWO_UP("Two-finger swipe up"), TWO_DOWN("Two-finger swipe down"), TWO_TAP("Two-finger tap"),
    PINCH_IN("Pinch in"), PINCH_OUT("Pinch out"), CONTENT_SWIPE_DOWN("Swipe down inside an open folder")
}

enum class ActionType(val title: String) {
    NONE("None"), OPEN_ITEM("Open it"), EDIT_ITEM("Move or remove menu"), ADD_ITEM("Add app or folder here"),
    CLOSE_FOLDER("Close folder"), DRAWER("Open app drawer"), SEARCH("Open search"),
    NOTIFICATIONS("Open notifications"), QUICK_SETTINGS("Open quick settings"),
    SETTINGS("Open launcher settings"), RECENTS("Open recent apps"), LOCK("Lock screen"),
    APP("Open a chosen app"), FOLDER("Open a chosen drawer folder"), HOME_FOLDER("Open a chosen home folder"),
    WALLPAPER("Open wallpaper settings"), EDIT_MODE("Home screen edit mode"),
    PRODUCTIVITY("Switch to Productivity Mode"), MINIMAL("Switch to Minimal Mode");

    /** These need the accessibility service. */
    val system get() = this == NOTIFICATIONS || this == QUICK_SETTINGS || this == RECENTS || this == LOCK
}

data class GestureAction(val type: ActionType, val argument: String = "")

data class GestureSlot(val surface: GestureSurface, val type: GestureType) {
    val id get() = "${surface.name}.${type.name}"
}

object Gestures {
    val none = GestureAction(ActionType.NONE)

    private val defaults: Map<GestureSlot, GestureAction> = buildMap {
        fun put(s: GestureSurface, t: GestureType, a: ActionType) = put(GestureSlot(s, t), GestureAction(a))
        put(GestureSurface.HOME, GestureType.SWIPE_UP, ActionType.DRAWER)
        put(GestureSurface.HOME, GestureType.LONG_PRESS, ActionType.ADD_ITEM)
        put(GestureSurface.ICON, GestureType.TAP, ActionType.OPEN_ITEM)
        put(GestureSurface.ICON, GestureType.LONG_PRESS, ActionType.EDIT_ITEM)
        put(GestureSurface.DOCK, GestureType.LONG_PRESS, ActionType.EDIT_ITEM)
        put(GestureSurface.FOLDER, GestureType.TAP, ActionType.OPEN_ITEM)
        put(GestureSurface.FOLDER, GestureType.LONG_PRESS, ActionType.EDIT_ITEM)
        put(GestureSurface.FOLDER, GestureType.CONTENT_SWIPE_DOWN, ActionType.CLOSE_FOLDER)
    }

    private val classicSlots: List<GestureSlot> = buildList {
        fun add(s: GestureSurface, vararg t: GestureType) = t.forEach { add(GestureSlot(s, it)) }
        add(GestureSurface.HOME, *GestureType.entries.filter { it != GestureType.CONTENT_SWIPE_DOWN }.toTypedArray())
        add(GestureSurface.DOCK, GestureType.SWIPE_UP, GestureType.SWIPE_DOWN, GestureType.DOUBLE_TAP, GestureType.LONG_PRESS)
        add(GestureSurface.ICON, GestureType.TAP, GestureType.DOUBLE_TAP, GestureType.LONG_PRESS,
            GestureType.SWIPE_UP, GestureType.SWIPE_DOWN)
        add(GestureSurface.FOLDER, GestureType.TAP, GestureType.DOUBLE_TAP, GestureType.LONG_PRESS,
            GestureType.SWIPE_UP, GestureType.SWIPE_DOWN, GestureType.CONTENT_SWIPE_DOWN)
    }

    /**
     * Productivity and Minimal Mode scroll vertically, so they offer only gestures that leave scrolling
     * alone: no single-finger swipe up, and no vertical swipes on rows and tiles.
     */
    private fun scrollingSlots(mode: LauncherMode): List<GestureSlot> = buildList {
        fun add(s: GestureSurface, vararg t: GestureType) = t.forEach { add(GestureSlot(s, it)) }
        add(GestureSurface.HOME, GestureType.DOUBLE_TAP, GestureType.LONG_PRESS, GestureType.SWIPE_DOWN,
            GestureType.SWIPE_LEFT, GestureType.SWIPE_RIGHT, GestureType.TWO_UP, GestureType.TWO_DOWN,
            GestureType.TWO_TAP, GestureType.PINCH_IN, GestureType.PINCH_OUT)
        add(GestureSurface.ICON, GestureType.TAP, GestureType.DOUBLE_TAP, GestureType.LONG_PRESS)
        if (mode == LauncherMode.MINIMAL) add(GestureSurface.ICON, GestureType.SWIPE_LEFT, GestureType.SWIPE_RIGHT)
        else {
            add(GestureSurface.DOCK, GestureType.SWIPE_UP, GestureType.SWIPE_DOWN, GestureType.DOUBLE_TAP,
                GestureType.LONG_PRESS)
            add(GestureSurface.FOLDER, GestureType.TAP, GestureType.DOUBLE_TAP, GestureType.LONG_PRESS)
        }
    }

    fun slots(mode: LauncherMode) = if (mode == LauncherMode.CLASSIC) classicSlots else scrollingSlots(mode)
    val slots: List<GestureSlot> = classicSlots

    /** Only Classic Mode has gestures on the empty home screen by default. */
    fun default(slot: GestureSlot, mode: LauncherMode = LauncherMode.CLASSIC) =
        if (mode != LauncherMode.CLASSIC && slot.surface == GestureSurface.HOME) none else defaults[slot] ?: none

    /** Which actions make sense for a gesture. */
    fun allowed(slot: GestureSlot, mode: LauncherMode = LauncherMode.CLASSIC): List<ActionType> = ActionType.entries.filter {
        when (it) {
            ActionType.OPEN_ITEM, ActionType.EDIT_ITEM -> slot.surface != GestureSurface.HOME &&
                slot.type != GestureType.CONTENT_SWIPE_DOWN
            ActionType.ADD_ITEM -> mode == LauncherMode.CLASSIC && slot.surface == GestureSurface.HOME &&
                slot.type == GestureType.LONG_PRESS
            ActionType.CLOSE_FOLDER -> slot.type == GestureType.CONTENT_SWIPE_DOWN
            ActionType.NONE -> true
            else -> slot.type != GestureType.CONTENT_SWIPE_DOWN
        }
    }
}

/** Only changes from the defaults are stored. Each mode has its own. */
data class GestureConfiguration(
    val changes: Map<GestureSlot, GestureAction> = emptyMap(), val mode: LauncherMode = LauncherMode.CLASSIC
) {
    operator fun get(slot: GestureSlot) = changes[slot] ?: Gestures.default(slot, mode)
    operator fun get(surface: GestureSurface, type: GestureType) = get(GestureSlot(surface, type))

    fun set(slot: GestureSlot, action: GestureAction) = copy(
        changes = if (action == Gestures.default(slot, mode)) changes - slot else changes + (slot to action))
    fun reset(slot: GestureSlot) = copy(changes = changes - slot)

    /** A warning to show before saving, or null. */
    fun warning(slot: GestureSlot, action: GestureAction): String? {
        val classic = mode == LauncherMode.CLASSIC
        val item = slot.surface != GestureSurface.HOME
        val sideways = slot.type == GestureType.SWIPE_LEFT || slot.type == GestureType.SWIPE_RIGHT
        return when {
            slot.type == GestureType.TAP && item && action.type != ActionType.OPEN_ITEM ->
                "A tap will no longer open " + if (slot.surface == GestureSurface.FOLDER) "folders." else "apps."
            slot.type == GestureType.LONG_PRESS && item && action.type != ActionType.EDIT_ITEM ->
                if (classic) "Holding will no longer show the move and remove menu. Dragging still moves the item."
                else "Holding will no longer show the menu."
            slot.type == GestureType.DOUBLE_TAP && action.type != ActionType.NONE ->
                "A single tap here will wait a moment to see whether a second tap follows."
            sideways && action.type != ActionType.NONE && mode != LauncherMode.MINIMAL ->
                "Pages keep priority: this runs only when there is no further page in that direction."
            else -> null
        }
    }

    fun encode() = changes.entries.joinToString("\n") { (s, a) -> "${s.id},${a.type.name},${enc(a.argument)}" }

    companion object {
        fun decode(text: String, mode: LauncherMode = LauncherMode.CLASSIC): GestureConfiguration {
            val known = Gestures.slots(mode).associateBy { it.id }
            return GestureConfiguration(text.split('\n').mapNotNull { line ->
                runCatching {
                    val (id, type, argument) = line.split(',')
                    val slot = known.getValue(id)
                    val action = ActionType.valueOf(type)
                    if (action !in Gestures.allowed(slot, mode)) null else slot to GestureAction(action, dec(argument))
                }.getOrNull()
            }.toMap(), mode)
        }
    }
}

/**
 * Names a finished touch. [dx], [dy] are the movement of the centre of the fingers; spans are the
 * distance between the first two fingers. Taps and holds are timed by the caller.
 */
fun classify(
    fingers: Int, dx: Float, dy: Float, startSpan: Float, endSpan: Float, moved: Boolean, swipe: Float
): GestureType? {
    if (fingers >= 2) {
        if (startSpan > 0 && abs(endSpan - startSpan) > swipe) {
            if (endSpan < startSpan * 0.75f) return GestureType.PINCH_IN
            if (endSpan > startSpan * 1.3f) return GestureType.PINCH_OUT
        }
        if (abs(dy) >= swipe && abs(dy) > abs(dx)) return if (dy < 0) GestureType.TWO_UP else GestureType.TWO_DOWN
        return if (moved) null else GestureType.TWO_TAP
    }
    if (!moved) return GestureType.TAP
    if (maxOf(abs(dx), abs(dy)) < swipe) return null
    return if (abs(dy) > abs(dx)) {
        if (dy < 0) GestureType.SWIPE_UP else GestureType.SWIPE_DOWN
    } else {
        if (dx < 0) GestureType.SWIPE_LEFT else GestureType.SWIPE_RIGHT
    }
}
