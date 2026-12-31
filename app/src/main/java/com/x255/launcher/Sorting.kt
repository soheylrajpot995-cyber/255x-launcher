package com.x255.launcher

/** [items] must already be in A–Z order; ties keep it. */
fun <T> sortItems(
    items: List<T>, sort: DrawerSort, key: (T) -> String, installed: (T) -> Long,
    uses: (T) -> Int = { 0 }, lastUsed: (T) -> Long = { 0 }, manual: List<String> = emptyList()
): List<T> = when (sort) {
    DrawerSort.AZ -> items
    DrawerSort.ZA -> items.asReversed()
    DrawerSort.NEWEST -> items.sortedByDescending(installed)
    DrawerSort.MOST_USED -> items.sortedByDescending(uses)
    DrawerSort.RECENT -> items.sortedByDescending(lastUsed)
    DrawerSort.MANUAL -> {
        val position = HashMap<String, Int>().apply { manual.forEachIndexed { i, k -> put(k, i) } }
        items.sortedBy { position[key(it)] ?: Int.MAX_VALUE }
    }
}

/**
 * Moves [dragged] to where [target] is within the [visible] subset. Items outside the subset keep
 * their places in [full], so reordering one tab does not disturb the others.
 */
fun reorderWithin(full: List<String>, visible: List<String>, dragged: String, target: String): List<String> {
    val from = visible.indexOf(dragged)
    val to = visible.indexOf(target)
    if (from < 0 || to < 0 || from == to) return full
    val next = moved(visible, from, to - from)
    val members = visible.toHashSet()
    var i = 0
    return full.map { if (it in members) next[i++] else it }
}

/** A session starts whenever the foreground package changes. */
fun countSessions(foreground: List<String>): Map<String, Int> {
    val counts = HashMap<String, Int>()
    var previous: String? = null
    foreground.forEach {
        if (it != previous) counts[it] = (counts[it] ?: 0) + 1
        previous = it
    }
    return counts
}
