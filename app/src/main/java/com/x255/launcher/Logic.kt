package com.x255.launcher

import java.text.Collator
import java.util.Locale

fun letterOf(label: String): Char =
    java.text.Normalizer.normalize(label.trim().take(1), java.text.Normalizer.Form.NFD)
        .firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() } ?: '#'

fun matches(label: String, pkg: String, query: String): Boolean =
    label.contains(query.trim(), true) || pkg.contains(query.trim(), true)

/** '#' first, then locale-aware by name. */
fun appOrder(locale: Locale = Locale.getDefault()): Comparator<String> {
    val collator = Collator.getInstance(locale)
    return Comparator { a, b ->
        val group = (letterOf(a) != '#').compareTo(letterOf(b) != '#')
        if (group != 0) group else collator.compare(a.trim(), b.trim())
    }
}

/** Hidden apps appear in a search only when the user opted in. */
fun shown(key: String, hidden: Set<String>, searching: Boolean, includeHidden: Boolean) =
    key !in hidden || (searching && includeHidden)

fun toggled(list: List<String>, key: String) = if (key in list) list - key else list + key

/** Swaps with the previous favorite that is on screen. */
fun movedUp(list: List<String>, key: String, onScreen: List<String>): List<String> {
    val other = onScreen.getOrNull(onScreen.indexOf(key) - 1) ?: return list
    return list.map { if (it == key) other else if (it == other) key else it }
}

/** Keys are "package/class"; drops malformed, duplicate and uninstalled entries. */
fun valid(keys: Collection<String>, installed: (String) -> Boolean) =
    keys.distinct().filter { '/' in it && installed(it.substringBefore('/')) }

/** First row at or after the letter, else the last row; -1 if there are no rows. */
fun sectionIndex(labels: List<String>, letter: Char): Int {
    val i = labels.indexOfFirst { letterOf(it) != '#' && letterOf(it) >= letter }
    return if (letter == '#' && labels.isNotEmpty()) 0 else if (i >= 0) i else labels.lastIndex
}

/** Android's ApplicationInfo.category values; many apps declare none. */
fun categoryName(category: Int): String? = when (category) {
    0 -> "Games"
    1, 2 -> "Media"
    3 -> "Photos"
    4 -> "Social"
    5 -> "News"
    6 -> "Maps"
    7 -> "Productivity"
    else -> null
}
